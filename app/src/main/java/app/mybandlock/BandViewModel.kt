package app.mybandlock

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class ConfigureDraft(
    val ssid: String,
    val selectedBssids: Set<String>,
    val targetBand: TargetBand,
    val fallbackMode: FallbackMode,
    val security: Security,
    val availableModes: Set<Security>,
    val availableBands: List<TargetBand>
)

internal data class ScreenState(
    val access: Access = Access(precise = false, location = false, wifi = false),
    val connection: Connection? = null,
    val groups: Map<String, List<AccessPoint>> = emptyMap(),
    val hiddenApCount: Int = 0,
    val selected: List<AccessPoint> = emptyList(),
    val draft: ConfigureDraft? = null,
    val config: StoredConfig = StoredConfig(),
    val runtime: LockRuntimeState = LockRuntimeState(),
    val registration: Registration = Registration.UNKNOWN,
    val scanning: Boolean = false,
    val scanNotice: String? = null,
    val busy: Boolean = false,
    val message: String? = null
)

internal fun validPassword(mode: Security, text: CharSequence): Boolean = when (mode) {
    Security.OPEN -> text.isEmpty()
    Security.WPA2, Security.WPA3 -> text.length in 8..63 && text.all { it in ' '..'~' }
}

internal class BandViewModel(app: Application) : AndroidViewModel(app) {
    private val wifi = WifiBandController(app)
    private val store = ProfileStore(app)
    private val mutable = MutableStateFlow(ScreenState())
    val state = mutable.asStateFlow()
    private var timeout: Job? = null
    private var foreground = false
    private var scanCache: Map<String, Pair<AccessPoint, Long>> = emptyMap()

    init {
        viewModelScope.launch {
            LockEngine.runtime.collect { rt ->
                mutable.update { current ->
                    current.copy(
                        runtime = rt,
                        connection = if (rt.serviceRunning) rt.connection else current.connection ?: rt.connection
                    )
                }
            }
        }
    }

    fun resume() {
        foreground = true
        refreshAccess()
        if (!state.value.busy) {
            perform {
                val cfg = store.load()
                if (cfg.lockEnabled && cfg.profiles.any { it.remembered } && wifi.access().ready) {
                    LockEngine.syncService(getApplication(), cfg)
                }
                null
            }
        }
    }

    fun pause() {
        foreground = false
        wifi.stop()
        wifi.unregisterSuggestionListeners()
        timeout?.cancel()
        scanCache = emptyMap()
        mutable.update {
            it.copy(
                connection = if (it.runtime.serviceRunning) it.runtime.connection else null,
                selected = emptyList(),
                draft = null,
                scanning = false,
                scanNotice = null
            )
        }
    }

    private fun refreshAccess() {
        val access = wifi.access()
        if (state.value.access != access) {
            timeout?.cancel()
            if (!access.ready) scanCache = emptyMap()
            mutable.update {
                it.copy(
                    access = access,
                    groups = if (access.ready) it.groups else emptyMap(),
                    hiddenApCount = if (access.ready) it.hiddenApCount else 0,
                    selected = emptyList(),
                    draft = null,
                    scanning = false,
                    scanNotice = null
                )
            }
        }
        try {
            wifi.observe(
                onAccessChange = { if (wifi.access() != state.value.access) refreshAccess() },
                onScan = { fresh ->
                    if (state.value.scanning) {
                        showResults(fresh)
                    } else if (fresh && !state.value.busy) {
                        refreshScanList(updateNotice = false, fresh = true)
                    }
                },
                onConnection = { value ->
                    LockEngine.updateLiveConnection(value)
                    mutable.update { it.copy(connection = value) }
                }
            )
            wifi.registerSuggestionListeners(
                executor = getApplication<Application>().mainExecutor,
                onAuthFailure = { ssid -> LockEngine.onAuthFailure(getApplication(), ssid) },
                onApprovalChanged = { approval -> LockEngine.updateApproval(getApplication(), approval) }
            )
            if (access.ready) {
                refreshScanList(updateNotice = false, fresh = true)
            }
        } catch (_: RuntimeException) {
            notice("Status Wi-Fi belum tersedia. Periksa izin di Setelan.")
        }
    }

