package app.mybandlock

import android.Manifest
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
import android.net.wifi.ScanResult
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.os.Handler
import android.os.Looper

internal enum class Band(val label: String, val selectable: Boolean = false) {
    LOW("2.4 GHz"), FIVE("5 GHz", true), SIX("6 GHz", true), OTHER("Lainnya")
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
    val modes: Set<Security>
) {
    val band get() = band(frequency)
    val supported get() = when {
        ssid.isBlank() || ssid.encodeToByteArray().size > 32 || !band.selectable -> emptySet()
        band == Band.SIX -> modes.intersect(setOf(Security.WPA3))
        else -> modes
    }
}

internal fun commonModes(points: List<AccessPoint>): Set<Security> {
    if (points.isEmpty() || points.any { it.ssid != points.first().ssid }) return emptySet()
    return points.map { it.supported }.reduce { a, b -> a.intersect(b) }
}

internal fun grouped(points: List<AccessPoint>) = points.sortedByDescending { it.rssi }
    .distinctBy { it.bssid }.groupBy { it.ssid }

internal data class Connection(val ssid: String?, val bssid: String?, val frequency: Int, val rssi: Int) {
    fun matches(profile: Profile) = ssid == profile.ssid &&
        bssid in profile.bssids && band(frequency).selectable
}

internal data class Access(val precise: Boolean, val location: Boolean, val wifi: Boolean) {
    val ready get() = precise && location && wifi
}

internal enum class Registration { NONE, REGISTERED, MISSING, INCONSISTENT, UNKNOWN }

internal class WifiBandController(private val context: Context) {
    private val wifi = checkNotNull(context.getSystemService(WifiManager::class.java))
    private val connectivity = checkNotNull(context.getSystemService(ConnectivityManager::class.java))
    private val location = checkNotNull(context.getSystemService(LocationManager::class.java))
    private val main = Handler(Looper.getMainLooper())
    private var receiver: BroadcastReceiver? = null
    private var callback: ConnectivityManager.NetworkCallback? = null

    fun access() = Access(
        context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED,
        location.isLocationEnabled,
        wifi.isWifiEnabled
    )

    // The platform still exposes only this explicit scan trigger. Never retry automatically.
    @Suppress("DEPRECATION")
    fun requestScan(): Boolean = access().ready && wifi.startScan()

    @Suppress("DEPRECATION")
    private fun scanName(result: ScanResult): String {
        if (Build.VERSION.SDK_INT < 33) return result.SSID.orEmpty()
        val bytes = result.wifiSsid?.bytes ?: return ""
        return runCatching { bytes.decodeToString(throwOnInvalidSequence = true) }.getOrDefault("")
    }

    fun cached(): List<AccessPoint>? {
        if (!access().ready) return null
        val results = try {
            wifi.scanResults
        } catch (_: SecurityException) {
            // The user can revoke precise access between the check and this binder call.
            return null
        }
        return results.mapNotNull { result ->
            val mac = result.BSSID?.lowercase() ?: return@mapNotNull null
            if (mac == "02:00:00:00:00:00" || mac == "00:00:00:00:00:00") return@mapNotNull null
            AccessPoint(scanName(result), mac, result.frequency, result.level,
                securityModes(result.capabilities.orEmpty()))
        }
    }

    private fun WifiInfo.asConnection(): Connection? {
        if (frequency <= 0) return null
        return Connection(
            ssid?.takeUnless { it == WifiManager.UNKNOWN_SSID }?.removeSurrounding("\""),
            bssid?.lowercase()?.takeUnless { it == "02:00:00:00:00:00" },
            frequency, rssi
        )
    }

    @Suppress("DEPRECATION")
    private fun legacyConnection() = if (access().ready) wifi.connectionInfo?.asConnection() else null

