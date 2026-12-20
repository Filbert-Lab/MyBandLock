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
        "Fallback aman",
        "Pindah sementara ke band lain jika sinyal target hilang, lalu kunci ulang otomatis."
    ),
    STRICT(
        "Kunci ketat",
        "Tanpa jeda konfirmasi: langsung menarik koneksi kembali ke band target bila perangkat berpindah."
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
    /** Minimum RSSI required before ForceRepin or re-locking from fallback (margin above Android's -77 dBm 5 GHz entry gate). */
    val entryMinRssi: Int = -75,
    /** Entry RSSI floor in STRICT mode (matches Android's own -77 dBm 5/6 GHz entry gate). */
    val strictEntryMinRssi: Int = -77,
    /** Maximum scan age (ms) considered fresh. When Android throttles background scans, cached scans remain usable after confirm delay. */
    val freshScanMaxAgeMs: Long = 25_000L,
    /** Maximum scan age (ms) considered valid for smart roaming while connected. */
    val roamScanMaxAgeMs: Long = 45_000L,
    /** Roam to another target-band AP only if it is this much stronger. */
    val hysteresisDb: Int = 8,
    /** How long weakness/trouble must persist before falling back in SAFE_FALLBACK mode. */
    val graceMs: Long = 30_000L,
    /** Faster fallback grace if a ForceRepin hasn't reconnected, preventing long offline blackouts. */
    val repinReconnectGraceMs: Long = 14_000L,
    /** Minimum time spent in fallback before re-locking. */
    val relockCooldownMs: Long = 60_000L,
    /** Brief confirmation delay on wrong band before ForceRepin (0 ms = instant in STRICT mode). */
    val wrongBandConfirmMs: Long = 3_000L,
    val strictWrongBandConfirmMs: Long = 0L,
    /** Continuous stability duration on target band before resetting anti-flap backoff. */
    val stableResetMs: Long = 180_000L,
    val strictStableResetMs: Long = 45_000L,
    /** Duration (seconds) to block a wrong-band BSSID in Android 16+ WifiBlocklistMonitor / firmware. */
    val safeBlockWrongBssidSeconds: Int = 180,
    val strictBlockWrongBssidSeconds: Int = 1_800
) {
    fun effectiveEntryRssi(strict: Boolean = false): Int {
        val base = if (strict) strictEntryMinRssi else entryMinRssi
        return if (targetBand == TargetBand.TWO_FOUR_ONLY) (base - 3).coerceAtMost(-78) else base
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
            when {
                repinCount <= 0 -> 0L
                repinCount == 1 -> 2_500L
                repinCount == 2 -> 5_000L
                else -> 8_000L
            }
        } else {
            when {
                repinCount <= 0 -> 0L
                repinCount == 1 -> 20_000L
                repinCount == 2 -> 45_000L
                else -> 90_000L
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
                    repinCount = if (resetBackoff) 0 else state.repinCount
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
            val freshAps = aps.filter { it.ageMs <= config.freshScanMaxAgeMs }
            val since = state.wrongBandSince ?: now
            val confirmMs = config.effectiveConfirmMs()
            val confirmed = (now - since) >= confirmMs
            val cooldown = repinCooldownMs(state.repinCount, config.fallbackMode)
            val cooldownElapsed = state.lastRepinAt == null || (now - state.lastRepinAt) >= cooldown

            // STRICT mode: zero-delay recovery! Never wait for a fresh scan or stay parked on 2.4 GHz
            // due to borderline RSSI — pull the connection back to the target band immediately.
            if (config.fallbackMode == FallbackMode.STRICT) {
                val strictTarget = bestTargetAp(freshAps, config.keepMinRssi, config.targetBand, normalizedAllowed)?.bssid
                    ?: bestTargetAp(aps, config.keepMinRssi, config.targetBand, normalizedAllowed)?.bssid
                    ?: anyTargetAp(aps, config.targetBand, normalizedAllowed)?.bssid
                    ?: normalizedAllowed.firstOrNull()
                    ?: pinned
                if (confirmed && cooldownElapsed) {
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
                        waitingCooldown = confirmed && !cooldownElapsed,
                        borderlineSignal = false,
                        stableOnPinSince = null
                    )
                )
            }

            // SAFE_FALLBACK mode: prefer fresh scan (<= 25s), avoid blackouts on borderline signal,
            // and never deadlock if Android throttles background scans.
            val freshEntryBest = bestTargetAp(freshAps, entryRssi, config.targetBand, normalizedAllowed)
            val cachedEntryBest = bestTargetAp(aps, entryRssi, config.targetBand, normalizedAllowed)

            val recoveryBssid: String? = when {
                freshEntryBest != null -> freshEntryBest.bssid
                freshAps.isEmpty() && confirmed -> cachedEntryBest?.bssid
                else -> null
            }

            if (recoveryBssid != null) {
                if (confirmed && cooldownElapsed) {
                    return LockDecision(
                        LockAction.ForceRepin(recoveryBssid, config.effectiveBlockSeconds()),
                        state.copy(
                            pinnedBssid = recoveryBssid,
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
                        needsFreshScan = freshAps.isEmpty(),
                        waitingCooldown = confirmed && !cooldownElapsed,
                        borderlineSignal = false,
                        stableOnPinSince = null
                    )
                )
            }

            // Before confirm delay expires and no fresh scan yet -> request ONE fresh scan while confirming.
            if (freshAps.isEmpty() && !confirmed) {
                return LockDecision(
                    LockAction.None,
                    state.copy(
                        wrongBandSince = since,
                        repinPendingSince = null,
                        troubleSince = null,
                        savedCopyBlocking = false,
                        needsFreshScan = true,
                        waitingCooldown = false,
                        borderlineSignal = false,
                        stableOnPinSince = null
                    )
                )
            }

            // Fresh scan (or expired confirm in SAFE_FALLBACK) shows target band below entry RSSI.
            val borderlineSource = if (freshAps.isNotEmpty()) freshAps else aps
            val borderlineAp = bestTargetAp(
                borderlineSource,
                config.keepMinRssi,
                config.targetBand,
                normalizedAllowed
            )
            if (borderlineAp != null) {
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

            // Target band is genuinely missing or < keepMinRssi -> release to fallback after grace.
            val trouble = state.troubleSince ?: now
            return if (now - trouble >= config.graceMs) {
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
                        troubleSince = trouble,
                        wrongBandSince = null,
                        repinPendingSince = null,
                        savedCopyBlocking = false,
                        needsFreshScan = false,
                        waitingCooldown = false,
                        borderlineSignal = true,
                        stableOnPinSince = null
                    )
                )
            }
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
    state.pinnedBssid != null && conn != null && conn.ssid == profile.ssid &&
        conn.bssid.equals(state.pinnedBssid, ignoreCase = true) ->
        "Terkunci · ${band(conn.frequency).label}"
    state.savedCopyBlocking -> "Tertahan profil Wi-Fi tersimpan Android"
    state.repinPendingSince != null && conn == null -> "Menyambung ulang ke ${profile.targetBand.shortLabel}…"
    state.waitingCooldown -> "Menarik kembali ke ${profile.targetBand.shortLabel}…"
    state.wrongBandSince != null -> "Terdeteksi di luar ${profile.targetBand.shortLabel} · menarik kembali…"
    state.borderlineSignal -> "Sinyal ${profile.targetBand.shortLabel} tipis · menunggu stabil"
    state.pinnedBssid != null -> "Menunggu ${profile.targetBand.shortLabel}"
    state.fallbackSince != null -> "Fallback · Wi-Fi normal (menunggu ${profile.targetBand.shortLabel})"
    else -> "Memulai kunci…"
}
