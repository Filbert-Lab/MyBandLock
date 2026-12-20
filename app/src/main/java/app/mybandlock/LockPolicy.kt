package app.mybandlock

internal enum class TargetBand(val label: String, val shortLabel: String) {
    FAST_FIRST("6 / 5 GHz", "6/5 GHz"),
    FIVE_ONLY("5 GHz saja", "5 GHz"),
    SIX_ONLY("6 GHz saja", "6 GHz"),
    TWO_FOUR_ONLY("2,4 GHz saja", "2,4 GHz");

    fun matches(band: Band): Boolean = when (this) {
        FAST_FIRST -> band == Band.SIX || band == Band.FIVE
        FIVE_ONLY -> band == Band.FIVE
        SIX_ONLY -> band == Band.SIX
        TWO_FOUR_ONLY -> band == Band.LOW
    }
}

internal enum class FallbackMode(val label: String, val description: String) {
    SAFE_FALLBACK(
        "Stabil (tanpa putus)",
        "Mengunci band target saat menyambung tanpa memutus Wi-Fi yang sedang aktif di tengah game atau panggilan."
    ),
    STRICT(
        "Paksa ketat",
        "Coba sambung ulang ke band pilihan. Wi-Fi bisa terputus sementara."
    )
}

internal data class NetworkLockState(
    val pinnedBssid: String? = null,
    val fallbackSince: Long? = null,
    val troubleSince: Long? = null,
    val wrongBandSince: Long? = null,
    val repinPendingSince: Long? = null,
    val lastRepinAt: Long? = null,
    val repinCount: Int = 0,
    val totalRepins: Int = 0,
    val stableOnPinSince: Long? = null,
    val hasConnectedOnce: Boolean = false,
    val authFailureCount: Int = 0,
    val savedCopyBlocking: Boolean = false,
    val needsFreshScan: Boolean = false,
    val waitingCooldown: Boolean = false,
    val borderlineSignal: Boolean = false,
    val authFailed: Boolean = false
)

internal sealed interface LockAction {
    data object None : LockAction
    data class Pin(val bssid: String) : LockAction
    data class ForceRepin(
        val bssid: String,
        val blockWrongBssidSeconds: Int = 600
    ) : LockAction
    data object ReleaseFallback : LockAction
}

internal data class LockDecision(
    val action: LockAction,
    val state: NetworkLockState
)

