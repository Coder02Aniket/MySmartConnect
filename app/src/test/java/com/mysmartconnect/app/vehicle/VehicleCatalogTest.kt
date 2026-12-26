package com.mysmartconnect.app.vehicle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VehicleCatalogTest {

    @Test
    fun matchesTvsModelKeywords() {
        assertEquals(VehicleCatalog.KEY_TVS_RONIN, VehicleCatalog.fromDeviceName("TVS Ronin")?.key)
        assertEquals(VehicleCatalog.KEY_TVS_RONIN, VehicleCatalog.fromDeviceName("My-RONIN-2026")?.key)
        assertEquals(VehicleCatalog.KEY_TVS_APACHE, VehicleCatalog.fromDeviceName("TVS Apache RTR 200")?.key)
        assertEquals(VehicleCatalog.KEY_TVS_APACHE, VehicleCatalog.fromDeviceName("RTR 160 4V")?.key)
        assertEquals(VehicleCatalog.KEY_TVS_RAIDER, VehicleCatalog.fromDeviceName("TVS Raider 125")?.key)
        assertEquals(VehicleCatalog.KEY_TVS_NTORQ, VehicleCatalog.fromDeviceName("TVS NTORQ 125")?.key)
        assertEquals(VehicleCatalog.KEY_TVS_NTORQ, VehicleCatalog.fromDeviceName("TVS Ntorq Race XP")?.key)
        assertEquals(VehicleCatalog.KEY_TVS_JUPITER, VehicleCatalog.fromDeviceName("TVS Jupiter")?.key)
        assertEquals(VehicleCatalog.KEY_TVS_RADEON, VehicleCatalog.fromDeviceName("TVS Radeon")?.key)
    }

    @Test
    fun matchingIsCaseInsensitiveAndTrimsWhitespace() {
        assertEquals(VehicleCatalog.KEY_TVS_RONIN, VehicleCatalog.fromDeviceName("  tVs rOnIn  ")?.key)
        assertEquals(VehicleCatalog.KEY_TVS_APACHE, VehicleCatalog.fromDeviceName("tvs APACHE")?.key)
        assertEquals(VehicleCatalog.KEY_TVS_RAIDER, VehicleCatalog.fromDeviceName("RAIDER")?.key)
        assertEquals(VehicleCatalog.KEY_TVS_JUPITER, VehicleCatalog.fromDeviceName("jupiter 110")?.key)
        assertEquals(VehicleCatalog.KEY_TVS_NTORQ, VehicleCatalog.fromDeviceName("NtOrQ")?.key)
        assertEquals(VehicleCatalog.KEY_TVS_RADEON, VehicleCatalog.fromDeviceName("radeon")?.key)
    }

    @Test
    fun tvsBrandWithoutModelFallsBackToBrandProfile() {
        val fromTvs = VehicleCatalog.fromDeviceName("TVS Cluster")
        assertEquals(VehicleCatalog.KEY_TVS_DEFAULT, fromTvs?.key)
        assertTrue(fromTvs?.isTvs == true)

        assertEquals(VehicleCatalog.KEY_TVS_DEFAULT, VehicleCatalog.fromDeviceName("TVS SmartXonnect")?.key)
        assertEquals(VehicleCatalog.KEY_TVS_DEFAULT, VehicleCatalog.fromDeviceName("Smart Connect")?.key)
        assertEquals(VehicleCatalog.KEY_TVS_DEFAULT, VehicleCatalog.fromDeviceName("smartxonnect")?.key)
    }

    @Test
    fun unknownNamesReturnNull() {
        assertNull(VehicleCatalog.fromDeviceName("Honda Shine"))
        assertNull(VehicleCatalog.fromDeviceName("Hero Splendor Plus"))
        assertNull(VehicleCatalog.fromDeviceName("Mi Smart Band 7"))
        assertNull(VehicleCatalog.fromDeviceName("Unnamed device"))
    }

    @Test
    fun nullAndBlankNamesReturnNull() {
        assertNull(VehicleCatalog.fromDeviceName(null))
        assertNull(VehicleCatalog.fromDeviceName(""))
        assertNull(VehicleCatalog.fromDeviceName("   "))
    }

    @Test
    fun catalogContainsModelsAndGenericFallback() {
        assertTrue(VehicleCatalog.profiles.all { it.isTvs })
        assertTrue(VehicleCatalog.profiles.map { it.key }.containsAll(listOf(
            VehicleCatalog.KEY_TVS_RONIN,
            VehicleCatalog.KEY_TVS_APACHE,
            VehicleCatalog.KEY_TVS_RAIDER,
            VehicleCatalog.KEY_TVS_NTORQ,
            VehicleCatalog.KEY_TVS_JUPITER,
            VehicleCatalog.KEY_TVS_RADEON,
        )))
        assertFalse(VehicleCatalog.generic.isTvs)
        assertEquals(VehicleCatalog.KEY_GENERIC, VehicleCatalog.generic.key)
        assertTrue(VehicleCatalog.all.contains(VehicleCatalog.generic))
    }

    @Test
    fun resolvePrefersOverrideThenLastConnectedThenGeneric() {
        assertEquals(
            VehicleCatalog.KEY_TVS_APACHE,
            VehicleCatalog.resolve(VehicleCatalog.KEY_TVS_APACHE, VehicleCatalog.KEY_TVS_RONIN).key,
        )
        assertEquals(
            VehicleCatalog.KEY_TVS_RONIN,
            VehicleCatalog.resolve(null, VehicleCatalog.KEY_TVS_RONIN).key,
        )
        assertEquals(VehicleCatalog.generic, VehicleCatalog.resolve(null, null))
        assertEquals(VehicleCatalog.generic, VehicleCatalog.resolve("", "  "))
        assertEquals(VehicleCatalog.generic, VehicleCatalog.resolve("not_a_profile", "also_bad"))
        assertEquals(
            VehicleCatalog.KEY_TVS_RAIDER,
            VehicleCatalog.resolve("unknown", VehicleCatalog.KEY_TVS_RAIDER).key,
        )
    }

    @Test
    fun byKeyFindsAllProfilesIncludingDefaultTvs() {
        assertEquals(VehicleCatalog.KEY_TVS_RONIN, VehicleCatalog.byKey("TVS_RONIN")?.key)
        assertEquals(VehicleCatalog.KEY_GENERIC, VehicleCatalog.byKey(VehicleCatalog.KEY_GENERIC)?.key)
        assertEquals(VehicleCatalog.KEY_TVS_DEFAULT, VehicleCatalog.byKey(VehicleCatalog.KEY_TVS_DEFAULT)?.key)
        assertNull(VehicleCatalog.byKey(null))
        assertNull(VehicleCatalog.byKey("missing"))
    }
}
