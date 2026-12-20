package app.mybandlock

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.service.quicksettings.TileService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal data class TickResult(
    val quickRecheckDelayMs: Long? = null,
    val requestFreshScan: Boolean = false,
    val rescueScan: Boolean = false,
    val multiTargetApVisible: Boolean = false
)

internal data class LockRuntimeState(
    val serviceRunning: Boolean = false,
    val serviceRefused: Boolean = false,
    val approval: SuggestionApproval = SuggestionApproval.UNKNOWN,
    val connection: Connection? = null,
    val states: Map<String, NetworkLockState> = emptyMap(),
    val lastError: String? = null
)

/**
 * Coordinates the background watcher, LockPolicy evaluation, and Android Wi-Fi suggestions.
 */
internal object LockEngine {
    private const val MAX_SCAN_AGE_MS = 180_000L

    private val mutableRuntime = MutableStateFlow(LockRuntimeState())
    val runtime = mutableRuntime.asStateFlow()

    private val lock = Any()
    private var lastAlertKey: String? = null

    fun setServiceRunning(running: Boolean, refused: Boolean = false) {
        mutableRuntime.update {
            it.copy(
                serviceRunning = running,
                serviceRefused = if (running) false else refused
            )
        }
    }

    fun updateLiveConnection(connection: Connection?) {
        mutableRuntime.update { it.copy(connection = connection) }
    }

    fun updateApproval(ctx: Context, approval: SuggestionApproval) {
        mutableRuntime.update { it.copy(approval = approval) }
        when (approval) {
            SuggestionApproval.PENDING -> notifyOnce(
                ctx,
                "approval_pending",
                "Setujui saran Wi-Fi MyBandLock",
                "Ketuk Izinkan pada notifikasi sistem Android agar MyBandLock dapat mengelola koneksi band."
            )
            SuggestionApproval.REJECTED -> notifyOnce(
                ctx,
                "approval_rejected",
                "Saran Wi-Fi diblokir Android",
                "Buka Setelan Wi-Fi dan izinkan kembali kontrol jaringan untuk MyBandLock."
            )
            SuggestionApproval.APPROVED -> {
                if (lastAlertKey == "approval_pending" || lastAlertKey == "approval_rejected") {
                    clearAlert(ctx)
                }
            }
            SuggestionApproval.UNKNOWN -> Unit
        }
    }

    fun onAuthFailure(ctx: Context, ssid: String) {
        var tripped = false
        synchronized(lock) {
            val current = mutableRuntime.value.states[ssid] ?: NetworkLockState()
            val failures = current.authFailureCount + 1
            // If this profile has already connected cleanly before, a single auth callback is
            // almost always a weak-signal 4-way handshake timeout (reasonCode 23), not a wrong password.
            tripped = !current.hasConnectedOnce || failures >= 3
            mutableRuntime.update {
                it.copy(
                    states = it.states + (
                        ssid to current.copy(
                            authFailureCount = failures,
                            authFailed = tripped
                        )
                    )
                )
            }
        }
        if (tripped) {
            notifyOnce(
                ctx,
                "auth_failed",
                "Sandi Wi-Fi ditolak",
                "Router menolak sandi pada salah satu profil. Buka MyBandLock untuk mengetik ulang sandi."
            )
        }
    }

    fun resetNetworkState(ssid: String) {
        synchronized(lock) {
            mutableRuntime.update { it.copy(states = it.states - ssid, lastError = null) }
        }
    }

    fun resetAllStates(ctx: Context) {
        synchronized(lock) {
            mutableRuntime.update {
                it.copy(states = emptyMap(), lastError = null, serviceRefused = false)
            }
            clearAlert(ctx)
        }
    }