internal data class PolicyConfig(
    val targetBand: TargetBand = TargetBand.FAST_FIRST,
    val fallbackMode: FallbackMode = FallbackMode.SAFE_FALLBACK,
    val allowedBssids: Set<String> = emptySet(),
    /** Minimum RSSI to stay on an already-connected target AP (aligns with Android exit threshold). */
    val keepMinRssi: Int = -82,
    /** Minimum RSSI required for re-locking from fallback or roaming (margin above Android's -77 dBm 5 GHz gate). */
    val entryMinRssi: Int = -74,
    /** Strong fresh RSSI required in STRICT mode before bouncing an active connection (prevents 15–30 s blackouts). */
    val strictEntryMinRssi: Int = -70,
    /** Maximum scan age (ms) considered fresh before bouncing an active connection. */
    val freshScanMaxAgeMs: Long = 15_000L,
    /** Maximum scan age (ms) considered valid for smart roaming while connected. */
    val roamScanMaxAgeMs: Long = 45_000L,
    /** Roam to another target-band AP only if it is this much stronger. */
    val hysteresisDb: Int = 8,
    /** How long weakness/trouble must persist before falling back in SAFE_FALLBACK mode. */
    val graceMs: Long = 30_000L,
    /** Faster fallback grace if a ForceRepin hasn't reconnected, preventing long offline blackouts. */
    val repinReconnectGraceMs: Long = 14_000L,
    /** Reconnect duration (ms) after ForceRepin considered a blackout -> escalates anti-thrash backoff. */
    val blackoutThresholdMs: Long = 8_000L,
    /** Minimum time spent in fallback before re-locking. */
    val relockCooldownMs: Long = 60_000L,
    /** Confirmation delay on wrong band before ForceRepin (0 ms = instant in STRICT; 20 s in API 36+ Stabil). */
    val wrongBandConfirmMs: Long = 20_000L,
    val strictWrongBandConfirmMs: Long = 0L,
    /** Continuous stability duration on target band before resetting cooldown counter. */
    val stableResetMs: Long = 300_000L,
    val strictStableResetMs: Long = 30_000L,
    /** Duration (seconds) to block a wrong-band BSSID in Android 16+ WifiBlocklistMonitor / firmware. */
    val safeBlockWrongBssidSeconds: Int = 180,
    val strictBlockWrongBssidSeconds: Int = 1_800,
    /** True on Android 16+ (API 36+) where BSSID-only firmware blocklisting avoids hard suggestion teardown. */
    val supportsFirmwareBssidBlock: Boolean = false
) {
    fun retryDelayMs(count: Int): Long {
        if (targetBand != TargetBand.FIVE_ONLY || fallbackMode != FallbackMode.STRICT)
            return LockPolicy.repinCooldownMs(count, fallbackMode)
        return when (count) {
            0 -> 0L
            1 -> 60_000L
            2 -> 180_000L
            else -> 600_000L
        }
    }

    fun effectiveEntryRssi(strict: Boolean = false): Int {
        val base = if (strict) strictEntryMinRssi else entryMinRssi
        return if (targetBand == TargetBand.TWO_FOUR_ONLY) (base - 3).coerceAtMost(-75) else base
    }

    fun effectiveConfirmMs(): Long =
        if (fallbackMode == FallbackMode.STRICT) strictWrongBandConfirmMs else wrongBandConfirmMs

    fun effectiveStableResetMs(): Long =
        if (fallbackMode == FallbackMode.STRICT) strictStableResetMs else stableResetMs

    fun effectiveBlockSeconds(): Int =
        if (fallbackMode == FallbackMode.STRICT) strictBlockWrongBssidSeconds else safeBlockWrongBssidSeconds
}

internal object LockPolicy {

    fun repinCooldownMs(repinCount: Int, mode: FallbackMode = FallbackMode.SAFE_FALLBACK): Long =
        if (mode == FallbackMode.STRICT) {
            if (repinCount <= 0) 0L else 5_000L
        } else {
            when {
                repinCount <= 0 -> 0L
                repinCount == 1 -> 180_000L
                repinCount == 2 -> 300_000L
                else -> 600_000L
            }
        }

    /** Strongest usable AP matching [targetBand] and optional [allowedBssids]. */
    fun bestTargetAp(
        aps: List<AccessPoint>,
        minRssi: Int,
        targetBand: TargetBand = TargetBand.FAST_FIRST,
        allowedBssids: Set<String> = emptySet(),
        maxAgeMs: Long = Long.MAX_VALUE
    ): AccessPoint? {
        val candidates = aps.filter { ap ->
            ap.ageMs <= maxAgeMs &&
                targetBand.matches(ap.band) &&
                (allowedBssids.isEmpty() || ap.bssid.lowercase() in allowedBssids) &&
                ap.rssi >= minRssi
        }
        if (candidates.isEmpty()) return null
        if (targetBand == TargetBand.FAST_FIRST) {
            val bestSix = candidates.filter { it.band == Band.SIX }.maxByOrNull { it.rssi }
            if (bestSix != null) return bestSix
        }
        return candidates.maxByOrNull { it.rssi }
    }

    /** Any visible AP matching [targetBand] and optional [allowedBssids], ignoring RSSI threshold. */
    fun anyTargetAp(
        aps: List<AccessPoint>,
        targetBand: TargetBand,
        allowedBssids: Set<String>
    ): AccessPoint? {
        val candidates = aps.filter { ap ->
            targetBand.matches(ap.band) &&
                (allowedBssids.isEmpty() || ap.bssid.lowercase() in allowedBssids)
        }
        if (candidates.isEmpty()) return null
        if (targetBand == TargetBand.FAST_FIRST) {
            val bestSix = candidates.filter { it.band == Band.SIX }.maxByOrNull { it.rssi }
            if (bestSix != null) return bestSix
        }
        return candidates.maxByOrNull { it.rssi }
    }

