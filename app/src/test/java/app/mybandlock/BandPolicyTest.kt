package app.mybandlock

import org.junit.Assert.*
import org.junit.Test

class BandPolicyTest {
    private val transition = "[WPA2-PSK+SAE-CCMP][RSN-PSK+SAE-CCMP][ESS]"
    private fun ap(
        mhz: Int,
        id: String = "01",
        rssi: Int = -53,
        flags: String = transition,
        name: String = "TestNet",
        ageMs: Long = 1_000L
    ) = AccessPoint(name, "02:00:00:00:10:$id", mhz, rssi, securityModes(flags), ageMs = ageMs)

    @Test fun exactBandsAndGaps() {
        listOf(2400, 2500).forEach { assertEquals(Band.LOW, band(it)) }
        listOf(4900, 5900).forEach { assertEquals(Band.FIVE, band(it)) }
        listOf(5925, 7125).forEach { assertEquals(Band.SIX, band(it)) }
        listOf(0, 2399, 2501, 4899, 5901, 5924, 7126).forEach { assertEquals(Band.OTHER, band(it)) }
    }

    @Test fun onlyExplicitOpenOrPersonalModes() {
        assertEquals(setOf(Security.OPEN), securityModes("[ESS]"))
        assertEquals(setOf(Security.OPEN), securityModes("[WPS][ESS]"))
        assertEquals(setOf(Security.WPA2), securityModes("[WPA2-PSK-CCMP][ESS]"))
        assertEquals(setOf(Security.WPA3), securityModes("[RSN-SAE-CCMP][ESS]"))
        assertEquals(listOf(Security.WPA3, Security.WPA2), securityModes(transition).toList())
        listOf(
            "", "[WEP][ESS]", "[RSN-EAP-CCMP][ESS]", "[OWE_TRANSITION][ESS]",
            "[RSN-OWE-CCMP][ESS]", "[WAPI-PSK][ESS]", "[WPA-PSK-TKIP][ESS]", "[UNKNOWN][ESS]"
        ).forEach { assertTrue(securityModes(it).isEmpty()) }
    }

    @Test fun restrictSelectionEvenForSharedNames() {
        assertTrue(ap(2412).supported.isEmpty())
        assertEquals(setOf(Security.WPA3, Security.WPA2), ap(2412).supportedForBand)
        assertTrue(ap(5910).supported.isEmpty())
        assertTrue(ap(5180, name = "").supported.isEmpty())
        assertTrue(ap(5180, name = "界".repeat(11)).supported.isEmpty())
        assertTrue(ap(6105, flags = "[ESS]").supported.isEmpty())
        assertEquals(setOf(Security.WPA3), ap(6105).supported)
        assertEquals(setOf(Security.OPEN), ap(5180, flags = "[ESS]").supported)
    }

    @Test fun meshRequiresSameSsidAndCompatibleSecurity() {
        val first = ap(5180)
        assertEquals(setOf(Security.WPA3), commonModes(listOf(first, ap(6115, "02"))))
        assertEquals(setOf(Security.WPA2), commonModes(listOf(first, ap(5240, "02", flags = "[RSN-PSK-CCMP][ESS]"))))
        assertTrue(commonModes(listOf(first, ap(5240, "02", flags = "[ESS]"))).isEmpty())
        assertTrue(commonModes(listOf(first, ap(5240, "02", name = "test"))).isEmpty())
        assertTrue(commonModes(listOf(first, ap(2412, "02"))).isEmpty())
        assertEquals(setOf(Security.WPA3, Security.WPA2), commonModes(listOf(first, ap(2412, "02")), allowLowBand = true))
        assertTrue(commonModes(emptyList()).isEmpty())
    }

    @Test fun groupingRetainsAllDistinctRadiosAndPrefersStrongerDuplicate() {
        val first = ap(5180)
        val groups = grouped(
            listOf(
                first.copy(rssi = -88),
                ap(2412, "02"),
                first,
                ap(6105, "03", name = "Second")
            )
        )
        assertEquals(2, groups.size)
        assertEquals(2, groups.getValue("TestNet").size)
        assertTrue(first in groups.getValue("TestNet"))
    }

