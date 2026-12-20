package app.mybandlock

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.MacAddress
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.BlockingOption
import android.net.wifi.ScanResult
import android.net.wifi.SupplicantState
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.annotation.RequiresApi
import java.util.concurrent.Executor

internal enum class Band(val label: String, val selectable: Boolean = false) {
    LOW("2,4 GHz"), FIVE("5 GHz", true), SIX("6 GHz", true), OTHER("Lainnya")
}

internal fun band(mhz: Int) = when (mhz) {
    in 2400..2500 -> Band.LOW
    in 4900..5900 -> Band.FIVE
    in 5925..7125 -> Band.SIX
    else -> Band.OTHER
}

internal enum class Security(val label: String) {
    WPA3("WPA3 / SAE"), WPA2("WPA2 / PSK"), OPEN("Open")
}

// Only explicit personal modes are eligible. Never treat unknown protection as Open.
internal fun securityModes(capabilities: String): Set<Security> {
    val flags = capabilities.uppercase()
    if (listOf("EAP", "WEP", "OWE", "WAPI", "DPP", "SUITE_B").any { it in flags }) {
        return emptySet()
    }
    return buildSet {
        if ("SAE" in flags) add(Security.WPA3)
        if (Regex("""\[(?:RSN|WPA2)-[^\]]*PSK""").containsMatchIn(flags)) add(Security.WPA2)
        if (Regex("""(?:\[(?:ESS|WPS)\])+""").matches(flags) && "[ESS]" in flags) add(Security.OPEN)
    }
}

internal data class AccessPoint(
    val ssid: String,
    val bssid: String,
    val frequency: Int,
    val rssi: Int,
    val modes: Set<Security>,
    val ageMs: Long = 0L
) {
    val band get() = band(frequency)

    /** Supported personal modes for this AP (including 2.4 GHz for explicit 2.4 GHz lock). */
    val supportedForBand: Set<Security>
        get() = when {
            ssid.isBlank() || ssid.encodeToByteArray().size > 32 || band == Band.OTHER -> emptySet()
            band == Band.SIX -> modes.intersect(setOf(Security.WPA3))
            else -> modes
        }

    /** Supported modes for high-band (5 / 6 GHz) BSSID selection. */
    val supported: Set<Security>
        get() = if (band.selectable) supportedForBand else emptySet()
}

internal fun commonModes(points: List<AccessPoint>, allowLowBand: Boolean = false): Set<Security> {
    if (points.isEmpty() || points.any { it.ssid != points.first().ssid }) return emptySet()
    val sets = points.map { if (allowLowBand) it.supportedForBand else it.supported }
    if (sets.any { it.isEmpty() }) return emptySet()
    return sets.reduce { a, b -> a.intersect(b) }
}

internal fun preferredSecurity(modes: Set<Security>, targetBand: TargetBand): Security? = when {
    modes.isEmpty() -> null
    targetBand == TargetBand.SIX_ONLY && Security.WPA3 in modes -> Security.WPA3
    // On dual WPA2/WPA3 transition routers, WPA2 auto-upgrades safely on Android without SAE quirks.
    Security.WPA2 in modes && Security.WPA3 in modes && targetBand != TargetBand.SIX_ONLY -> Security.WPA2
    else -> modes.first()
}

internal fun grouped(points: List<AccessPoint>) = points.sortedByDescending { it.rssi }
    .distinctBy { it.bssid }.groupBy { it.ssid }

/**
 * Merges incoming scan results with recently observed BSSIDs (within [ttlMs]) so a single missed
 * 2.4/5 GHz beacon or router band-steering probe suppression does not drop a band from the UI list.
 */
internal fun mergeScanCache(
    existing: Map<String, Pair<AccessPoint, Long>>,
    incoming: List<AccessPoint>,
    nowMs: Long,
    ttlMs: Long = 120_000L
): Map<String, Pair<AccessPoint, Long>> {
    val merged = existing.filterValues { (_, seenAt) -> nowMs - seenAt <= ttlMs }.toMutableMap()
    for (ap in incoming) {
        val key = ap.bssid.lowercase()
        val prev = merged[key]?.first
        // Never let a transient blank-SSID beacon overwrite a known named SSID for the same BSSID.
        val resolved = if (ap.ssid.isBlank() && prev != null && prev.ssid.isNotBlank()) {
            ap.copy(ssid = prev.ssid)
        } else {
            ap
        }
        merged[key] = resolved to nowMs
    }
    return merged
}

