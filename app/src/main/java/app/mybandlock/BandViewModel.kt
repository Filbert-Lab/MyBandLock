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

internal data class ScreenState(
    val access: Access = Access(false, false, false),
    val connection: Connection? = null,
    val groups: Map<String, List<AccessPoint>> = emptyMap(),
    val selected: List<AccessPoint> = emptyList(),
    val security: Security? = null,
    val profile: Profile? = null,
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

    fun resume() {
        foreground = true
        refreshAccess()
        if (!state.value.busy) perform { null }
    }

    fun pause() {
        foreground = false
        wifi.stop()
        timeout?.cancel()
        mutable.update { it.copy(connection = null, groups = emptyMap(), selected = emptyList(),
            security = null, scanning = false, scanNotice = null) }
    }

    private fun refreshAccess() {
        val access = wifi.access()
        if (state.value.access != access) {
            timeout?.cancel()
            mutable.update { it.copy(access = access, groups = emptyMap(), selected = emptyList(),
                security = null, scanning = false, scanNotice = null) }
        }
        mutable.update { it.copy(connection = null) }
        try {
            wifi.observe(
                onAccessChange = { if (wifi.access() != state.value.access) refreshAccess() },
                onScan = { fresh -> if (state.value.scanning) showResults(fresh) },
                onConnection = { value -> mutable.update { it.copy(connection = value) } }
            )
        } catch (_: RuntimeException) {
            notice("Status Wi-Fi belum tersedia. Periksa izin di Setelan.")
        }
    }

    fun scan() {
        val now = state.value
        if (!foreground || now.scanning || now.busy || !now.access.ready) return
        mutable.update { it.copy(scanning = true, scanNotice = null, message = null,
            selected = emptyList(), security = null) }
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
        val points = runCatching { wifi.cached()?.let(::grouped) }.getOrNull()
        val note = when {
            points == null -> "Hasil tidak dapat dibaca. Periksa izin lokasi."
            !fresh -> "Android membatasi atau menunda pemindaian. Hasil terakhir ditampilkan."
            points.isEmpty() -> "Belum ada jaringan yang terlihat. Coba lagi di dekat router."
            else -> null
        }
        mutable.update { it.copy(scanning = false, groups = points.orEmpty(), scanNotice = note) }
    }

    fun select(point: AccessPoint) {
        val now = state.value
        if (now.busy || now.scanning || now.registration != Registration.NONE ||
            point !in now.groups[point.ssid].orEmpty() || point.supported.isEmpty()) return
        val previous = now.selected.filter { it.ssid == point.ssid }
        val next = if (point in previous) previous - point else previous + point
        val modes = commonModes(next)
        if (next.isNotEmpty() && modes.isEmpty()) {
            notice("Tidak ada mode keamanan bersama. Pilih BSSID yang kompatibel.")
            return
        }
        val mode = now.security?.takeIf { previous.isNotEmpty() && it in modes } ?: modes.firstOrNull()
        mutable.update { it.copy(selected = next, security = mode, message = null) }
    }

    fun choose(mode: Security) {
        if (mode in commonModes(state.value.selected)) mutable.update { it.copy(security = mode) }
    }

    fun applySelection(password: String, remember: Boolean) {
        val now = state.value
        val mode = now.security ?: return
        if (now.scanning || now.registration != Registration.NONE || !now.access.ready ||
            mode !in commonModes(now.selected) || !validPassword(mode, password)) return
        val profile = Profile(now.selected.first().ssid, now.selected.map { it.bssid }.toSet(),
            mode, System.currentTimeMillis(), remember && mode != Security.OPEN)
        perform {
            if (wifi.registration(null) != Registration.NONE) return@perform "Hapus saran lama dahulu."
            // Write first so interruption never leaves an unidentifiable system suggestion.
            try {
                store.save(profile, password)
                val problem = wifi.suggest(profile, password)
                if (problem != null) store.clear()
                problem ?: "Saran diterima Android. Periksa koneksi aktif."
            } catch (error: Exception) {
                if (wifi.registration(profile) == Registration.MISSING) store.clear()
                throw error
            }
        }
    }

    fun reapply() {
        val now = state.value
        val profile = now.profile ?: return
        if (!profile.remembered || !now.access.ready ||
            now.registration !in listOf(Registration.REGISTERED, Registration.MISSING)) return
        perform {
            wifi.suggest(profile, store.passwordFor(profile)) ?: "Saran dikirim ulang ke Android."
        }
    }

    fun unlock() = perform {
        val removal = runCatching { wifi.removeAll() }
        val wiped = runCatching { store.clear() }
        when {
            wiped.isFailure -> "Data lokal belum sepenuhnya terhapus. Coba hapus lagi."
            removal.isFailure -> "Data lokal dihapus. Periksa izin kontrol Wi-Fi lalu ulangi penghapusan."
            else -> removal.getOrNull() ?: "Semua saran dan data lokal MyBandLock sudah dihapus."
        }
    }

    // One operation at a time. Reconcile against the system even after a partial failure or restart.
    private fun perform(action: () -> String?) {
        if (state.value.busy) return
        mutable.update { it.copy(busy = true) }
        viewModelScope.launch {
            val (profile, registration, feedback) = withContext(Dispatchers.IO) {
                val feedback = try {
                    action()
                } catch (_: SecurityException) {
                    "Akses ditolak. Periksa izin lokasi dan kontrol Wi-Fi."
                } catch (_: Exception) {
                    "Operasi gagal. Periksa keamanan jaringan atau hapus profil dan coba lagi."
                }
                val saved = runCatching { store.load() }
                val registration = if (saved.isFailure) Registration.UNKNOWN else
                    runCatching { wifi.registration(saved.getOrNull()) }.getOrDefault(Registration.UNKNOWN)
                Triple(saved.getOrNull(), registration, feedback)
            }
            mutable.update {
                it.copy(busy = false, profile = profile, registration = registration,
                    selected = if (registration == Registration.NONE) it.selected else emptyList(),
                    security = if (registration == Registration.NONE) it.security else null,
                    message = feedback ?: it.message)
            }
        }
    }

    fun notice(text: String?) = mutable.update { it.copy(message = text) }

    override fun onCleared() = wifi.stop()
}