    fun decide(
        ssid: String,
        rawState: NetworkLockState,
        aps: List<AccessPoint>,
        conn: Connection?,
        now: Long,
        config: PolicyConfig = PolicyConfig()
    ): LockDecision {
        // Any active connection on this SSID proves the password works; auto-clear transient auth failures
        // (e.g. a single weak-signal 4-way handshake timeout) so the lock engine never stays frozen.
        val state = if (conn != null && conn.ssid == ssid) {
            rawState.copy(hasConnectedOnce = true, authFailureCount = 0, authFailed = false)
        } else {
            rawState
        }

        if (state.authFailed) {
            return LockDecision(LockAction.None, state.copy(needsFreshScan = false, waitingCooldown = false))
        }

        val normalizedAllowed = config.allowedBssids.map { it.lowercase() }.toSet()
        val entryRssi = config.effectiveEntryRssi(strict = false)
        val strictEntryRssi = config.effectiveEntryRssi(strict = true)
        val usableBest = bestTargetAp(aps, config.keepMinRssi, config.targetBand, normalizedAllowed)
        val roamBest = bestTargetAp(
            aps,
            entryRssi,
            config.targetBand,
            normalizedAllowed,
            maxAgeMs = config.roamScanMaxAgeMs
        )

        // Keep a live 5 GHz link even if a scan misses it. Only a fresh
        // approved target can trigger a disruptive strict-mode retry.
        if (config.targetBand == TargetBand.FIVE_ONLY) {
            val live = conn?.takeIf { it.ssid == ssid }
            val current = live?.bssid?.lowercase()
            val onFive = live != null && band(live.frequency) == Band.FIVE
            val allowed = current != null && (normalizedAllowed.isEmpty() || current in normalizedAllowed)
            val previous = state.pinnedBssid?.lowercase()?.takeIf { id ->
                (normalizedAllowed.isEmpty() || id in normalizedAllowed) &&
                    aps.none { it.bssid.equals(id, true) && it.band != Band.FIVE }
            }
            if (live != null || config.fallbackMode == FallbackMode.STRICT) {
                val strict = config.fallbackMode == FallbackMode.STRICT
                val floor = if (strict) Int.MIN_VALUE else config.keepMinRssi
                val fresh = bestTargetAp(aps, floor, config.targetBand,
                    normalizedAllowed, config.freshScanMaxAgeMs)
                val target = when {
                    onFive && allowed -> current
                    fresh != null -> {
                        val old = aps.find { it.bssid.equals(previous, true) && it.ageMs <= config.freshScanMaxAgeMs }
                        if (old != null && old.rssi >= config.keepMinRssi &&
                            fresh.rssi < old.rssi + config.hysteresisDb) previous else fresh.bssid.lowercase()
                    }
                    else -> previous
                }
                val matched = onFive && allowed
                val stableSince = if (matched) state.stableOnPinSince ?: now else null
                val reset = stableSince != null && now - stableSince >= config.strictStableResetMs
                val wrongBand = strict && current != null && live != null &&
                    band(live.frequency) in setOf(Band.LOW, Band.SIX) && live.viaSuggestion != false
                val cooling = wrongBand && state.lastRepinAt != null &&
                    now - state.lastRepinAt < config.retryDelayMs(state.repinCount)
                val next = NetworkLockState(
                    lastRepinAt = if (reset) null else state.lastRepinAt,
                    repinCount = if (reset) 0 else state.repinCount,
                    waitingCooldown = cooling,
                    wrongBandSince = if (cooling) state.wrongBandSince ?: now else null,
                    pinnedBssid = target,
                    hasConnectedOnce = state.hasConnectedOnce,
                    totalRepins = state.totalRepins,
                    authFailureCount = state.authFailureCount,
                    stableOnPinSince = stableSince,
                    savedCopyBlocking = live != null && !matched && live.viaSuggestion == false,
                    borderlineSignal = live != null && !matched,
                    needsFreshScan = !matched && fresh == null && (target == null ||
                        (strict && !cooling && (wrongBand || conn == null)))
                )
                if (wrongBand && !cooling && fresh != null && target != null && target != current) {
                    return LockDecision(
                        LockAction.ForceRepin(target, blockWrongBssidSeconds = 60),
                        next.copy(
                            lastRepinAt = now,
                            repinCount = state.repinCount + 1,
                            totalRepins = state.totalRepins + 1,
                            repinPendingSince = now,
                            borderlineSignal = false
                        )
                    )
                }
                val action = if (target != null && target != previous) LockAction.Pin(target) else LockAction.None
                return LockDecision(action, next)
            }
        }

        // Branch A: Not currently pinned (fresh start or in safe fallback).
        if (state.pinnedBssid == null) {
            val inFallback = state.fallbackSince != null
            val cooling = inFallback && (now - state.fallbackSince) < config.relockCooldownMs
            val relockThreshold = if (inFallback) entryRssi else strictEntryRssi
            // Prefer fresh scan; if Android throttled scans, still allow cached scan >= entryRssi so relock never deadlocks.
            val relockBest = bestTargetAp(
                aps,
                relockThreshold,
                config.targetBand,
                normalizedAllowed,
                maxAgeMs = config.freshScanMaxAgeMs
            ) ?: bestTargetAp(aps, relockThreshold, config.targetBand, normalizedAllowed)

            if (relockBest != null && !cooling) {
                return LockDecision(
                    LockAction.Pin(relockBest.bssid),
                    NetworkLockState(
                        pinnedBssid = relockBest.bssid,
                        totalRepins = state.totalRepins,
                        hasConnectedOnce = state.hasConnectedOnce
                    )
                )
            }
            if (config.fallbackMode == FallbackMode.STRICT) {
                val strictFallbackTarget = anyTargetAp(aps, config.targetBand, normalizedAllowed)?.bssid
                    ?: normalizedAllowed.firstOrNull()
                return if (strictFallbackTarget != null) {
                    LockDecision(
                        LockAction.Pin(strictFallbackTarget),
                        NetworkLockState(
                            pinnedBssid = strictFallbackTarget,
                            totalRepins = state.totalRepins,
                            hasConnectedOnce = state.hasConnectedOnce
                        )
                    )
                } else {
                    LockDecision(LockAction.None, state.copy(needsFreshScan = aps.none { it.ageMs <= config.freshScanMaxAgeMs }))
                }
            }
            return if (!inFallback) {
                LockDecision(
                    LockAction.ReleaseFallback,
                    NetworkLockState(
                        fallbackSince = now,
                        totalRepins = state.totalRepins,
                        hasConnectedOnce = state.hasConnectedOnce
                    )
                )
            } else {
                val needFresh = !cooling && aps.none { it.ageMs <= config.freshScanMaxAgeMs }
                LockDecision(LockAction.None, state.copy(needsFreshScan = needFresh, waitingCooldown = false))
            }
        }

        // Branch B: Currently pinned to a target BSSID.
        val pinned = state.pinnedBssid.lowercase()
        val pinnedAllowed = normalizedAllowed.isEmpty() || pinned in normalizedAllowed
        val pinnedAp = aps.find { it.bssid.equals(pinned, ignoreCase = true) }
        val pinnedMatchesBand = pinnedAp == null || config.targetBand.matches(pinnedAp.band)

        if (!pinnedAllowed || !pinnedMatchesBand) {
            val replacement = roamBest?.bssid
                ?: usableBest?.bssid
                ?: anyTargetAp(aps, config.targetBand, normalizedAllowed)?.bssid
                ?: normalizedAllowed.firstOrNull()
            if (replacement != null) {
                return LockDecision(
                    LockAction.Pin(replacement),
                    NetworkLockState(
                        pinnedBssid = replacement,
                        totalRepins = state.totalRepins,
                        hasConnectedOnce = state.hasConnectedOnce
                    )
                )
            }
            if (config.fallbackMode == FallbackMode.SAFE_FALLBACK) {
                return LockDecision(
                    LockAction.ReleaseFallback,
                    NetworkLockState(
                        fallbackSince = now,
                        totalRepins = state.totalRepins,
                        hasConnectedOnce = state.hasConnectedOnce
                    )
                )
            }
        }

        val sameSsid = conn != null && conn.ssid == ssid
        val connBssid = conn?.bssid?.lowercase()
        val connBand = conn?.let { band(it.frequency) }
        val onPin = sameSsid && connBssid == pinned
        val onValidTargetAp = sameSsid &&
            connBssid != null &&
            connBand != null &&
            config.targetBand.matches(connBand) &&
            (normalizedAllowed.isEmpty() || connBssid in normalizedAllowed)

        // Sub-case B1: Connected on our target band (either exact pin or another allowed target AP).
        if (onPin || onValidTargetAp) {
            val currentBssid = connBssid!!
            val currentBand = connBand!!
            val currentRssi = conn.rssi

            // Smart roam / tier upgrade while connected (only from a fresh, entry-grade scan).
            if (roamBest != null && !roamBest.bssid.equals(currentBssid, ignoreCase = true)) {
                val tierUpgrade = config.targetBand == TargetBand.FAST_FIRST &&
                    currentBand == Band.FIVE &&
                    roamBest.band == Band.SIX &&
                    roamBest.rssi >= entryRssi
                val strongerSameBand = roamBest.band == currentBand &&
                    roamBest.rssi >= currentRssi + config.hysteresisDb
                if (tierUpgrade || strongerSameBand) {
                    return LockDecision(
                        LockAction.Pin(roamBest.bssid),
                        state.copy(
                            pinnedBssid = roamBest.bssid,
                            troubleSince = null,
                            wrongBandSince = null,
                            repinPendingSince = null,
                            savedCopyBlocking = false,
                            needsFreshScan = false,
                            waitingCooldown = false,
                            borderlineSignal = false,
                            stableOnPinSince = null
                        )
                    )
                }
            }

            val healthy = currentRssi >= config.keepMinRssi && conn.validated
            // In SAFE_FALLBACK, escalate backoff if a ForceRepin caused a long blackout (>= 8 s).
            val sufferedBlackout = config.fallbackMode == FallbackMode.SAFE_FALLBACK &&
                state.repinPendingSince != null &&
                (now - state.repinPendingSince) >= config.blackoutThresholdMs
            val effectiveRepinCount = if (sufferedBlackout) maxOf(state.repinCount, 2) else state.repinCount

            if (healthy || config.fallbackMode == FallbackMode.STRICT) {
                val stableSince = state.stableOnPinSince ?: now
                val resetBackoff = (now - stableSince) >= config.effectiveStableResetMs()
                val cleanState = state.copy(
                    pinnedBssid = currentBssid,
                    troubleSince = null,
                    wrongBandSince = null,
                    repinPendingSince = null,
                    savedCopyBlocking = false,
                    needsFreshScan = false,
                    waitingCooldown = false,
                    borderlineSignal = false,
                    stableOnPinSince = stableSince,
                    repinCount = if (resetBackoff) 0 else effectiveRepinCount
                )
                return if (!onPin) {
                    LockDecision(LockAction.Pin(currentBssid), cleanState)
                } else {
                    LockDecision(LockAction.None, cleanState)
                }
            }

            // SAFE_FALLBACK: connected on target band, but weak or no validated internet.
            val since = state.troubleSince ?: now
            return if (now - since >= config.graceMs) {
                LockDecision(
                    LockAction.ReleaseFallback,
                    NetworkLockState(
                        fallbackSince = now,
                        totalRepins = state.totalRepins,
                        hasConnectedOnce = state.hasConnectedOnce
                    )
                )
            } else {
                LockDecision(
                    LockAction.None,
                    state.copy(
                        troubleSince = since,
                        wrongBandSince = null,
                        repinPendingSince = null,
                        savedCopyBlocking = false,
                        needsFreshScan = false,
                        waitingCooldown = false,
                        borderlineSignal = false,
                        stableOnPinSince = null
                    )
                )
            }
        }

        // Sub-case B2: Connected to a different Wi-Fi network altogether — leave it alone.
        if (conn != null && conn.ssid != ssid) {
            return LockDecision(
                LockAction.None,
                state.copy(
                    troubleSince = null,
                    wrongBandSince = null,
                    repinPendingSince = null,
                    savedCopyBlocking = false,
                    needsFreshScan = false,
                    waitingCooldown = false,
                    borderlineSignal = false,
                    stableOnPinSince = null
                )
            )
        }

        // Sub-case B3: Connected to the SAME SSID, but on the WRONG band or a disallowed BSSID!
        // (Catches Wi-Fi firmware/driver roaming to 2.4 GHz on an active suggestion,
        // as well as a user-saved Wi-Fi copy beating the suggestion.)
        if (sameSsid) {
            if (conn.viaSuggestion == false) {
                val target = roamBest?.bssid ?: usableBest?.bssid
                if (target != null) {
                    val nextState = state.copy(
                        pinnedBssid = target,
                        savedCopyBlocking = true,
                        troubleSince = null,
                        wrongBandSince = null,
                        repinPendingSince = null,
                        needsFreshScan = false,
                        waitingCooldown = false,
                        borderlineSignal = false,
                        stableOnPinSince = null
                    )
                    return if (target != pinned) {
                        LockDecision(LockAction.Pin(target), nextState)
                    } else {
                        LockDecision(LockAction.None, nextState)
                    }
                }
                val since = state.troubleSince ?: now
                return if (config.fallbackMode == FallbackMode.SAFE_FALLBACK && now - since >= config.graceMs) {
                    LockDecision(
                        LockAction.ReleaseFallback,
                        NetworkLockState(
                            fallbackSince = now,
                            totalRepins = state.totalRepins,
                            hasConnectedOnce = state.hasConnectedOnce
                        )
                    )
                } else {
                    LockDecision(
                        LockAction.None,
                        state.copy(
                            troubleSince = since,
                            savedCopyBlocking = true,
                            wrongBandSince = null,
                            repinPendingSince = null,
                            needsFreshScan = false,
                            waitingCooldown = false,
                            borderlineSignal = false,
                            stableOnPinSince = null
                        )
                    )
                }
            }

            // Connected via our suggestion (or unknown ephemeral flag): firmware roamed off target band!
            // On Android 11–15, ForceRepin MUST tear down the active Wi-Fi connection.
            // In SAFE_FALLBACK ("Stabil"), NEVER hard-disconnect a working Wi-Fi connection on Android 11–15
            // (matches reference BandLock behavior: zero mid-game/mid-call drops; firmware often roams back on its own).
            if (config.fallbackMode == FallbackMode.SAFE_FALLBACK && !config.supportsFirmwareBssidBlock) {
                return LockDecision(
                    LockAction.None,
                    state.copy(
                        wrongBandSince = null,
                        repinPendingSince = null,
                        troubleSince = null,
                        savedCopyBlocking = false,
                        needsFreshScan = false,
                        waitingCooldown = false,
                        borderlineSignal = true,
                        stableOnPinSince = null
                    )
                )
            }

            // Other strict targets retain the reconnect policy. FIVE_ONLY returns above.
            // 0 ms confirm delay on first jump, flat 5 s safety floor between retries — never parks on 2.4 GHz.
            if (config.fallbackMode == FallbackMode.STRICT) {
                val freshAps = aps.filter { it.ageMs <= config.freshScanMaxAgeMs }
                val strictTarget = bestTargetAp(freshAps, config.keepMinRssi, config.targetBand, normalizedAllowed)?.bssid
                    ?: bestTargetAp(aps, config.keepMinRssi, config.targetBand, normalizedAllowed)?.bssid
                    ?: anyTargetAp(aps, config.targetBand, normalizedAllowed)?.bssid
                    ?: normalizedAllowed.firstOrNull()
                    ?: pinned
                val since = state.wrongBandSince ?: now
                val confirmed = (now - since) >= config.effectiveConfirmMs()
                val cooldown = repinCooldownMs(state.repinCount, FallbackMode.STRICT)
                val sinceLastRepin = state.lastRepinAt?.let { now - it } ?: Long.MAX_VALUE
                if (confirmed && sinceLastRepin >= cooldown) {
                    return LockDecision(
                        LockAction.ForceRepin(strictTarget, config.effectiveBlockSeconds()),
                        state.copy(
                            pinnedBssid = strictTarget,
                            wrongBandSince = null,
                            repinPendingSince = now,
                            troubleSince = null,
                            savedCopyBlocking = false,
                            needsFreshScan = false,
                            waitingCooldown = false,
                            borderlineSignal = false,
                            stableOnPinSince = null,
                            lastRepinAt = now,
                            repinCount = (state.repinCount + 1).coerceAtMost(5),
                            totalRepins = state.totalRepins + 1
                        )
                    )
                }
                return LockDecision(
                    LockAction.None,
                    state.copy(
                        wrongBandSince = since,
                        repinPendingSince = null,
                        troubleSince = null,
                        savedCopyBlocking = false,
                        needsFreshScan = false,
                        waitingCooldown = true,
                        borderlineSignal = false,
                        stableOnPinSince = null
                    )
                )
            }

            // SAFE_FALLBACK on Android 16+ (API 36+) with hardware BSSID blocklisting:
            // Wait 20 s so brief firmware dips self-recover, require a fresh strong scan (>= -70 dBm),
            // and enforce anti-thrash backoff (180 s -> 300 s -> 600 s).
            val freshAps = aps.filter { it.ageMs <= config.freshScanMaxAgeMs }
            val repinRssiGate = config.effectiveEntryRssi(strict = true)
            val freshStrongBest = bestTargetAp(freshAps, repinRssiGate, config.targetBand, normalizedAllowed)

            val since = state.wrongBandSince ?: now
            val confirmMs = config.effectiveConfirmMs()
            val confirmed = (now - since) >= confirmMs
            val cooldown = repinCooldownMs(state.repinCount, config.fallbackMode)
            val sinceLastRepin = state.lastRepinAt?.let { now - it } ?: Long.MAX_VALUE
            val cooldownElapsed = sinceLastRepin >= cooldown

            // Only bounce when stuck >= 20 s AND cooldown elapsed AND a FRESH scan proves strong target signal.
            if (confirmed && cooldownElapsed && freshStrongBest != null) {
                return LockDecision(
                    LockAction.ForceRepin(freshStrongBest.bssid, config.effectiveBlockSeconds()),
                    state.copy(
                        pinnedBssid = freshStrongBest.bssid,
                        wrongBandSince = null,
                        repinPendingSince = now,
                        troubleSince = null,
                        savedCopyBlocking = false,
                        needsFreshScan = false,
                        waitingCooldown = false,
                        borderlineSignal = false,
                        stableOnPinSince = null,
                        lastRepinAt = now,
                        repinCount = (state.repinCount + 1).coerceAtMost(5),
                        totalRepins = state.totalRepins + 1
                    )
                )
            }

            // While waiting for 20 s confirmation or cooldown -> keep Wi-Fi smoothly connected!
            if (!confirmed || !cooldownElapsed) {
                return LockDecision(
                    LockAction.None,
                    state.copy(
                        wrongBandSince = since,
                        repinPendingSince = null,
                        troubleSince = null,
                        savedCopyBlocking = false,
                        // Request one fresh scan right near the end of the confirm window if cooldown is clear.
                        needsFreshScan = cooldownElapsed && (now - since) >= (confirmMs - 4_000L).coerceAtLeast(0L) && freshAps.isEmpty(),
                        waitingCooldown = confirmed && !cooldownElapsed,
                        borderlineSignal = false,
                        stableOnPinSince = null
                    )
                )
            }

            // Confirm & cooldown elapsed, but no fresh scan yet -> request ONE fresh scan without disconnecting.
            if (freshAps.isEmpty()) {
                return LockDecision(
                    LockAction.None,
                    state.copy(
                        wrongBandSince = since,
                        repinPendingSince = null,
                        troubleSince = null,
                        savedCopyBlocking = false,
                        needsFreshScan = true,
                        waitingCooldown = false,
                        borderlineSignal = true,
                        stableOnPinSince = null
                    )
                )
            }

            // Fresh scan proved target band is < -70 dBm (marginal/noisy) -> DO NOT disconnect into a blackout!
            return LockDecision(
                LockAction.None,
                state.copy(
                    wrongBandSince = null,
                    repinPendingSince = null,
                    troubleSince = null,
                    savedCopyBlocking = false,
                    needsFreshScan = false,
                    waitingCooldown = false,
                    borderlineSignal = true,
                    stableOnPinSince = null
                )
            )
        }

        // Sub-case B4: Disconnected from Wi-Fi (`conn == null`).
        if (state.repinPendingSince != null && config.fallbackMode == FallbackMode.SAFE_FALLBACK) {
            if (now - state.repinPendingSince >= config.repinReconnectGraceMs) {
                return LockDecision(
                    LockAction.ReleaseFallback,
                    NetworkLockState(
                        fallbackSince = now,
                        totalRepins = state.totalRepins,
                        hasConnectedOnce = state.hasConnectedOnce
                    )
                )
            }
        }

        val disconnectBest = bestTargetAp(aps, strictEntryRssi, config.targetBand, normalizedAllowed)
        if (disconnectBest != null && !disconnectBest.bssid.equals(pinned, ignoreCase = true) &&
            (pinnedAp == null || disconnectBest.rssi >= pinnedAp.rssi + config.hysteresisDb)
        ) {
            return LockDecision(
                LockAction.Pin(disconnectBest.bssid),
                state.copy(
                    pinnedBssid = disconnectBest.bssid,
                    troubleSince = null,
                    wrongBandSince = null,
                    savedCopyBlocking = false,
                    needsFreshScan = false,
                    waitingCooldown = false,
                    borderlineSignal = false,
                    stableOnPinSince = null
                )
            )
        }

        if (config.fallbackMode == FallbackMode.SAFE_FALLBACK && disconnectBest == null) {
            val since = state.troubleSince ?: now
            return if (now - since >= config.graceMs) {
                LockDecision(
                    LockAction.ReleaseFallback,
                    NetworkLockState(
                        fallbackSince = now,
                        totalRepins = state.totalRepins,
                        hasConnectedOnce = state.hasConnectedOnce
                    )
                )
            } else {
                LockDecision(
                    LockAction.None,
                    state.copy(
                        troubleSince = since,
                        wrongBandSince = null,
                        savedCopyBlocking = false,
                        needsFreshScan = aps.none { it.ageMs <= config.freshScanMaxAgeMs },
                        waitingCooldown = false,
                        borderlineSignal = false,
                        stableOnPinSince = null
                    )
                )
            }
        }

        return LockDecision(
            LockAction.None,
            state.copy(
                troubleSince = null,
                wrongBandSince = null,
                savedCopyBlocking = false,
                needsFreshScan = false,
                waitingCooldown = false,
                borderlineSignal = false,
                stableOnPinSince = null
            )
        )
    }
}