internal data class Connection(
    val ssid: String?,
    val bssid: String?,
    val frequency: Int,
    val rssi: Int,
    val linkSpeedMbps: Int = -1,
    val validated: Boolean = true,
    val viaSuggestion: Boolean? = null
) {
    fun matches(profile: NetworkProfile): Boolean {
        if (ssid != profile.ssid) return false
        val currentBand = band(frequency)
        if (!profile.targetBand.matches(currentBand)) return false
        if (profile.allowedBssids.isNotEmpty() && bssid?.lowercase() !in profile.allowedBssids) return false
        return true
    }
}

internal data class Access(
    val precise: Boolean,
    val location: Boolean,
    val wifi: Boolean,
    val backgroundLocation: Boolean = true,
    val notifications: Boolean = true,
    val ignoringBatteryOptimizations: Boolean = true
) {
    val ready get() = precise && location && wifi
    val backgroundReady get() = ready && backgroundLocation && notifications
}

internal enum class Registration { NONE, REGISTERED, MISSING, INCONSISTENT, UNKNOWN }

internal enum class SuggestionApproval { UNKNOWN, PENDING, APPROVED, REJECTED }

internal fun parseEphemeralFlag(wifiInfoString: String): Boolean? =
    Regex("""Ephemeral:\s*(true|false)""").find(wifiInfoString)?.groupValues?.get(1)?.toBooleanStrictOrNull()

/**
 * Single auditable entry point for all Android Wi-Fi scanning, live connection inspection,
 * suggestion pinning, active firmware-roam recovery, and approval/authentication callbacks.
 */
internal class WifiBandController(context: Context) {
    private val appContext = context.applicationContext
    private val wifi = checkNotNull(appContext.getSystemService(WifiManager::class.java))
    private val connectivity = checkNotNull(appContext.getSystemService(ConnectivityManager::class.java))
    private val location = checkNotNull(appContext.getSystemService(LocationManager::class.java))
    private val power = checkNotNull(appContext.getSystemService(PowerManager::class.java))
    private val main = Handler(Looper.getMainLooper())
    private var receiver: BroadcastReceiver? = null
    private var callback: ConnectivityManager.NetworkCallback? = null
    private var connStatusListener: WifiManager.SuggestionConnectionStatusListener? = null
    private var approvalListener: WifiManager.SuggestionUserApprovalStatusListener? = null

    fun access(): Access {
        val fine = appContext.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val background = appContext.checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val notifications = Build.VERSION.SDK_INT < 33 ||
            appContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        return Access(
            precise = fine,
            location = runCatching { location.isLocationEnabled }.getOrDefault(false),
            wifi = runCatching { wifi.isWifiEnabled }.getOrDefault(false),
            backgroundLocation = background,
            notifications = notifications,
            ignoringBatteryOptimizations = runCatching {
                power.isIgnoringBatteryOptimizations(appContext.packageName)
            }.getOrDefault(true)
        )
    }

    fun supports5GHz(): Boolean = runCatching { wifi.is5GHzBandSupported }.getOrDefault(true)
    fun supports6GHz(): Boolean = runCatching { wifi.is6GHzBandSupported }.getOrDefault(false)

    @Suppress("DEPRECATION")
    fun requestScan(): Boolean = access().ready && runCatching { wifi.startScan() }.getOrDefault(false)

    @Suppress("DEPRECATION")
    private fun scanName(result: ScanResult): String {
        if (Build.VERSION.SDK_INT < 33) return result.SSID.orEmpty()
        val bytes = result.wifiSsid?.bytes ?: return ""
        return runCatching { bytes.decodeToString(throwOnInvalidSequence = true) }.getOrDefault("")
    }