    @Test fun connectionMatchRespectsTargetBandAndOptionalBssidFilter() {
        val point = ap(5180)
        val strictBssid = NetworkProfile(
            point.ssid, setOf(point.bssid), TargetBand.FIVE_ONLY,
            FallbackMode.STRICT, Security.WPA3, 123L, true
        )
        val autoBand = strictBssid.copy(allowedBssids = emptySet())
        val current = Connection(point.ssid, point.bssid, 5180, -42)
        assertTrue(current.matches(strictBssid))
        assertFalse(current.copy(bssid = "02:00:00:00:10:99").matches(strictBssid))
        assertTrue(current.copy(bssid = "02:00:00:00:10:99").matches(autoBand))
        assertFalse(current.copy(frequency = 2412).matches(strictBssid))
        assertFalse(current.copy(ssid = null).matches(strictBssid))
        assertFalse(current.copy(ssid = "other").matches(strictBssid))
    }

    @Test fun ephemeralFlagParsingHandlesRealWifiInfoFormat() {
        val suggestionInfo = "SSID: \"Test\", Trusted: true, Ephemeral: true, OEM paid: false"
        val savedInfo = "SSID: \"Test\", Trusted: true, Ephemeral: false, OEM paid: false"
        assertEquals(true, parseEphemeralFlag(suggestionInfo))
        assertEquals(false, parseEphemeralFlag(savedInfo))
        assertNull(parseEphemeralFlag("SSID: \"Test\", Trusted: true"))
    }

    @Test fun lockPolicyPrefersSixOverFiveInFastFirstMode() {
        val ap5 = ap(5180, "05", rssi = -50)
        val ap6 = ap(6115, "06", rssi = -68)
        val ap2 = ap(2437, "02", rssi = -40)
        val bestFast = LockPolicy.bestTargetAp(listOf(ap2, ap5, ap6), -82, TargetBand.FAST_FIRST)
        assertEquals(ap6, bestFast)
        val bestFiveOnly = LockPolicy.bestTargetAp(listOf(ap2, ap5, ap6), -82, TargetBand.FIVE_ONLY)
        assertEquals(ap5, bestFiveOnly)
        val bestLowOnly = LockPolicy.bestTargetAp(listOf(ap2, ap5, ap6), -82, TargetBand.TWO_FOUR_ONLY)
        assertEquals(ap2, bestLowOnly)
    }

    @Test fun lockPolicySmartRoamsOnlyFromFreshScanAboveHysteresis() {
        val ap5a = ap(5180, "01", rssi = -65)
        val ap5bWeak = ap(5240, "02", rssi = -60) // only +5 dB -> stay
        val ap5bStale = ap(5240, "02", rssi = -50, ageMs = 90_000L) // stale scan -> ignore
        val ap5bStrong = ap(5240, "02", rssi = -55, ageMs = 5_000L) // fresh +10 dB -> roam
        val state = NetworkLockState(pinnedBssid = ap5a.bssid)
        val conn = Connection("TestNet", ap5a.bssid, 5180, -65, validated = true, viaSuggestion = true)

        assertEquals(LockAction.None, LockPolicy.decide("TestNet", state, listOf(ap5a, ap5bWeak), conn, 10_000L).action)
        assertEquals(LockAction.None, LockPolicy.decide("TestNet", state, listOf(ap5a, ap5bStale), conn, 15_000L).action)

        val roam = LockPolicy.decide("TestNet", state, listOf(ap5a, ap5bStrong), conn, 20_000L)
        assertEquals(LockAction.Pin(ap5bStrong.bssid), roam.action)
        assertEquals(ap5bStrong.bssid, roam.state.pinnedBssid)
    }