    /**
     * Synchronizes background service + watchdog with stored profiles and lockEnabled state.
     */
    fun syncService(ctx: Context, config: StoredConfig? = null): Boolean {
        val appCtx = ctx.applicationContext
        val effective = config ?: runCatching { ProfileStore(appCtx).load() }.getOrDefault(StoredConfig())
        val needsWatcher = effective.lockEnabled && effective.profiles.any { it.remembered }
        var started = true
        if (needsWatcher) {
            WatchdogJobService.schedule(appCtx)
            if (!mutableRuntime.value.serviceRunning) {
                started = LockService.start(appCtx)
                if (!started) {
                    mutableRuntime.update { it.copy(serviceRefused = true) }
                }
            } else {
                LockService.nudge(appCtx)
            }
        } else {
            WatchdogJobService.cancel(appCtx)
            LockService.stop(appCtx)
        }
        refreshTile(appCtx)
        return started
    }

    /**
     * Pauses or resumes the active lock without deleting stored profiles or passwords.
     */
    fun setLockEnabled(ctx: Context, enabled: Boolean): Boolean {
        val appCtx = ctx.applicationContext
        val store = ProfileStore(appCtx)
        val wifi = WifiBandController(appCtx)
        store.setLockEnabled(enabled)
        val config = store.load()
        synchronized(lock) {
            mutableRuntime.update {
                it.copy(
                    states = config.profiles.associate { p -> p.ssid to NetworkLockState() },
                    lastError = null
                )
            }
        }
        if (enabled) {
            clearAlert(appCtx)
            return syncService(appCtx, config)
        } else {
            WatchdogJobService.cancel(appCtx)
            LockService.stop(appCtx)
            // Unpin remembered profiles so Android uses normal Wi-Fi without losing saved connection.
            for (profile in config.profiles) {
                if (profile.remembered) {
                    val pw = runCatching { store.passwordFor(profile) }.getOrNull()
                    if (pw != null) {
                        runCatching {
                            wifi.setPinnedSuggestion(profile.ssid, profile.security, pw, null, disconnectOld = false)
                        }
                    }
                }
            }
            clearAlert(appCtx)
            refreshTile(appCtx)
            return true
        }
    }

    /**
     * Immediately forces Android to reconnect [ssid] to the strongest target-band BSSID.
     */
    fun forceRepinNow(ctx: Context, ssid: String): String? {
        val appCtx = ctx.applicationContext
        val store = ProfileStore(appCtx)
        val wifi = WifiBandController(appCtx)
        if (!wifi.access().ready) return "Aktifkan Wi-Fi dan lokasi presisi terlebih dahulu."
        val config = store.load()
        val profile = config.profiles.find { it.ssid == ssid } ?: return "Profil tidak ditemukan."
        if (!profile.remembered) {
            return "Aktifkan mode kunci latar belakang (simpan sandi terenkripsi) untuk paksa kunci ulang."
        }
        val pw = runCatching { store.passwordFor(profile) }.getOrNull()
            ?: return "Sandi terenkripsi tidak tersedia. Hapus profil dan atur ulang."
        val aps = wifi.cached(MAX_SCAN_AGE_MS).orEmpty().filter { it.ssid == ssid }
        val current = wifi.readCurrentConnection() ?: mutableRuntime.value.connection
        if (current?.matches(profile) == true) return "Sudah terhubung ke band pilihan."
        val target = if (profile.targetBand == TargetBand.FIVE_ONLY) {
            val strict = profile.fallbackMode == FallbackMode.STRICT
            LockPolicy.bestTargetAp(aps.filter { profile.security in it.supportedForBand },
                if (strict) Int.MIN_VALUE else -70, profile.targetBand, profile.allowedBssids, 15_000L)?.bssid
                ?: return if (strict) "Pindai ulang untuk menemukan 5 GHz yang sesuai."
                    else "Belum ada sinyal 5 GHz kuat dan baru. Pindai ulang di dekat router."
        } else LockPolicy.bestTargetAp(aps, -95, profile.targetBand, profile.allowedBssids)?.bssid
            ?: LockPolicy.anyTargetAp(aps, profile.targetBand, profile.allowedBssids)?.bssid
            ?: profile.allowedBssids.firstOrNull()
            ?: mutableRuntime.value.states[ssid]?.pinnedBssid
            ?: return "Belum ada AP ${profile.targetBand.shortLabel} terdeteksi. Pindai ulang di dekat router."

        val now = System.currentTimeMillis()
        val liveConn = wifi.readCurrentConnection(requireCompleted = true)
        val blockWrongBssid = liveConn != null &&
            liveConn.ssid == ssid &&
            liveConn.viaSuggestion != false &&
            !liveConn.bssid.equals(target, ignoreCase = true)
        val blockSeconds = when {
            profile.fallbackMode != FallbackMode.STRICT -> 180
            profile.targetBand == TargetBand.FIVE_ONLY -> 60
            else -> 1_800
        }
        val error = wifi.forceRepin(
            profile.ssid,
            profile.security,
            pw,
            target,
            blockWrongBssidSeconds = if (blockWrongBssid) blockSeconds else 0,
            allowFirmwareBssidBlock = blockWrongBssid
        )
        synchronized(lock) {
            val prev = mutableRuntime.value.states[ssid] ?: NetworkLockState()
            val updated = prev.copy(
                pinnedBssid = target,
                fallbackSince = null,
                troubleSince = null,
                wrongBandSince = null,
                repinPendingSince = now,
                savedCopyBlocking = false,
                needsFreshScan = false,
                borderlineSignal = false,
                authFailed = false,
                lastRepinAt = now,
                repinCount = prev.repinCount + 1,
                totalRepins = prev.totalRepins + 1
            )
            mutableRuntime.update {
                it.copy(
                    states = it.states + (ssid to updated),
                    lastError = error
                )
            }
        }
        refreshTile(appCtx)
        return error
    }