    // Main thread only. Ignore queued events after the activity leaves the foreground.
    fun observe(
        onAccessChange: () -> Unit,
        onScan: (Boolean) -> Unit,
        onConnection: (Connection?) -> Unit
    ) {
        stop()
        val events = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (receiver !== this) return
                when (intent.action) {
                    WifiManager.WIFI_STATE_CHANGED_ACTION, LocationManager.MODE_CHANGED_ACTION -> onAccessChange()
                    WifiManager.SCAN_RESULTS_AVAILABLE_ACTION ->
                        onScan(intent.getBooleanExtra(WifiManager.EXTRA_RESULTS_UPDATED, false))
                    WifiManager.NETWORK_STATE_CHANGED_ACTION, WifiManager.RSSI_CHANGED_ACTION ->
                        onConnection(runCatching { legacyConnection() }.getOrNull())
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(LocationManager.MODE_CHANGED_ACTION)
            addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
            if (Build.VERSION.SDK_INT == 30) {
                addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
                addAction(WifiManager.RSSI_CHANGED_ACTION)
            }
        }
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(events, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(events, filter)
        }
        receiver = events
        if (!access().ready) return
        if (Build.VERSION.SDK_INT < 31) {
            onConnection(legacyConnection())
            return
        }
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        val listener = object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
            private val connections = linkedMapOf<Network, Connection>()
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                if (callback !== this) return
                val info = (capabilities.transportInfo as? WifiInfo)?.asConnection()
                if (info == null) connections.remove(network) else connections[network] = info
                onConnection(connections.values.lastOrNull())
            }

            override fun onLost(network: Network) {
                if (callback !== this) return
                connections.remove(network)
                onConnection(connections.values.lastOrNull())
            }
        }
        connectivity.registerNetworkCallback(request, listener, main)
        callback = listener
    }

    fun stop() {
        receiver?.let { runCatching { context.unregisterReceiver(it) } }
        callback?.let { runCatching { connectivity.unregisterNetworkCallback(it) } }
        receiver = null
        callback = null
    }

    @Suppress("DEPRECATION")
    private fun WifiNetworkSuggestion.name() =
        if (Build.VERSION.SDK_INT >= 33) wifiSsid?.bytes?.decodeToString() else ssid

    fun registration(profile: Profile?): Registration {
        val registered = wifi.networkSuggestions
        return when {
            registered.isEmpty() -> if (profile == null) Registration.NONE else Registration.MISSING
            profile != null && registered.size == profile.bssids.size &&
                registered.all { it.name() == profile.ssid } &&
                registered.map { it.bssid?.toString() }.toSet() == profile.bssids -> Registration.REGISTERED
            else -> Registration.INCONSISTENT
        }
    }

    // Null means Android accepted the suggestions. This never asserts a connection.
    fun suggest(profile: Profile, password: String): String? {
        if (!access().ready) return "Aktifkan Wi-Fi dan lokasi presisi terlebih dahulu."
        if (profile.security == Security.WPA3 && !wifi.isWpa3SaeSupported) {
            return "Perangkat ini tidak mendukung WPA3. Pilih WPA2 jika router mendukungnya."
        }
        require(profile.bssids.isNotEmpty())
        val list = profile.bssids.map { mac ->
            WifiNetworkSuggestion.Builder().apply {
                setSsid(profile.ssid)
                setBssid(MacAddress.fromString(mac))
                setPriority(100)
                when (profile.security) {
                    Security.WPA2 -> setWpa2Passphrase(password)
                    Security.WPA3 -> setWpa3Passphrase(password)
                    Security.OPEN -> require(password.isEmpty())
                }
            }.build()
        }
        return statusMessage(wifi.addNetworkSuggestions(list))
    }

    fun removeAll(): String? {
        // Android keeps the authoritative, app-scoped list even when the app saved no password.
        val list = runCatching { wifi.networkSuggestions }.getOrDefault(emptyList())
        if (list.isNotEmpty()) {
            val status = wifi.removeNetworkSuggestions(list)
            if (status == WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS && wifi.networkSuggestions.isEmpty()) {
                return null
            }
        }
        // Passing an empty list clears any residual suggestions belonging to this app only.
        val result = wifi.removeNetworkSuggestions(emptyList())
        return statusMessage(result) ?: if (wifi.networkSuggestions.isEmpty()) null
            else "Saran masih terdaftar. Coba hapus lagi."
    }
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