    @Test fun lockPolicyStrictModeRecoversWithZeroDelayEvenOnStaleOrBorderlineSignal() {
        val ap5Stale = ap(5765, "05", rssi = -66, ageMs = 35_000L)
        val ap5Borderline = ap(5765, "05", rssi = -80, ageMs = 2_000L)
        val ap2 = ap(2457, "02", rssi = -62, ageMs = 2_000L)
        val strictCfg = PolicyConfig(targetBand = TargetBand.FIVE_ONLY, fallbackMode = FallbackMode.STRICT)
        val initial = NetworkLockState(pinnedBssid = ap5Stale.bssid)
        val roamedConn = Connection("TestNet", ap2.bssid, 2457, -62, validated = true, viaSuggestion = true)

        // STRICT mode: 0 ms delay! Recovers on the very first observation even if scan cache is stale.
        val dInstant = LockPolicy.decide("TestNet", initial, listOf(ap5Stale, ap2.copy(ageMs = 35_000L)), roamedConn, 10_000L, strictCfg)
        assertEquals(LockAction.ForceRepin(ap5Stale.bssid, 1_800), dInstant.action)
        assertFalse(dInstant.state.needsFreshScan)
        assertFalse(dInstant.state.borderlineSignal)

        // Even if a fresh scan reports -80 dBm (borderline), STRICT mode NEVER parks on 2.4 GHz.
        val dBorder = LockPolicy.decide("TestNet", initial, listOf(ap5Borderline, ap2), roamedConn, 10_000L, strictCfg)
        assertEquals(LockAction.ForceRepin(ap5Borderline.bssid, 1_800), dBorder.action)
        assertFalse(dBorder.state.borderlineSignal)

        // Even if 5 GHz temporarily vanished from scan results, STRICT mode still forces back to pinned BSSID.
        val dMissing = LockPolicy.decide("TestNet", initial, listOf(ap2), roamedConn, 10_000L, strictCfg)
        assertEquals(LockAction.ForceRepin(ap5Stale.bssid, 1_800), dMissing.action)
    }

    @Test fun lockPolicySafeFallbackHandlesThrottledScansAndBorderlineSignalWithoutDeadlock() {
        val ap5Stale = ap(5765, "05", rssi = -66, ageMs = 35_000L)
        val ap5Borderline = ap(5765, "05", rssi = -78, ageMs = 2_000L)
        val ap2 = ap(2457, "02", rssi = -62, ageMs = 2_000L)
        val config = PolicyConfig(targetBand = TargetBand.FIVE_ONLY, fallbackMode = FallbackMode.SAFE_FALLBACK)
        val initial = NetworkLockState(pinnedBssid = ap5Stale.bssid)
        val roamedConn = Connection("TestNet", ap2.bssid, 2457, -62, validated = true, viaSuggestion = true)

        // SAFE_FALLBACK requests a fresh scan first during its 3s confirm window.
        val dSafeStart = LockPolicy.decide("TestNet", initial, listOf(ap5Stale, ap2.copy(ageMs = 35_000L)), roamedConn, 10_000L, config)
        assertEquals(LockAction.None, dSafeStart.action)
        assertTrue(dSafeStart.state.needsFreshScan)

        // If Android throttles startScan() and no fresh scan arrives after 3s confirm, recover via cached strong AP.
        val dThrottledSafe = LockPolicy.decide("TestNet", dSafeStart.state, listOf(ap5Stale, ap2.copy(ageMs = 38_500L)), roamedConn, 13_500L, config)
        assertEquals(LockAction.ForceRepin(ap5Stale.bssid, 180), dThrottledSafe.action)

        // When a FRESH scan proves borderline -78 dBm in SAFE_FALLBACK, keep link alive and mark borderline.
        val dBorder = LockPolicy.decide("TestNet", dSafeStart.state, listOf(ap5Borderline, ap2), roamedConn, 16_000L, config)
        assertEquals(LockAction.None, dBorder.action)
        assertTrue(dBorder.state.borderlineSignal)
        assertNull(dBorder.state.repinPendingSince)
    }