    /**
     * Evaluates all active profiles once against current scans & connection.
     */
    fun tick(
        ctx: Context,
        liveConnection: Connection? = null,
        connectionKnown: Boolean = false
    ): TickResult {
        val appCtx = ctx.applicationContext
        val wifi = WifiBandController(appCtx)
        val store = ProfileStore(appCtx)
        val config = runCatching { store.load() }.getOrDefault(StoredConfig())
        if (!config.lockEnabled || config.profiles.isEmpty() || !wifi.access().ready) {
            return TickResult()
        }

        val allAps = wifi.cached(MAX_SCAN_AGE_MS) ?: return TickResult()
        val conn = if (connectionKnown) {
            liveConnection
        } else {
            liveConnection ?: mutableRuntime.value.connection ?: wifi.readCurrentConnection()
        }
        val now = System.currentTimeMillis()
        var quickDelayMs: Long? = null
        var requestFreshScan = false
        var rescueScan = false
        var multiTargetApVisible = false
        var blockingDetected = false
        var connectedOnProfile = false
        var lastErr: String? = null

        synchronized(lock) {
            val currentMap = mutableRuntime.value.states.toMutableMap()
            val activeSsids = config.profiles.map { it.ssid }.toSet()
            currentMap.keys.retainAll(activeSsids)

            for (profile in config.profiles) {
                if (!profile.remembered) continue
                val pw = runCatching { store.passwordFor(profile) }.getOrNull() ?: continue
                if (conn != null && conn.ssid == profile.ssid) {
                    connectedOnProfile = true
                }
                val mine = allAps.filter { it.ssid == profile.ssid && profile.security in it.supportedForBand }
                val targetAps = mine.filter { ap ->
                    profile.targetBand.matches(ap.band) &&
                        (profile.allowedBssids.isEmpty() || ap.bssid.lowercase() in profile.allowedBssids)
                }
                if (targetAps.size > 1) multiTargetApVisible = true

                val prev = currentMap[profile.ssid] ?: NetworkLockState()
                val policyConfig = PolicyConfig(
                    targetBand = profile.targetBand,
                    fallbackMode = profile.fallbackMode,
                    allowedBssids = profile.allowedBssids,
                    supportsFirmwareBssidBlock = Build.VERSION.SDK_INT >= 36
                )
                val decision = LockPolicy.decide(profile.ssid, prev, mine, conn, now, policyConfig)
                val registered = wifi.registeredForSsid(profile.ssid)
                val hasSuggestion = registered.isNotEmpty()
                val fiveOnly = profile.targetBand == TargetBand.FIVE_ONLY
                val liveProfile = conn?.ssid == profile.ssid
                val pin = decision.state.pinnedBssid
                val reconcile = fiveOnly && !liveProfile && pin != null &&
                    (registered.size != 1 || !registered.single().bssid?.toString().equals(pin, true))
                var applied = true

                when (val action = decision.action) {
                    is LockAction.Pin -> {
                        val err = wifi.setPinnedSuggestion(
                            profile.ssid,
                            profile.security,
                            pw,
                            action.bssid,
                            disconnectOld = false,
                            preserveExisting = fiveOnly && liveProfile
                        )
                        if (err != null) {
                            lastErr = err
                            applied = false
                        }
                    }
                    is LockAction.ForceRepin -> {
                        if (fiveOnly) {
                            // A callback may be stale by the time this tick acquires the lock.
                            val live = wifi.readCurrentConnection(requireCompleted = true)
                            if (live == null || live.ssid != profile.ssid || live.viaSuggestion == false ||
                                live.frequency != conn?.frequency || !live.bssid.equals(conn.bssid, true)
                            ) continue
                        }
                        val canBlockFirmwareBssid = conn != null &&
                            conn.ssid == profile.ssid &&
                            conn.viaSuggestion != false &&
                            decision.state.repinCount <= 1
                        val err = wifi.forceRepin(
                            profile.ssid,
                            profile.security,
                            pw,
                            action.bssid,
                            blockWrongBssidSeconds = action.blockWrongBssidSeconds,
                            allowFirmwareBssidBlock = canBlockFirmwareBssid
                        )
                        if (err != null) lastErr = err
                        quickDelayMs = minDelay(quickDelayMs, 3_100L)
                    }
                    LockAction.ReleaseFallback -> {
                        val err = wifi.setPinnedSuggestion(
                            profile.ssid,
                            profile.security,
                            pw,
                            null,
                            disconnectOld = false
                        )
                        if (err != null) lastErr = err
                    }
                    LockAction.None -> {
                        val waitingForFive = profile.targetBand == TargetBand.FIVE_ONLY &&
                            decision.state.pinnedBssid == null && decision.state.fallbackSince == null
                        if ((!hasSuggestion || reconcile) && !waitingForFive && !decision.state.authFailed) {
                            val err = wifi.setPinnedSuggestion(
                                profile.ssid,
                                profile.security,
                                pw,
                                decision.state.pinnedBssid,
                                disconnectOld = false
                            )
                            if (err != null) lastErr = err
                        }
                    }
                }

                currentMap[profile.ssid] = if (applied) decision.state else prev
                if (decision.state.needsFreshScan) requestFreshScan = true
                val wrongSince = decision.state.wrongBandSince
                if (wrongSince != null) {
                    val confirmRem = (policyConfig.effectiveConfirmMs() - (now - wrongSince)).coerceAtLeast(0L)
                    val cooldownRem = if (decision.state.lastRepinAt != null) {
                        val cd = policyConfig.retryDelayMs(decision.state.repinCount)
                        (cd - (now - decision.state.lastRepinAt)).coerceAtLeast(0L)
                    } else {
                        0L
                    }
                    val waitMs = maxOf(confirmRem, cooldownRem) + 200L
                    quickDelayMs = minDelay(quickDelayMs, waitMs.coerceAtLeast(1_000L))
                }
                val repinSince = decision.state.repinPendingSince
                if (repinSince != null && conn == null) {
                    val elapsed = now - repinSince
                    if (elapsed >= 3_000L) {
                        rescueScan = true
                    } else {
                        quickDelayMs = minDelay(quickDelayMs, (3_100L - elapsed).coerceAtLeast(400L))
                    }
                }
                if (decision.state.savedCopyBlocking) blockingDetected = true
            }

            mutableRuntime.update {
                it.copy(
                    connection = conn,
                    states = currentMap.toMap(),
                    lastError = lastErr
                )
            }
        }

        if (connectedOnProfile && lastAlertKey == "auth_failed") {
            clearAlert(appCtx)
        }
        if (blockingDetected) {
            notifyOnce(
                appCtx,
                "saved_copy_blocking",
                "Profil Wi-Fi lama menghalangi kunci",
                "Android memakai profil tersimpan lama. Buka Setelan Wi-Fi lalu pilih Lupakan pada jaringan tersebut."
            )
        } else if (lastAlertKey == "saved_copy_blocking") {
            clearAlert(appCtx)
        }

        refreshTile(appCtx)
        return TickResult(
            quickRecheckDelayMs = quickDelayMs,
            requestFreshScan = requestFreshScan,
            rescueScan = rescueScan,
            multiTargetApVisible = multiTargetApVisible
        )
    }