    fun scan() {
        val now = state.value
        if (!foreground || now.scanning || now.busy || !now.access.ready) return
        mutable.update {
            it.copy(
                scanning = true,
                scanNotice = null,
                message = null,
                selected = emptyList(),
                draft = null
            )
        }
        if (runCatching { wifi.requestScan() }.getOrDefault(false)) {
            timeout = viewModelScope.launch {
                delay(12_000)
                if (state.value.scanning) showResults(false)
            }
        } else {
            showResults(false)
        }
    }

    private fun showResults(fresh: Boolean) {
        timeout?.cancel()
        refreshScanList(updateNotice = true, fresh = fresh)
    }

    private fun refreshScanList(updateNotice: Boolean, fresh: Boolean) {
        val raw = runCatching { wifi.cached() }.getOrNull()
        if (raw == null) {
            if (updateNotice) {
                mutable.update {
                    it.copy(
                        scanning = false,
                        groups = emptyMap(),
                        hiddenApCount = 0,
                        scanNotice = "Hasil tidak dapat dibaca. Periksa izin lokasi."
                    )
                }
            }
            return
        }
        scanCache = mergeScanCache(scanCache, raw, System.currentTimeMillis())
        val allPoints = scanCache.values.map { it.first }
        val hiddenCount = allPoints.count { it.ssid.isBlank() }
        val visible = grouped(allPoints.filter { it.ssid.isNotBlank() })
        val note = if (!updateNotice) state.value.scanNotice else when {
            !fresh -> "Android membatasi atau menunda pemindaian. Hasil terakhir ditampilkan."
            visible.isEmpty() -> "Belum ada jaringan yang terlihat. Coba lagi di dekat router."
            else -> null
        }
        mutable.update {
            it.copy(
                scanning = if (updateNotice) false else it.scanning,
                groups = visible,
                hiddenApCount = hiddenCount,
                scanNotice = note
            )
        }
    }

    fun select(point: AccessPoint) {
        val now = state.value
        if (now.busy || now.scanning || point !in now.groups[point.ssid].orEmpty() ||
            point.supportedForBand.isEmpty()
        ) return
        val previous = now.selected.filter { it.ssid == point.ssid }
        val next = if (point in previous) previous - point else previous + point
        val modes = commonModes(next, allowLowBand = true)
        if (next.isNotEmpty() && modes.isEmpty()) {
            notice("Tidak ada mode keamanan bersama. Pilih BSSID yang kompatibel.")
            return
        }
        mutable.update { it.copy(selected = next, message = null) }
    }

    fun startConfigureFromSelected() {
        val now = state.value
        val selected = now.selected
        if (selected.isEmpty() || now.busy) return
        val ssid = selected.first().ssid
        val modes = commonModes(selected, allowLowBand = true)
        if (modes.isEmpty()) {
            notice("Tidak ada mode keamanan yang didukung pada BSSID pilihan.")
            return
        }
        val bandsPresent = selected.map { it.band }.toSet()
        val availableBands = buildList {
            if (Band.FIVE in bandsPresent && Band.SIX in bandsPresent) add(TargetBand.FAST_FIRST)
            if (Band.FIVE in bandsPresent) add(TargetBand.FIVE_ONLY)
            if (Band.SIX in bandsPresent) add(TargetBand.SIX_ONLY)
            if (Band.LOW in bandsPresent) add(TargetBand.TWO_FOUR_ONLY)
        }.ifEmpty { listOf(TargetBand.FAST_FIRST) }
        val defaultBand = when {
            bandsPresent == setOf(Band.FIVE) -> TargetBand.FIVE_ONLY
            bandsPresent == setOf(Band.SIX) -> TargetBand.SIX_ONLY
            bandsPresent == setOf(Band.LOW) -> TargetBand.TWO_FOUR_ONLY
            else -> TargetBand.FAST_FIRST
        }
        val defaultMode = preferredSecurity(modes, defaultBand) ?: return
        mutable.update {
            it.copy(
                draft = ConfigureDraft(
                    ssid = ssid,
                    selectedBssids = selected.map { ap -> ap.bssid.lowercase() }.toSet(),
                    targetBand = defaultBand,
                    fallbackMode = if (defaultBand == TargetBand.FIVE_ONLY) FallbackMode.STRICT else FallbackMode.SAFE_FALLBACK,
                    security = defaultMode,
                    availableModes = modes,
                    availableBands = availableBands
                ),
                message = null
            )
        }
    }

