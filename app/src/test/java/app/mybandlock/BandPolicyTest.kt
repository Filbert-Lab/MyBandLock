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

    @Test fun lockPolicySafeFallbackNeverForceDisconnectsOnAndroid11To15() {
        val ap5Strong = ap(5765, "05", rssi = -60, ageMs = 1_000L)
        val ap2 = ap(2457, "02", rssi = -55, ageMs = 1_000L)
        val safeLegacyCfg = PolicyConfig(
            targetBand = TargetBand.FIVE_ONLY,
            fallbackMode = FallbackMode.SAFE_FALLBACK,
            supportsFirmwareBssidBlock = false
        )
        val initial = NetworkLockState(pinnedBssid = ap5Strong.bssid)
        val roamedConn = Connection("TestNet", ap2.bssid, 2457, -55, validated = true, viaSuggestion = true)

        // Android 11–15 Stabil mode NEVER tears down a working Wi-Fi connection mid-game/mid-call.
        val d1 = LockPolicy.decide("TestNet", initial, listOf(ap5Strong, ap2), roamedConn, 10_000L, safeLegacyCfg)
        val d2 = LockPolicy.decide("TestNet", d1.state, listOf(ap5Strong, ap2), roamedConn, 45_000L, safeLegacyCfg)
        assertEquals(LockAction.None, d1.action)
        assertEquals(LockAction.None, d2.action)
        assertTrue(d2.state.borderlineSignal)

    }

    @Test fun stableFiveNeverCyclesOnWeakStaleMissingOrStrongSignal() {
        val five = ap(5180, "05")
        val low = ap(2437, "02")
        val live = Connection("TestNet", low.bssid, 2437, -45, viaSuggestion = true)
        for (block in listOf(true, false)) {
            val cfg = PolicyConfig(TargetBand.FIVE_ONLY, FallbackMode.SAFE_FALLBACK, supportsFirmwareBssidBlock = block)
            var state = NetworkLockState(pinnedBssid = five.bssid)
            repeat(120) { n ->
                val scan = when (n % 4) {
                    0 -> listOf(low, five.copy(ageMs = 90_000L))
                    1 -> listOf(low, five.copy(rssi = -88))
                    2 -> listOf(low)
                    else -> listOf(low, five)
                }
                val step = LockPolicy.decide("TestNet", state, scan, live, n * 5_000L, cfg)
                assertEquals(LockAction.None, step.action)
                assertEquals(five.bssid, step.state.pinnedBssid)
                assertEquals(0, step.state.totalRepins)
                state = step.state
            }
        }
    }

    @Test fun strictFiveForcesWeakTargetWithBackoffAcrossDisconnects() {
        val weak = ap(5180, "05", rssi = -94, ageMs = 15_000L)
        val low = ap(2412, "02")
        val live = Connection("TestNet", low.bssid, 2412, -45, viaSuggestion = true)
        val cfg = PolicyConfig(TargetBand.FIVE_ONLY, FallbackMode.STRICT, setOf(weak.bssid))
        var state = NetworkLockState()
        fun tick(time: Long, connection: Connection?) = LockPolicy.decide("TestNet", state,
            listOf(low, weak, ap(5240, "06")), connection, time, cfg).also { state = it.state }.action
        assertEquals(LockAction.Pin(weak.bssid), tick(0, null))
        for (time in listOf(1L, 60_001L, 240_001L, 840_001L)) {
            if (time > 1) assertEquals(LockAction.None, tick(time - 1, live))
            assertEquals(LockAction.ForceRepin(weak.bssid, 60), tick(time, live))
            assertEquals(LockAction.None, tick(time + 1, null))
        }
        val connected = live.copy(bssid = weak.bssid, frequency = 5180, rssi = -96)
        assertEquals(LockAction.None, tick(841_000, connected))
        assertEquals(LockAction.None, tick(871_000, connected))
        assertEquals(LockAction.ForceRepin(weak.bssid, 60), tick(872_000, live))
    }

    @Test fun strictFiveRequiresFreshTargetAndKnownWrongBand() {
        val five = ap(5180, "05", rssi = -92)
        val live = Connection("TestNet", ap(2412, "02").bssid, 2412, -42, viaSuggestion = true)
        val cfg = PolicyConfig(TargetBand.FIVE_ONLY, FallbackMode.STRICT)
        val state = NetworkLockState(pinnedBssid = five.bssid)
        for (scan in listOf(emptyList(), listOf(five.copy(ageMs = 15_001L)))) {
            val result = LockPolicy.decide("TestNet", state, scan, live, 1L, cfg)
            assertTrue(result.state.needsFreshScan)
            assertEquals(LockAction.None, result.action)
        }
        for (other in listOf(live.copy(ssid = "Other"), live.copy(frequency = 0),
            live.copy(viaSuggestion = false), live.copy(bssid = null))) {
            assertEquals(LockAction.None, LockPolicy.decide("TestNet", state, listOf(five), other, 1L, cfg).action)
        }
    }

    @Test fun strictFiveWaitsForFreshRadioWithoutBroadFallback() {
        val five = ap(5180, "05")
        val low = ap(2437, "02")
        val cfg = PolicyConfig(TargetBand.FIVE_ONLY, FallbackMode.STRICT, setOf(low.bssid, five.bssid))
        val waiting = LockPolicy.decide("TestNet", NetworkLockState(),
            listOf(low, five.copy(ageMs = 61_000L)), null, 0, cfg)
        assertNull(waiting.state.pinnedBssid)
        assertTrue(waiting.state.needsFreshScan)
        assertEquals(LockAction.None, waiting.action)
        val found = LockPolicy.decide("TestNet", waiting.state, listOf(low, five), null, 20_000L, cfg)
        assertEquals(LockAction.Pin(five.bssid), found.action)
    }

    @Test fun fiveOnlyKeepsLiveMeshNodeDespiteStrongerAlternativeAndNoValidation() {
        val first = ap(5180, "05")
        val other = ap(5240, "06")
        val live = Connection("TestNet", first.bssid, 5180, -85, validated = false)
        for (mode in FallbackMode.entries) {
            val cfg = PolicyConfig(TargetBand.FIVE_ONLY, mode)
            val decision = LockPolicy.decide("TestNet", NetworkLockState(pinnedBssid = first.bssid),
                listOf(other), live, 100_000L, cfg)
            assertEquals(LockAction.None, decision.action)
            assertEquals(first.bssid, decision.state.pinnedBssid)
        }
    }

    @Test fun lockPolicySafeFallbackApi36GuardsWeakOrStaleScansAndBlackouts() {
        val ap5Weak = ap(5765, "05", rssi = -74, ageMs = 2_000L)
        val ap5Stale = ap(5765, "05", rssi = -62, ageMs = 25_000L)
        val ap5Strong = ap(5765, "05", rssi = -66, ageMs = 2_000L)
        val ap2 = ap(2457, "02", rssi = -60, ageMs = 2_000L)
        val api36SafeCfg = PolicyConfig(
            targetBand = TargetBand.FAST_FIRST,
            fallbackMode = FallbackMode.SAFE_FALLBACK,
            supportsFirmwareBssidBlock = true
        )
        val initial = NetworkLockState(pinnedBssid = ap5Strong.bssid)
        val roamedConn = Connection("TestNet", ap2.bssid, 2457, -60, validated = true, viaSuggestion = true)

        // Marginal -74 dBm fresh scan -> does not bounce in Stabil mode.
        val dWeak1 = LockPolicy.decide("TestNet", initial, listOf(ap5Weak, ap2), roamedConn, 10_000L, api36SafeCfg)
        val dWeak2 = LockPolicy.decide("TestNet", dWeak1.state, listOf(ap5Weak, ap2), roamedConn, 35_000L, api36SafeCfg)
        assertEquals(LockAction.None, dWeak2.action)
        assertTrue(dWeak2.state.borderlineSignal)

        // Stale scan after 20 s -> requests fresh scan first.
        val dStale1 = LockPolicy.decide("TestNet", initial, listOf(ap5Stale, ap2.copy(ageMs = 25_000L)), roamedConn, 10_000L, api36SafeCfg)
        val dStale2 = LockPolicy.decide("TestNet", dStale1.state, listOf(ap5Stale, ap2.copy(ageMs = 45_000L)), roamedConn, 35_000L, api36SafeCfg)
        assertEquals(LockAction.None, dStale2.action)
        assertTrue(dStale2.state.needsFreshScan)

        // Long reconnect blackout (>= 8 s) in Stabil mode escalates repinCount to >= 2.
        val afterRepin = NetworkLockState(
            pinnedBssid = ap5Strong.bssid,
            repinPendingSince = 10_000L,
            lastRepinAt = 10_000L,
            repinCount = 1,
            totalRepins = 1
        )
        val onFive = Connection("TestNet", ap5Strong.bssid, 5765, -66, validated = true, viaSuggestion = true)
        val reconnected = LockPolicy.decide("TestNet", afterRepin, listOf(ap5Strong, ap2), onFive, 26_000L, api36SafeCfg)
        assertEquals(2, reconnected.state.repinCount)
        assertNull(reconnected.state.repinPendingSince)
    }

    @Test fun lockPolicyAutoClearsTransientAuthFailureWhenConnectionSucceeds() {
        val ap5 = ap(5765, "05", rssi = -66, ageMs = 1_000L)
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

        // Once Android reconnects to the same SSID, authFailed auto-clears and strict recovery resumes.
        val roamed = Connection("TestNet", ap2.bssid, 2457, -58, validated = true, viaSuggestion = true)
        val dRecovered = LockPolicy.decide("TestNet", dPaused.state, listOf(ap5, ap2), roamed, 12_000L, strictCfg)
        assertFalse(dRecovered.state.authFailed)
        assertEquals(0, dRecovered.state.authFailureCount)
        assertTrue(dRecovered.state.hasConnectedOnce)
        assertEquals(LockAction.ForceRepin(ap5.bssid, 60), dRecovered.action)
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

        // SAFE_FALLBACK releases only after a sustained disconnection.
        val safeCfg = PolicyConfig(targetBand = TargetBand.FIVE_ONLY, fallbackMode = FallbackMode.SAFE_FALLBACK)
        val initial = NetworkLockState(pinnedBssid = ap5Weak.bssid)
        val d1 = LockPolicy.decide("TestNet", initial, listOf(ap5Weak, ap2), null, 10_000L, safeCfg)
        assertEquals(LockAction.None, d1.action)
        val d2 = LockPolicy.decide("TestNet", d1.state, listOf(ap5Weak, ap2), null, 41_000L, safeCfg)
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
        val ap2 = ap(2437, "02", rssi = -70, ageMs = 2_000L) // strong 2.4 GHz entry
        val cfg = PolicyConfig(targetBand = TargetBand.TWO_FOUR_ONLY, fallbackMode = FallbackMode.STRICT)
        val dStart = LockPolicy.decide("TestNet", NetworkLockState(), listOf(ap5, ap2), null, 1_000L, cfg)
        assertEquals(LockAction.Pin(ap2.bssid), dStart.action)

        // If firmware roams to 5 GHz in Paksa ketat mode, forces back to 2.4 GHz immediately.
        val onFive = Connection("TestNet", ap5.bssid, 5180, -60, validated = true, viaSuggestion = true)
        val d1 = LockPolicy.decide("TestNet", dStart.state, listOf(ap5, ap2), onFive, 10_000L, cfg)
        assertEquals(LockAction.ForceRepin(ap2.bssid, 1_800), d1.action)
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