    @Test fun lockPolicyRecoversCleanlyOnFreshEntryGrade5GhzWithBackoffAndReset() {
        val ap5 = ap(5765, "05", rssi = -73, ageMs = 2_000L)
        val ap2 = ap(2457, "02", rssi = -59, ageMs = 2_000L)
        val config = PolicyConfig(targetBand = TargetBand.FIVE_ONLY, fallbackMode = FallbackMode.SAFE_FALLBACK)
        val initial = NetworkLockState(pinnedBssid = ap5.bssid)
        val roamedConn = Connection("TestNet", ap2.bssid, 2457, -59, validated = true, viaSuggestion = true)

        // First observation starts 3s confirm window in SAFE_FALLBACK.
        val d1 = LockPolicy.decide("TestNet", initial, listOf(ap5, ap2), roamedConn, 10_000L, config)
        assertEquals(LockAction.None, d1.action)
        assertEquals(10_000L, d1.state.wrongBandSince)

        // Still < 3s -> wait.
        val d1b = LockPolicy.decide("TestNet", d1.state, listOf(ap5, ap2), roamedConn, 12_500L, config)
        assertEquals(LockAction.None, d1b.action)

        // After 3s confirm with fresh -73 dBm (>= -75 dBm), ForceRepin fires!
        val d2 = LockPolicy.decide("TestNet", d1b.state, listOf(ap5, ap2), roamedConn, 13_500L, config)
        assertEquals(LockAction.ForceRepin(ap5.bssid, 180), d2.action)
        assertEquals(1, d2.state.repinCount)
        assertEquals(1, d2.state.totalRepins)
        assertEquals(13_500L, d2.state.repinPendingSince)

        // Rapid second roam 10s later -> suppressed by 20s SAFE_FALLBACK cooldown (marks waitingCooldown).
        val d3 = LockPolicy.decide("TestNet", d2.state, listOf(ap5, ap2), roamedConn, 23_500L, config)
        assertEquals(LockAction.None, d3.action)
        val d4 = LockPolicy.decide("TestNet", d3.state, listOf(ap5, ap2), roamedConn, 27_000L, config)
        assertEquals(LockAction.None, d4.action)
        assertTrue(d4.state.waitingCooldown)

        // After 20s cooldown elapsed, second ForceRepin triggers.
        val d5 = LockPolicy.decide("TestNet", d4.state, listOf(ap5, ap2), roamedConn, 34_000L, config)
        assertEquals(LockAction.ForceRepin(ap5.bssid, 180), d5.action)
        assertEquals(2, d5.state.repinCount)

        // Staying stably connected on 5 GHz for 180s resets repinCount to 0.
        val onFive = Connection("TestNet", ap5.bssid, 5765, -69, validated = true, viaSuggestion = true)
        val s1 = LockPolicy.decide("TestNet", d5.state, listOf(ap5, ap2), onFive, 40_000L, config)
        assertNull(s1.state.repinPendingSince)
        val sMid = LockPolicy.decide("TestNet", s1.state, listOf(ap5, ap2), onFive, 140_000L, config)
        assertEquals(2, sMid.state.repinCount)
        val sReset = LockPolicy.decide("TestNet", sMid.state, listOf(ap5, ap2), onFive, 221_000L, config)
        assertEquals(0, sReset.state.repinCount)
    }

    @Test fun lockPolicyStrictModeUsesZeroConfirmTinySafetyCooldownAnd45sReset() {
        val ap5 = ap(5765, "05", rssi = -72, ageMs = 2_000L)
        val ap2 = ap(2457, "02", rssi = -60, ageMs = 2_000L)
        val strictCfg = PolicyConfig(targetBand = TargetBand.FIVE_ONLY, fallbackMode = FallbackMode.STRICT)
        val initial = NetworkLockState(pinnedBssid = ap5.bssid)
        val roamedConn = Connection("TestNet", ap2.bssid, 2457, -60, validated = true, viaSuggestion = true)

        // First jump: 0 ms confirm delay -> fires IMMEDIATELY on first tick!
        val d1 = LockPolicy.decide("TestNet", initial, listOf(ap5, ap2), roamedConn, 10_000L, strictCfg)
        assertEquals(LockAction.ForceRepin(ap5.bssid, 1_800), d1.action)

        // Immediate retry 1s later hits only the 2.5s anti-HAL-thrash safety floor.
        val d2 = LockPolicy.decide("TestNet", d1.state, listOf(ap5, ap2), roamedConn, 11_000L, strictCfg)
        assertEquals(LockAction.None, d2.action)
        assertTrue(d2.state.waitingCooldown)

        // At +2.6s, fires again immediately!
        val d3 = LockPolicy.decide("TestNet", d2.state, listOf(ap5, ap2), roamedConn, 12_600L, strictCfg)
        assertEquals(LockAction.ForceRepin(ap5.bssid, 1_800), d3.action)
        assertEquals(2, d3.state.repinCount)

        // Stable on 5 GHz for 45s resets repinCount back to 0 so the next jump is 0 ms again.
        val onFive = Connection("TestNet", ap5.bssid, 5765, -70, validated = true, viaSuggestion = true)
        val s1 = LockPolicy.decide("TestNet", d3.state, listOf(ap5, ap2), onFive, 15_000L, strictCfg)
        val s2 = LockPolicy.decide("TestNet", s1.state, listOf(ap5, ap2), onFive, 61_000L, strictCfg)
        assertEquals(0, s2.state.repinCount)
        assertTrue(s2.state.hasConnectedOnce)
    }