    fun startConfigureForSsid(ssid: String) {
        val now = state.value
        if (now.busy || now.scanning) return
        val points = now.groups[ssid].orEmpty().filter { it.supportedForBand.isNotEmpty() }
        if (points.isEmpty()) {
            notice("Mode keamanan jaringan ini belum didukung.")
            return
        }
        val hasSix = points.any { it.band == Band.SIX } && wifi.supports6GHz()
        val hasFive = points.any { it.band == Band.FIVE } && wifi.supports5GHz()
        val hasLow = points.any { it.band == Band.LOW }
        val availableBands = buildList {
            if (hasSix && hasFive) add(TargetBand.FAST_FIRST)
            if (hasFive) add(TargetBand.FIVE_ONLY)
            if (hasSix) add(TargetBand.SIX_ONLY)
            if (hasLow) add(TargetBand.TWO_FOUR_ONLY)
        }.ifEmpty { listOf(TargetBand.FIVE_ONLY) }

        val defaultBand = when {
            hasSix && hasFive -> TargetBand.FAST_FIRST
            hasFive -> TargetBand.FIVE_ONLY
            hasSix -> TargetBand.SIX_ONLY
            else -> TargetBand.TWO_FOUR_ONLY
        }
        val bandPoints = points.filter { defaultBand.matches(it.band) }.ifEmpty { points }
        val modes = commonModes(bandPoints, allowLowBand = true).ifEmpty {
            bandPoints.flatMap { it.supportedForBand }.toSet()
        }
        val defaultMode = preferredSecurity(modes, defaultBand) ?: return
        mutable.update {
            it.copy(
                selected = emptyList(),
                draft = ConfigureDraft(
                    ssid = ssid,
                    selectedBssids = emptySet(),
                    targetBand = defaultBand,
                    fallbackMode = if (defaultBand == TargetBand.FIVE_ONLY) FallbackMode.STRICT else FallbackMode.SAFE_FALLBACK,
                    security = defaultMode,
                    availableModes = modes,
                    availableBands = availableBands
                ),
                message = null
            )
        }
    }

    fun updateDraftBand(targetBand: TargetBand) {
        val current = state.value.draft ?: return
        val points = state.value.groups[current.ssid].orEmpty().filter { it.supportedForBand.isNotEmpty() }
        val matching = points.filter { targetBand.matches(it.band) }.ifEmpty { points }
        val modes = if (current.selectedBssids.isNotEmpty()) {
            current.availableModes
        } else {
            commonModes(matching, allowLowBand = true).ifEmpty {
                matching.flatMap { it.supportedForBand }.toSet()
            }.ifEmpty { current.availableModes }
        }
        val nextSecurity = current.security.takeIf { it in modes }
            ?: preferredSecurity(modes, targetBand)
            ?: current.security
        mutable.update {
            it.copy(
                draft = current.copy(
                    targetBand = targetBand,
                    availableModes = modes,
                    security = nextSecurity
                )
            )
        }
    }

    fun updateDraftFallback(mode: FallbackMode) {
        val current = state.value.draft ?: return
        mutable.update { it.copy(draft = current.copy(fallbackMode = mode)) }
    }

    fun updateDraftSecurity(security: Security) {
        val current = state.value.draft ?: return
        if (security in current.availableModes) {
            mutable.update { it.copy(draft = current.copy(security = security)) }
        }
    }

    fun dismissDraft() {
        mutable.update { it.copy(draft = null) }
    }

