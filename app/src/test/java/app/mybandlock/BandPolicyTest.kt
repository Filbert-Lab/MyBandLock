package app.mybandlock

import org.junit.Assert.*
import org.junit.Test

class BandPolicyTest {
    private val transition = "[WPA2-PSK+SAE-CCMP][RSN-PSK+SAE-CCMP][ESS]"
    private fun ap(mhz: Int, id: String = "01", flags: String = transition, name: String = "Test") =
        AccessPoint(name, "02:00:00:00:10:$id", mhz, -53, securityModes(flags))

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
        listOf("", "[WEP][ESS]", "[RSN-EAP-CCMP][ESS]", "[OWE_TRANSITION][ESS]",
            "[RSN-OWE-CCMP][ESS]", "[WAPI-PSK][ESS]", "[WPA-PSK-TKIP][ESS]", "[UNKNOWN][ESS]")
            .forEach { assertTrue(securityModes(it).isEmpty()) }
    }

    @Test fun restrictSelectionEvenForSharedNames() {
        assertTrue(ap(2412).supported.isEmpty())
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
        assertEquals(setOf(Security.WPA2), commonModes(listOf(first, ap(5240, "02", "[RSN-PSK-CCMP][ESS]"))))
        assertTrue(commonModes(listOf(first, ap(5240, "02", "[ESS]"))).isEmpty())
        assertTrue(commonModes(listOf(first, ap(5240, "02", name = "test"))).isEmpty())
        assertTrue(commonModes(listOf(first, ap(2412, "02"))).isEmpty())
        assertTrue(commonModes(emptyList()).isEmpty())
    }

    @Test fun groupingRetainsAllDistinctRadiosAndPrefersStrongerDuplicate() {
        val first = ap(5180)
        val groups = grouped(listOf(first.copy(rssi = -88), ap(2412, "02"),
            first, ap(6105, "03", name = "Second")))
        assertEquals(2, groups.size)
        assertEquals(2, groups.getValue("Test").size)
        assertTrue(first in groups.getValue("Test"))
    }

    @Test fun connectionMatchRequiresBandAndIdentifiers() {
        val point = ap(5180)
        val profile = Profile(point.ssid, setOf(point.bssid), Security.WPA3, 123L, false)
        val current = Connection(point.ssid, point.bssid, 5180, -42)
        assertTrue(current.matches(profile))
        assertFalse(current.copy(frequency = 2412).matches(profile))
        assertFalse(current.copy(ssid = null).matches(profile))
        assertFalse(current.copy(bssid = null).matches(profile))
        assertFalse(current.copy(ssid = "test").matches(profile))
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