    @Test fun lockPolicyAutoClearsTransientAuthFailureWhenConnectionSucceeds() {
        val ap5 = ap(5765, "05", rssi = -68, ageMs = 1_000L)
        val ap2 = ap(2457, "02", rssi = -58, ageMs = 1_000L)
        val strictCfg = PolicyConfig(targetBand = TargetBand.FIVE_ONLY, fallbackMode = FallbackMode.STRICT)
        val transientAuthFailed = NetworkLockState(
            pinnedBssid = ap5.bssid,
            hasConnectedOnce = true,
            authFailureCount = 1,
            authFailed = true
        )

        // While disconnected, authFailed pauses actions.
        val dPaused = LockPolicy.decide("TestNet", transientAuthFailed, listOf(ap5, ap2), null, 10_000L, strictCfg)
        assertEquals(LockAction.None, dPaused.action)
        assertTrue(dPaused.state.authFailed)

        // Once Android reconnects to the same SSID (even on 2.4 GHz), authFailed auto-clears and recovery resumes!
        val roamed = Connection("TestNet", ap2.bssid, 2457, -58, validated = true, viaSuggestion = true)
        val dRecovered = LockPolicy.decide("TestNet", dPaused.state, listOf(ap5, ap2), roamed, 12_000L, strictCfg)
        assertFalse(dRecovered.state.authFailed)
        assertEquals(0, dRecovered.state.authFailureCount)
        assertTrue(dRecovered.state.hasConnectedOnce)
        assertEquals(LockAction.ForceRepin(ap5.bssid, 1_800), dRecovered.action)
    }

    @Test fun lockPolicyFastFallbackIfForceRepinStaysDisconnected() {
        val ap5 = ap(5765, "05", rssi = -73, ageMs = 2_000L)
        val ap2 = ap(2457, "02", rssi = -60, ageMs = 2_000L)
        val safeCfg = PolicyConfig(targetBand = TargetBand.FIVE_ONLY, fallbackMode = FallbackMode.SAFE_FALLBACK)
        val afterRepin = NetworkLockState(
            pinnedBssid = ap5.bssid,
            repinPendingSince = 10_000L,
            lastRepinAt = 10_000L,
            repinCount = 1,
            totalRepins = 1
        )

        // At 6s disconnected, still waiting for reconnect / rescue scan.
        val d6 = LockPolicy.decide("TestNet", afterRepin, listOf(ap2), null, 16_000L, safeCfg)
        assertEquals(LockAction.None, d6.action)

        // At 14s still disconnected in SAFE_FALLBACK -> fast fallback prevents 30s+ blackout!
        val d14 = LockPolicy.decide("TestNet", d6.state, listOf(ap2), null, 24_500L, safeCfg)
        assertEquals(LockAction.ReleaseFallback, d14.action)
        assertNull(d14.state.pinnedBssid)

        // In STRICT mode, never falls back even after 20s disconnected.
        val strictCfg = safeCfg.copy(fallbackMode = FallbackMode.STRICT)
        val dStrict = LockPolicy.decide("TestNet", afterRepin, listOf(ap2), null, 35_000L, strictCfg)
        assertEquals(LockAction.None, dStrict.action)
        assertEquals(ap5.bssid, dStrict.state.pinnedBssid)
    }