    fun applyDraft(password: String, activeBackgroundLock: Boolean) {
        val now = state.value
        val draft = now.draft ?: return
        if (!now.access.ready || !validPassword(draft.security, password)) return
        val selectedForBand = now.groups[draft.ssid].orEmpty().filter {
            draft.targetBand.matches(it.band) && draft.security in it.supportedForBand &&
                (draft.selectedBssids.isEmpty() || it.bssid.lowercase() in draft.selectedBssids)
        }
        if (selectedForBand.isEmpty()) {
            notice("Tidak ada AP yang sesuai. Pindai ulang.")
            return
        }
        // Auto-band mode (no manual BSSIDs) requires active background lock so the engine can pick BSSIDs.
        val effectiveRemembered = activeBackgroundLock || draft.selectedBssids.isEmpty()
        val profile = NetworkProfile(
            ssid = draft.ssid,
            allowedBssids = selectedForBand.map { it.bssid.lowercase() }.toSet().intersect(draft.selectedBssids),
            targetBand = draft.targetBand,
            fallbackMode = draft.fallbackMode,
            security = draft.security,
            created = System.currentTimeMillis(),
            remembered = effectiveRemembered
        )
        mutable.update { it.copy(draft = null, selected = emptyList()) }
        perform {
            val previousConfig = runCatching { store.load() }.getOrDefault(StoredConfig())
            val hadExisting = previousConfig.profiles.any { it.ssid == profile.ssid }
            store.saveProfile(profile, password, lockEnabled = true)
            val problem = try {
                if (effectiveRemembered) {
                    val aps = wifi.cached(180_000L).orEmpty().filter { it.ssid == profile.ssid && profile.security in it.supportedForBand }
                    val connectedFive = wifi.readCurrentConnection(requireCompleted = true)?.takeIf {
                        profile.targetBand == TargetBand.FIVE_ONLY && it.matches(profile)
                    }?.bssid
                    val initialTarget = connectedFive ?: LockPolicy.bestTargetAp(
                        aps,
                        -82,
                        profile.targetBand,
                        profile.allowedBssids
                    )?.bssid
                        ?: LockPolicy.anyTargetAp(aps, profile.targetBand, profile.allowedBssids)?.bssid
                        ?: profile.allowedBssids.firstOrNull()
                    if (initialTarget == null && profile.targetBand == TargetBand.FIVE_ONLY) {
                        "5 GHz belum terdeteksi. Pindai ulang di dekat router."
                    } else wifi.setPinnedSuggestion(
                        profile.ssid,
                        profile.security,
                        password,
                        initialTarget,
                        disconnectOld = false
                    )
                } else {
                    wifi.setStaticSuggestions(profile, password)
                }
            } catch (error: Exception) {
                if (!hadExisting) runCatching { store.removeProfile(profile.ssid) }
                throw error
            }
            if (problem != null) {
                if (!hadExisting) runCatching { store.removeProfile(profile.ssid) }
                return@perform problem
            }
            LockEngine.resetNetworkState(profile.ssid)
            val savedConfig = store.load()
            if (effectiveRemembered) {
                val started = LockEngine.syncService(getApplication(), savedConfig)
                LockEngine.tick(getApplication())
                if (started) {
                    "Kunci ${profile.targetBand.shortLabel} aktif. Pemantau latar belakang berjalan."
                } else {
                    "Saran terdaftar, tetapi pemantau latar belakang tertahan. Periksa izin lokasi sepanjang waktu."
                }
            } else {
                LockEngine.syncService(getApplication(), savedConfig)
                "Saran statis diterima Android. Periksa koneksi aktif."
            }
        }
    }

    fun setLockEnabled(enabled: Boolean) {
        if (!state.value.access.ready && enabled) {
            notice("Aktifkan Wi-Fi dan lokasi presisi terlebih dahulu.")
            return
        }
        perform {
            val ok = LockEngine.setLockEnabled(getApplication(), enabled)
            when {
                !enabled -> "Kunci dijeda. Wi-Fi kembali ke pemilihan normal Android."
                ok -> "Kunci latar belakang diaktifkan kembali."
                else -> "Kunci aktif, tetapi pemantau latar belakang tertahan izin Android."
            }
        }
    }

    fun changeProfileBand(ssid: String, targetBand: TargetBand) {
        perform {
            store.updateProfile(ssid) { it.copy(targetBand = targetBand) }
            LockEngine.resetNetworkState(ssid)
            val cfg = store.load()
            if (cfg.lockEnabled) {
                LockEngine.syncService(getApplication(), cfg)
                LockEngine.tick(getApplication())
            }
            "Target band diperbarui ke ${targetBand.label}."
        }
    }

    fun changeProfileFallback(ssid: String, mode: FallbackMode) {
        perform {
            store.updateProfile(ssid) { it.copy(fallbackMode = mode) }
            LockEngine.resetNetworkState(ssid)
            val cfg = store.load()
            if (cfg.lockEnabled) {
                LockEngine.syncService(getApplication(), cfg)
                LockEngine.tick(getApplication())
            }
            "Mode diperbarui ke ${mode.label}."
        }
    }

    fun forceRepin(ssid: String) {
        perform {
            LockEngine.forceRepinNow(getApplication(), ssid)
                ?: "Koneksi dipaksa ulang ke band pilihan. Tunggu beberapa detik."
        }
    }