internal fun networkStatusLabel(
    lockEnabled: Boolean,
    profile: NetworkProfile,
    state: NetworkLockState,
    conn: Connection?
): String = when {
    state.authFailed -> "Sandi Wi-Fi salah"
    !lockEnabled -> "Kunci dijeda"
    !profile.remembered -> {
        val matched = conn != null && conn.matches(profile)
        if (matched) "Saran statis · ${band(conn.frequency).label}" else "Saran statis terdaftar"
    }
    state.pinnedBssid != null && conn != null && conn.matches(profile) &&
        conn.bssid.equals(state.pinnedBssid, ignoreCase = true) ->
        "Terkunci · ${band(conn.frequency).label}"
    state.savedCopyBlocking -> "Tertahan profil Wi-Fi tersimpan Android"
    state.repinPendingSince != null && conn == null -> "Menyambung ulang ke ${profile.targetBand.shortLabel}…"
    state.waitingCooldown -> "Menarik kembali ke ${profile.targetBand.shortLabel}…"
    state.wrongBandSince != null -> "Memantau kestabilan ${profile.targetBand.shortLabel}…"
    state.borderlineSignal -> "Di luar target · menunggu perpindahan Android"
    state.pinnedBssid != null -> "Menunggu ${profile.targetBand.shortLabel}"
    state.fallbackSince != null -> "Fallback · Wi-Fi normal (menunggu ${profile.targetBand.shortLabel})"
    else -> "Memulai kunci…"
}