    @SuppressLint("MissingPermission")
    fun cached(maxAgeMs: Long = 0L): List<AccessPoint>? {
        if (!access().ready) return null
        val results = try {
            wifi.scanResults
        } catch (_: SecurityException) {
            return null
        }
        val nowMs = SystemClock.elapsedRealtime()
        val mapped = results.mapNotNull { result ->
            val mac = result.BSSID?.lowercase() ?: return@mapNotNull null
            if (mac == "02:00:00:00:00:00" || mac == "00:00:00:00:00:00") return@mapNotNull null
            val ageMs = (nowMs - (result.timestamp / 1000L)).coerceAtLeast(0L)
            if (maxAgeMs > 0L && ageMs > maxAgeMs) return@mapNotNull null
            AccessPoint(
                scanName(result),
                mac,
                result.frequency,
                result.level,
                securityModes(result.capabilities.orEmpty()),
                ageMs = ageMs
            )
        }
        return mapped
    }

    private fun WifiInfo.asConnection(validated: Boolean = true): Connection? {
        if (frequency <= 0) return null
        val cleanSsid = ssid?.takeUnless { it == WifiManager.UNKNOWN_SSID }?.removeSurrounding("\"")
        val cleanBssid = bssid?.lowercase()?.takeUnless { it == "02:00:00:00:00:00" }
        return Connection(
            ssid = cleanSsid,
            bssid = cleanBssid,
            frequency = frequency,
            rssi = rssi,
            linkSpeedMbps = linkSpeed,
            validated = validated,
            viaSuggestion = parseEphemeralFlag(toString())
        )
    }

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun readCurrentConnection(requireCompleted: Boolean = false): Connection? {
        if (!access().ready) return null
        val info = runCatching { wifi.connectionInfo }.getOrNull() ?: return null
        if (requireCompleted && info.supplicantState != SupplicantState.COMPLETED) return null
        val validated = runCatching {
            val active = connectivity.activeNetwork
            val activeCaps = active?.let { connectivity.getNetworkCapabilities(it) }
            if (activeCaps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
                activeCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            } else {
                connectivity.allNetworks.firstNotNullOfOrNull { net ->
                    connectivity.getNetworkCapabilities(net)
                        ?.takeIf { it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) }
                        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                } ?: false
            }
        }.getOrDefault(true)
        return info.asConnection(validated = validated)
    }

    fun observe(
        onAccessChange: () -> Unit,
        onScan: (Boolean) -> Unit,
        onConnection: (Connection?) -> Unit,
        handler: Handler = main
    ) {
        stop()
        val events = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (receiver !== this) return
                when (intent.action) {
                    WifiManager.WIFI_STATE_CHANGED_ACTION, LocationManager.MODE_CHANGED_ACTION ->
                        onAccessChange()
                    WifiManager.SCAN_RESULTS_AVAILABLE_ACTION ->
                        onScan(intent.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false))
                    WifiManager.NETWORK_STATE_CHANGED_ACTION -> {
                        if (Build.VERSION.SDK_INT < 31) {
                            onConnection(runCatching { readCurrentConnection() }.getOrNull())
                        } else {
                            // Catch L2 firmware roams (ASSOCIATED_BSSID_EVENT -> COMPLETED) in <10 ms
                            // without waiting for ConnectivityManager's next RSSI poll.
                            val completed = runCatching { readCurrentConnection(requireCompleted = true) }.getOrNull()
                            if (completed != null) onConnection(completed)
                        }
                    }
                    WifiManager.RSSI_CHANGED_ACTION ->
                        onConnection(runCatching { readCurrentConnection() }.getOrNull())
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(LocationManager.MODE_CHANGED_ACTION)
            addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
            // Listen to NETWORK_STATE_CHANGED_ACTION on all API levels for instant L2 roam detection.
            addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
            if (Build.VERSION.SDK_INT == 30) {
                addAction(WifiManager.RSSI_CHANGED_ACTION)
            }
        }
        if (Build.VERSION.SDK_INT >= 33) {
            appContext.registerReceiver(events, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            appContext.registerReceiver(events, filter)
        }
        receiver = events
        if (!access().ready) return
        if (Build.VERSION.SDK_INT < 31) {
            onConnection(readCurrentConnection())
            return
        }
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        val listener = object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
            private val connections = linkedMapOf<Network, Connection>()

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                if (callback !== this) return
                val validated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                val info = (capabilities.transportInfo as? WifiInfo)?.asConnection(validated = validated)
                if (info == null) connections.remove(network) else connections[network] = info
                onConnection(connections.values.lastOrNull())
            }

            override fun onLost(network: Network) {
                if (callback !== this) return
                connections.remove(network)
                onConnection(connections.values.lastOrNull())
            }
        }
        connectivity.registerNetworkCallback(request, listener, handler)
        callback = listener
    }

    fun stop() {
        receiver?.let { runCatching { appContext.unregisterReceiver(it) } }
        callback?.let { runCatching { connectivity.unregisterNetworkCallback(it) } }
        receiver = null
        callback = null
    }

    fun registerSuggestionListeners(
        executor: Executor,
        onAuthFailure: (String) -> Unit,
        onApprovalChanged: (SuggestionApproval) -> Unit
    ) {
        unregisterSuggestionListeners()
        val connListener = WifiManager.SuggestionConnectionStatusListener { suggestion, status ->
            if (status == WifiManager.STATUS_SUGGESTION_CONNECTION_FAILURE_AUTHENTICATION) {
                val ssid = suggestion.name()
                if (!ssid.isNullOrEmpty()) onAuthFailure(ssid)
            }
        }
        if (access().precise) {
            try {
                wifi.addSuggestionConnectionStatusListener(executor, connListener)
                connStatusListener = connListener
            } catch (_: SecurityException) {
                // Fine location can be revoked concurrently.
            } catch (_: RuntimeException) {
                // Ignore transient binder failures.
            }
        }
        if (Build.VERSION.SDK_INT >= 31) {
            val appListener = WifiManager.SuggestionUserApprovalStatusListener { status ->
                val mapped = when (status) {
                    WifiManager.STATUS_SUGGESTION_APPROVAL_PENDING -> SuggestionApproval.PENDING
                    WifiManager.STATUS_SUGGESTION_APPROVAL_REJECTED_BY_USER -> SuggestionApproval.REJECTED
                    WifiManager.STATUS_SUGGESTION_APPROVAL_APPROVED_BY_USER,
                    WifiManager.STATUS_SUGGESTION_APPROVAL_APPROVED_BY_CARRIER_PRIVILEGE ->
                        SuggestionApproval.APPROVED
                    else -> SuggestionApproval.UNKNOWN
                }
                onApprovalChanged(mapped)
            }
            runCatching {
                wifi.addSuggestionUserApprovalStatusListener(executor, appListener)
                approvalListener = appListener
            }
        }
    }

    fun unregisterSuggestionListeners() {
        connStatusListener?.let { runCatching { wifi.removeSuggestionConnectionStatusListener(it) } }
        if (Build.VERSION.SDK_INT >= 31) {
            approvalListener?.let { runCatching { wifi.removeSuggestionUserApprovalStatusListener(it) } }
        }
        connStatusListener = null
        approvalListener = null
    }

    @Suppress("DEPRECATION")
    private fun WifiNetworkSuggestion.name(): String? =
        if (Build.VERSION.SDK_INT >= 33) {
            wifiSsid?.bytes?.let { runCatching { it.decodeToString(throwOnInvalidSequence = true) }.getOrNull() }
        } else {
            ssid?.removeSurrounding("\"")
        }

    fun registeredForSsid(ssid: String): List<WifiNetworkSuggestion> =
        runCatching { wifi.networkSuggestions }.getOrDefault(emptyList())
            .filter { it.name() == ssid }

    fun hasAnySuggestions(): Boolean =
        runCatching { wifi.networkSuggestions }.getOrDefault(emptyList()).isNotEmpty()

    fun registration(config: StoredConfig): Registration {
        val registered = runCatching { wifi.networkSuggestions }.getOrNull() ?: return Registration.UNKNOWN
        if (config.profiles.isEmpty()) {
            return if (registered.isEmpty()) Registration.NONE else Registration.INCONSISTENT
        }
        if (!config.lockEnabled) {
            return if (registered.isEmpty()) Registration.NONE else Registration.REGISTERED
        }
        if (registered.isEmpty()) return Registration.MISSING
        val registeredSsids = registered.mapNotNull { it.name() }.toSet()
        val expectedSsids = config.profiles.map { it.ssid }.toSet()
        return if (expectedSsids.all { it in registeredSsids }) Registration.REGISTERED
        else Registration.INCONSISTENT
    }

    fun buildSuggestion(
        ssid: String,
        security: Security,
        password: String?,
        bssid: String?
    ): WifiNetworkSuggestion = WifiNetworkSuggestion.Builder().apply {
        setSsid(ssid)
        setPriority(100)
        setIsInitialAutojoinEnabled(true)
        if (bssid != null) {
            setBssid(MacAddress.fromString(bssid.lowercase()))
        }
        when (security) {
            Security.WPA2 -> setWpa2Passphrase(requireNotNull(password))
            Security.WPA3 -> setWpa3Passphrase(requireNotNull(password))
            Security.OPEN -> require(password.isNullOrEmpty())
        }
    }.build()

    private fun supportsWpa3Sae(): Boolean = runCatching { wifi.isWpa3SaeSupported }.getOrDefault(false)

    /**
     * Registers or replaces this SSID's active suggestion with a single pinned [bssid]
     * (or null for safe fallback). Returns null on success or a user-facing error message.
     */
    fun setPinnedSuggestion(
        ssid: String,
        security: Security,
        password: String?,
        bssid: String?,
        disconnectOld: Boolean = true,
        preserveExisting: Boolean = false
    ): String? {
        if (!access().ready) return "Aktifkan Wi-Fi dan lokasi presisi terlebih dahulu."
        if (security == Security.WPA3 && !supportsWpa3Sae()) {
            return "Perangkat ini tidak mendukung WPA3. Pilih WPA2 jika router mendukungnya."
        }
        val target = buildSuggestion(ssid, security, password, bssid)
        val existing = registeredForSsid(ssid)
        // During firmware roaming the old suggestion may still own the live connection.
        // Even LINGER can tear it down later. Keep it until a disconnected reconciliation.
        if (preserveExisting && target in existing) return null
        val stale = if (preserveExisting) emptyList() else existing.filter { it != target }
        val status = wifi.addNetworkSuggestions(listOf(target))
        val effectiveStatus = if (status == WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_ADD_DUPLICATE) {
            WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS
        } else {
            status
        }
        if (effectiveStatus != WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS) {
            return statusMessage(effectiveStatus)
        }
        if (stale.isNotEmpty()) {
            return statusMessage(removeList(stale, disconnect = disconnectOld))
        }
        return null
    }

    /**
     * Forces Android to drop a firmware-roamed wrong-band association on this SSID's suggestion
     * and reconnect directly to [bssid].
     *
     * On Android 16+ (API 36+) when [allowFirmwareBssidBlock] is true, uses
     * `WifiManager.disallowCurrentSuggestedNetwork(BlockingOption.setBlockingBssidOnly(true))`
     * to block ONLY the wrong-band BSSID in Android's `WifiBlocklistMonitor` / chip firmware
     * roaming config while keeping our pinned suggestion active.
     *
     * On Android 11–15 (or retry), polls removal tightly so the new suggestion is registered
     * before ClientModeImpl finishes disconnect and runs its immediate connectivity scan.
     */
    fun forceRepin(
        ssid: String,
        security: Security,
        password: String?,
        bssid: String,
        blockWrongBssidSeconds: Int = 0,
        allowFirmwareBssidBlock: Boolean = false
    ): String? {
        if (!access().ready) return "Aktifkan Wi-Fi dan lokasi presisi terlebih dahulu."
        if (security == Security.WPA3 && !supportsWpa3Sae()) {
            return "Perangkat ini tidak mendukung WPA3."
        }
        if (allowFirmwareBssidBlock && blockWrongBssidSeconds > 0 && Build.VERSION.SDK_INT >= 36) {
            val pinErr = setPinnedSuggestion(ssid, security, password, bssid, disconnectOld = false)
            if (pinErr != null) return pinErr
            if (Api36WifiHelper.disallowCurrentWrongBssid(wifi, blockWrongBssidSeconds)) {
                return null
            }
        }
        val existing = registeredForSsid(ssid)
        if (existing.isNotEmpty()) {
            removeList(existing, disconnect = true)
            val deadline = SystemClock.elapsedRealtime() + 120L
            while (SystemClock.elapsedRealtime() < deadline && registeredForSsid(ssid).isNotEmpty()) {
                try {
                    Thread.sleep(15L)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    break
                }
            }
        }
        val target = buildSuggestion(ssid, security, password, bssid)
        val status = wifi.addNetworkSuggestions(listOf(target))
        val effectiveStatus = if (status == WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_ADD_DUPLICATE) {
            WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS
        } else {
            status
        }
        return statusMessage(effectiveStatus)
    }

    /** Static (no stored password) registration for one or more explicitly chosen BSSIDs. */
    fun setStaticSuggestions(profile: NetworkProfile, password: String): String? {
        if (!access().ready) return "Aktifkan Wi-Fi dan lokasi presisi terlebih dahulu."
        if (profile.security == Security.WPA3 && !supportsWpa3Sae()) {
            return "Perangkat ini tidak mendukung WPA3. Pilih WPA2 jika router mendukungnya."
        }
        val existing = registeredForSsid(profile.ssid)
        val targets = if (profile.allowedBssids.isNotEmpty()) {
            profile.allowedBssids.map { mac ->
                buildSuggestion(profile.ssid, profile.security, password, mac)
            }
        } else {
            listOf(buildSuggestion(profile.ssid, profile.security, password, null))
        }
        val status = wifi.addNetworkSuggestions(targets)
        val stale = existing.filter { it !in targets }
        if (status == WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS && stale.isNotEmpty()) {
            return statusMessage(removeList(stale, disconnect = false))
        }
        return statusMessage(
            if (status == WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_ADD_DUPLICATE) {
                WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS
            } else {
                status
            }
        )
    }

    fun removeForSsid(ssid: String, disconnect: Boolean = true): String? {
        val list = registeredForSsid(ssid)
        if (list.isEmpty()) return null
        return statusMessage(removeList(list, disconnect))
    }

    fun removeAll(disconnect: Boolean = true): String? {
        val list = runCatching { wifi.networkSuggestions }.getOrDefault(emptyList())
        if (list.isNotEmpty()) {
            val status = removeList(list, disconnect)
            if (status == WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS &&
                runCatching { wifi.networkSuggestions }.getOrDefault(emptyList()).isEmpty()
            ) {
                return null
            }
        }
        val result = removeList(emptyList(), disconnect)
        return statusMessage(result) ?: if (runCatching { wifi.networkSuggestions }.getOrDefault(emptyList()).isEmpty()) {
            null
        } else {
            "Saran masih terdaftar. Coba hapus lagi."
        }
    }

    private fun removeList(list: List<WifiNetworkSuggestion>, disconnect: Boolean): Int =
        if (Build.VERSION.SDK_INT >= 33) {
            val action = if (disconnect) {
                WifiManager.ACTION_REMOVE_SUGGESTION_DISCONNECT
            } else {
                WifiManager.ACTION_REMOVE_SUGGESTION_LINGER
            }
            wifi.removeNetworkSuggestions(list, action)
        } else {
            wifi.removeNetworkSuggestions(list)
        }
}