    fun retypePassword(ssid: String, password: String) {
        perform {
            val profile = store.load().profiles.find { it.ssid == ssid }
                ?: return@perform "Profil tidak ditemukan."
            if (!validPassword(profile.security, password)) {
                return@perform "Sandi harus 8–63 karakter ASCII."
            }
            val updated = profile.copy(remembered = true)
            store.saveProfile(updated, password, lockEnabled = true)
            LockEngine.resetNetworkState(ssid)
            val strictFive = updated.targetBand == TargetBand.FIVE_ONLY && updated.fallbackMode == FallbackMode.STRICT
            val aps = wifi.cached(if (strictFive) 15_000L else 180_000L).orEmpty().filter {
                it.ssid == ssid && updated.security in it.supportedForBand
            }
            val target = LockPolicy.bestTargetAp(aps, if (strictFive) Int.MIN_VALUE else -82,
                updated.targetBand, updated.allowedBssids)?.bssid
                ?: if (strictFive) {
                    LockEngine.syncService(getApplication(), store.load())
                    LockEngine.tick(getApplication())
                    return@perform "Sandi diperbarui. Menunggu hasil pindai 5 GHz."
                } else updated.allowedBssids.firstOrNull()
            val problem = wifi.forceRepin(updated.ssid, updated.security, password, target ?: return@perform run {
                wifi.setPinnedSuggestion(updated.ssid, updated.security, password, null, disconnectOld = true)
                    ?: "Sandi diperbarui. Menunggu AP ${updated.targetBand.shortLabel}."
            })
            if (problem == null) {
                val cfg = store.load()
                LockEngine.syncService(getApplication(), cfg)
                LockEngine.tick(getApplication())
                "Sandi diperbarui dan dikirim ulang ke Android."
            } else {
                problem
            }
        }
    }

    fun removeNetwork(ssid: String) {
        perform {
            val removal = runCatching { wifi.removeForSsid(ssid, disconnect = true) }
            store.removeProfile(ssid)
            LockEngine.resetNetworkState(ssid)
            val remaining = store.load()
            LockEngine.syncService(getApplication(), remaining)
            removal.getOrNull() ?: "Jaringan dan saran terkait telah dihapus."
        }
    }

    fun unlockAll() = perform {
        LockService.stop(getApplication())
        WatchdogJobService.cancel(getApplication())
        val removal = runCatching { wifi.removeAll(disconnect = true) }
        val wiped = runCatching { store.clear() }
        LockEngine.resetAllStates(getApplication())
        LockEngine.refreshTile(getApplication())
        when {
            wiped.isFailure -> "Data lokal belum sepenuhnya terhapus. Coba hapus lagi."
            removal.isFailure -> "Data lokal dihapus. Periksa izin kontrol Wi-Fi lalu ulangi penghapusan."
            else -> removal.getOrNull() ?: "Semua saran, pemantau, dan data lokal MyBandLock sudah dihapus."
        }
    }

    fun restartWatcher() {
        perform {
            val cfg = store.load()
            val ok = LockEngine.syncService(getApplication(), cfg)
            if (ok) {
                LockEngine.tick(getApplication())
                "Pemantau latar belakang kembali aktif."
            } else {
                "Android masih membatasi pemantau. Aktifkan lokasi sepanjang waktu di Setelan aplikasi."
            }
        }
    }

    private fun perform(action: () -> String?) {
        if (state.value.busy) return
        mutable.update { it.copy(busy = true) }
        viewModelScope.launch {
            val (config, registration, feedback) = withContext(Dispatchers.IO) {
                val feedback = try {
                    action()
                } catch (_: SecurityException) {
                    "Akses ditolak. Periksa izin lokasi dan kontrol Wi-Fi."
                } catch (_: Exception) {
                    "Operasi gagal. Periksa keamanan jaringan atau hapus profil dan coba lagi."
                }
                val saved = runCatching { store.load() }
                val config = saved.getOrDefault(StoredConfig())
                val registration = if (saved.isFailure) {
                    Registration.UNKNOWN
                } else {
                    runCatching { wifi.registration(config) }.getOrDefault(Registration.UNKNOWN)
                }
                Triple(config, registration, feedback)
            }
            mutable.update {
                it.copy(
                    busy = false,
                    config = config,
                    registration = registration,
                    message = feedback ?: it.message
                )
            }
        }
    }

    fun notice(text: String?) = mutable.update { it.copy(message = text) }

    override fun onCleared() {
        wifi.stop()
        wifi.unregisterSuggestionListeners()
    }
}