    @Test fun lockPolicySelfRecoveryDuringConfirmWindowCausesZeroDisconnects() {
        val ap5 = ap(5765, "05", rssi = -72, ageMs = 1_000L)
        val ap2 = ap(2457, "02", rssi = -60, ageMs = 1_000L)
        val initial = NetworkLockState(pinnedBssid = ap5.bssid)
        val roamed = Connection("TestNet", ap2.bssid, 2457, -60, validated = true, viaSuggestion = true)
        val backOnFive = Connection("TestNet", ap5.bssid, 5765, -72, validated = true, viaSuggestion = true)

        val d1 = LockPolicy.decide("TestNet", initial, listOf(ap5, ap2), roamed, 10_000L)
        assertEquals(LockAction.None, d1.action)
        // Firmware bounced back to 5 GHz within 3 seconds -> zero disconnect!
        val d2 = LockPolicy.decide("TestNet", d1.state, listOf(ap5, ap2), backOnFive, 13_000L)
        assertEquals(LockAction.None, d2.action)
        assertEquals(0, d2.state.totalRepins)
        assertNull(d2.state.wrongBandSince)
    }

    @Test fun lockPolicyFlagsSavedCopyInsteadOfBouncingSuggestion() {
        val ap5 = ap(5765, "05", rssi = -68)
        val ap2 = ap(2457, "02", rssi = -55)
        val initial = NetworkLockState(pinnedBssid = ap5.bssid)
        val savedConn = Connection("TestNet", ap2.bssid, 2457, -55, validated = true, viaSuggestion = false)

        val decision = LockPolicy.decide("TestNet", initial, listOf(ap5, ap2), savedConn, 10_000L)
        assertEquals(LockAction.None, decision.action)
        assertTrue(decision.state.savedCopyBlocking)
    }

    @Test fun lockPolicySafeFallbackAndAutoRelockVsStrictMode() {
        val ap5Weak = ap(5765, "05", rssi = -88, ageMs = 2_000L)
        val ap5Back = ap(5765, "05", rssi = -74, ageMs = 2_000L)
        val ap2 = ap(2457, "02", rssi = -60, ageMs = 2_000L)
        val connWeak = Connection("TestNet", ap5Weak.bssid, 5765, -88, validated = true, viaSuggestion = true)

        // SAFE_FALLBACK releases after 30s grace.
        val safeCfg = PolicyConfig(targetBand = TargetBand.FIVE_ONLY, fallbackMode = FallbackMode.SAFE_FALLBACK)
        val initial = NetworkLockState(pinnedBssid = ap5Weak.bssid)
        val d1 = LockPolicy.decide("TestNet", initial, listOf(ap5Weak, ap2), connWeak, 10_000L, safeCfg)
        assertEquals(LockAction.None, d1.action)
        val d2 = LockPolicy.decide("TestNet", d1.state, listOf(ap5Weak, ap2), connWeak, 41_000L, safeCfg)
        assertEquals(LockAction.ReleaseFallback, d2.action)
        assertNull(d2.state.pinnedBssid)

        // During 60s relock cooldown, stays in fallback even if 5 GHz returns.
        val d3 = LockPolicy.decide("TestNet", d2.state, listOf(ap5Back, ap2), null, 70_000L, safeCfg)
        assertEquals(LockAction.None, d3.action)

        // After 60s cooldown and fresh RSSI >= -75 dBm, automatically re-locks!
        val d4 = LockPolicy.decide("TestNet", d3.state, listOf(ap5Back, ap2), null, 102_000L, safeCfg)
        assertEquals(LockAction.Pin(ap5Back.bssid), d4.action)

        // STRICT mode never releases to fallback even when weak for >30s.
        val strictCfg = PolicyConfig(targetBand = TargetBand.FIVE_ONLY, fallbackMode = FallbackMode.STRICT)
        val st1 = LockPolicy.decide("TestNet", initial, listOf(ap5Weak, ap2), connWeak, 10_000L, strictCfg)
        val st2 = LockPolicy.decide("TestNet", st1.state, listOf(ap5Weak, ap2), connWeak, 90_000L, strictCfg)
        assertEquals(LockAction.None, st2.action)
        assertEquals(ap5Weak.bssid, st2.state.pinnedBssid)
    }