    private fun minDelay(a: Long?, b: Long): Long = if (a == null) b else minOf(a, b)

    fun summaryText(config: StoredConfig, rt: LockRuntimeState): String {
        if (!config.lockEnabled) return "Kunci dijeda"
        val active = config.profiles.filter { it.remembered }
        if (active.isEmpty()) return "Saran statis terdaftar"
        val conn = rt.connection
        val matching = conn?.ssid?.let { ssid -> active.find { it.ssid == ssid } }
        val focused = matching ?: active.first()
        val state = rt.states[focused.ssid] ?: NetworkLockState()
        val base = when {
            state.authFailed -> "Sandi Wi-Fi ditolak · ketuk untuk perbaiki"
            state.savedCopyBlocking -> "Tertahan profil Wi-Fi tersimpan Android"
            state.repinPendingSince != null && conn == null -> "Menyambung ulang ke ${focused.targetBand.shortLabel}…"
            state.needsFreshScan -> "Menunggu hasil pindai baru"
            state.waitingCooldown -> "Menunggu sebelum mencoba ${focused.targetBand.shortLabel} lagi"
            state.wrongBandSince != null -> "Memantau kestabilan ${focused.targetBand.shortLabel}…"
            state.borderlineSignal -> "Di luar target · menunggu perpindahan Android"
            state.pinnedBssid != null && conn != null && conn.matches(focused) &&
                conn.bssid.equals(state.pinnedBssid, ignoreCase = true) ->
                "Terkunci · ${band(conn.frequency).label}"
            state.fallbackSince != null -> "Fallback · menunggu ${focused.targetBand.shortLabel}"
            state.pinnedBssid != null -> "Siaga · mengunci ${focused.targetBand.shortLabel}"
            else -> "Memantau ${focused.targetBand.shortLabel}…"
        }
        return if (active.size > 1) "$base (${active.size} jaringan)" else base
    }

    fun hasUnsettledProfile(config: StoredConfig, rt: LockRuntimeState): Boolean =
        config.profiles.any { p ->
            if (!p.remembered) return@any false
            val s = rt.states[p.ssid] ?: return@any true
            s.pinnedBssid == null || s.troubleSince != null || s.wrongBandSince != null ||
                s.repinPendingSince != null || s.borderlineSignal || s.savedCopyBlocking
        }

    private fun notifyOnce(ctx: Context, key: String, title: String, text: String) {
        if (lastAlertKey == key) return
        lastAlertKey = key
        LockNotifications.postAlert(ctx, title, text)
    }

    private fun clearAlert(ctx: Context) {
        lastAlertKey = null
        LockNotifications.cancelAlert(ctx)
    }

    fun refreshTile(ctx: Context) {
        runCatching {
            TileService.requestListeningState(ctx, ComponentName(ctx, LockTileService::class.java))
        }
    }
}