@RequiresApi(36)
private object Api36WifiHelper {
    fun disallowCurrentWrongBssid(wifi: WifiManager, blockingSeconds: Int): Boolean =
        runCatching {
            val option = BlockingOption.Builder(blockingSeconds.coerceAtLeast(30))
                .setBlockingBssidOnly(true)
                .build()
            wifi.disallowCurrentSuggestedNetwork(option)
            true
        }.getOrDefault(false)
}

internal fun statusMessage(code: Int): String? = when (code) {
    WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS -> null
    WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_INTERNAL -> "Layanan Wi-Fi bermasalah. Coba lagi."
    WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_APP_DISALLOWED -> "Android memblokir saran. Izinkan kontrol Wi-Fi MyBandLock di Setelan."
    WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_ADD_DUPLICATE -> "Saran sudah ada. Periksa profil sebelum mencoba lagi."
    WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_ADD_EXCEEDS_MAX_PER_APP -> "Batas saran Android tercapai. Pilih lebih sedikit BSSID."
    WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_REMOVE_INVALID -> "Saran yang ingin dihapus tidak ditemukan."
    WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_ADD_NOT_ALLOWED -> "Jenis saran ini tidak diizinkan oleh Android."
    WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_ADD_INVALID -> "Saran tidak valid. Periksa BSSID dan keamanan."
    WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_RESTRICTED_BY_ADMIN -> "Administrator perangkat membatasi saran Wi-Fi."
    else -> "Android mengembalikan kode $code. Periksa setelan Wi-Fi."
}