    @Test fun lockPolicySupportsTwoFourGhzTargetMode() {
        val ap5 = ap(5180, "05", rssi = -60, ageMs = 2_000L)
        val ap2 = ap(2437, "02", rssi = -77, ageMs = 2_000L) // valid 2.4 GHz entry (>= -78 dBm)
        val cfg = PolicyConfig(targetBand = TargetBand.TWO_FOUR_ONLY, fallbackMode = FallbackMode.SAFE_FALLBACK)
        val dStart = LockPolicy.decide("TestNet", NetworkLockState(), listOf(ap5, ap2), null, 1_000L, cfg)
        assertEquals(LockAction.Pin(ap2.bssid), dStart.action)

        // If firmware roams to 5 GHz, recovers back to 2.4 GHz after 3s confirm.
        val onFive = Connection("TestNet", ap5.bssid, 5180, -60, validated = true, viaSuggestion = true)
        val d1 = LockPolicy.decide("TestNet", dStart.state, listOf(ap5, ap2), onFive, 10_000L, cfg)
        val d2 = LockPolicy.decide("TestNet", d1.state, listOf(ap5, ap2), onFive, 13_500L, cfg)
        assertEquals(LockAction.ForceRepin(ap2.bssid, 180), d2.action)
    }

    @Test fun lockPolicyIgnoresDifferentNetworkAndAuthFailures() {
        val ap5 = ap(5180, "05", rssi = -60)
        val otherConn = Connection("CoffeeShop", "02:00:00:00:99:99", 2412, -55, validated = true, viaSuggestion = false)
        val initial = NetworkLockState(pinnedBssid = ap5.bssid)
        val dOther = LockPolicy.decide("TestNet", initial, listOf(ap5), otherConn, 10_000L)
        assertEquals(LockAction.None, dOther.action)
        assertFalse(dOther.state.savedCopyBlocking)

        val authFailed = initial.copy(authFailed = true)
        val dAuth = LockPolicy.decide("TestNet", authFailed, listOf(ap5), null, 10_000L)
        assertEquals(LockAction.None, dAuth.action)
    }

    @Test fun mergeScanCacheRetainsBothBandsAcrossPartialScansAndPreservesSsid() {
        val ap5 = ap(5765, "05", rssi = -72)
        val ap2 = ap(2457, "02", rssi = -63)
        // Scan 1 sees both 2.4 GHz and 5 GHz.
        val s1 = mergeScanCache(emptyMap(), listOf(ap5, ap2), nowMs = 10_000L)
        assertEquals(2, s1.size)
        // Scan 2 misses 2.4 GHz (e.g. router band-steering) and gets a blank-SSID beacon for 5 GHz.
        val s2 = mergeScanCache(s1, listOf(ap5.copy(ssid = "", rssi = -70)), nowMs = 30_000L)
        assertEquals(2, s2.size)
        assertEquals("TestNet", s2.getValue(ap5.bssid).first.ssid)
        assertEquals(-70, s2.getValue(ap5.bssid).first.rssi)
        assertEquals(ap2, s2.getValue(ap2.bssid).first)
        // After TTL (> 120s), unseen BSSID expires cleanly.
        val s3 = mergeScanCache(s2, listOf(ap5), nowMs = 160_000L)
        assertEquals(1, s3.size)
        assertTrue(ap5.bssid in s3)
    }

    @Test fun passphraseInputLimits() {
        for (mode in listOf(Security.WPA2, Security.WPA3)) {
            assertFalse(validPassword(mode, "a".repeat(7)))
            assertTrue(validPassword(mode, "a".repeat(8)))
            assertTrue(validPassword(mode, "a".repeat(63)))
            assertFalse(validPassword(mode, "a".repeat(64)))
            assertFalse(validPassword(mode, "nonasciié"))
            assertFalse(validPassword(mode, "linebreak\n"))
        }
        assertTrue(validPassword(Security.OPEN, ""))
        assertFalse(validPassword(Security.OPEN, "unexpected"))
    }

    @Test fun suggestionStatusesIncludeEverySdkErrorAndFallback() {
        assertNull(statusMessage(0))
        val errors = (1..8).map { statusMessage(it) }
        assertTrue(errors.all { !it.isNullOrBlank() })
        assertEquals(8, errors.toSet().size)
        assertTrue(statusMessage(-1)!!.contains("-1"))
    }
}
