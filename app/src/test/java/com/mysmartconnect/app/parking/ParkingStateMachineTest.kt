package com.mysmartconnect.app.parking

import com.mysmartconnect.app.BASE_MONO_MS
import com.mysmartconnect.app.BASE_WALL_MS
import com.mysmartconnect.app.parking.domain.ParkingCommand
import com.mysmartconnect.app.parking.domain.ParkingStateMachine
import com.mysmartconnect.app.rideSample
import com.mysmartconnect.app.telemetry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParkingStateMachineTest {

    private fun zeroSample(sec: Long) =
        rideSample(BASE_WALL_MS + sec * 1000L, BASE_MONO_MS + sec * 1000L, telemetry(speed = 0, odo = 100.0))

    private fun movingSample(sec: Long, speed: Int = 30) =
        rideSample(BASE_WALL_MS + sec * 1000L, BASE_MONO_MS + sec * 1000L, telemetry(speed = speed, odo = 100.2))

    private fun fix(wallMs: Long, accuracyM: Double, lat: Double = 12.97, lon: Double = 77.59) =
        LocationFix(lat = lat, lon = lon, accuracyM = accuracyM, wallMs = wallMs, provider = "gps")

    @Test
    fun disabledOrNoPermissionNeverRequestsOrSaves() {
        val fsm = ParkingStateMachine()
        assertFalse(fsm.configure(enabled = false, hasFinePermission = true))
        assertEquals(ParkingStateMachine.Phase.DISABLED, fsm.phase)
        assertTrue(fsm.onSample(zeroSample(0), connected = true, enabled = false, hasFinePermission = true).isEmpty())
        assertNull(fsm.onLinkLost(BASE_MONO_MS + 2000, BASE_WALL_MS + 2000, enabled = false, hasFinePermission = true))

        assertFalse(fsm.configure(enabled = true, hasFinePermission = false))
        assertTrue(fsm.onSample(zeroSample(0), connected = true, enabled = true, hasFinePermission = false).isEmpty())
        assertNull(fsm.onLinkLost(BASE_MONO_MS + 2000, BASE_WALL_MS + 2000, enabled = true, hasFinePermission = false))
    }

    @Test
    fun stationarySampleStartsEpisodeAndRequestsFix() {
        val fsm = ParkingStateMachine()
        fsm.configure(true, true)
        assertEquals(ParkingStateMachine.Phase.IDLE, fsm.phase)
        // moving sample keeps it idle
        assertTrue(fsm.onSample(movingSample(0), true, true, true).isEmpty())
        assertFalse(fsm.isStationary)

        val cmds = fsm.onSample(zeroSample(1), true, true, true)
        val req = cmds.single() as ParkingCommand.RequestLocation
        assertTrue(fsm.isStationary)
        assertEquals(fsm.episodeId, req.episodeId)
        assertEquals(60_000L, req.timeoutMs)
    }

    @Test
    fun fixesAcceptedOnlyDuringCurrentStationaryEpisode() {
        val fsm = ParkingStateMachine()
        fsm.configure(true, true)
        // fix before stationary: rejected (not stationary)
        assertFalse(fsm.onFix(fix(BASE_WALL_MS, 15.0), BASE_WALL_MS + 1000))

        fsm.onSample(zeroSample(0), true, true, true)
        // fix captured before the bike stopped (beyond tolerance): rejected
        assertFalse(fsm.onFix(fix(BASE_WALL_MS - 10_000, 15.0), BASE_WALL_MS + 1000))
        // fix captured while stationary: accepted
        assertTrue(fsm.onFix(fix(BASE_WALL_MS + 1000, 15.0), BASE_WALL_MS + 1000))
        // fix too inaccurate / too old: rejected
        assertFalse(fsm.onFix(fix(BASE_WALL_MS + 1000, 250.0), BASE_WALL_MS + 2000))
        assertFalse(fsm.onFix(fix(BASE_WALL_MS - 16 * 60_000L, 15.0), BASE_WALL_MS + 2000))
        // invalid coordinates
        assertFalse(fsm.onFix(LocationFix(200.0, 77.0, 10.0, BASE_WALL_MS + 1000), BASE_WALL_MS + 2000))
    }

    @Test
    fun movementClearsEpisodeAndDiscardsFixes() {
        val fsm = ParkingStateMachine()
        fsm.configure(true, true)
        val req = fsm.onSample(zeroSample(0), true, true, true).single() as ParkingCommand.RequestLocation
        assertTrue(fsm.onFix(fix(BASE_WALL_MS + 1000, 15.0), BASE_WALL_MS + 1000))

        val cleared = fsm.onSample(movingSample(5), true, true, true)
        assertEquals(req.episodeId, (cleared.single() as ParkingCommand.ClearEpisode).episodeId)
        assertFalse(fsm.isStationary)
        assertNull(fsm.currentBestFix)

        // New stationary episode starts with no inherited fix.
        fsm.onSample(zeroSample(6), true, true, true)
        assertNull(fsm.currentBestFix)
        assertNull(
            fsm.onLinkLost(
                nowMonoMs = BASE_MONO_MS + 9_000,
                nowWallMs = BASE_WALL_MS + 9_000,
                enabled = true,
                hasFinePermission = true,
            ),
        )
        assertFalse(fsm.isStationary)
    }

    @Test
    fun autoSavesGoodSpotOnFreshStationaryDisconnect() {
        val fsm = ParkingStateMachine()
        fsm.configure(true, true)
        fsm.onSample(zeroSample(0), true, true, true)
        assertTrue(fsm.onFix(fix(BASE_WALL_MS + 2000, 20.0, lat = 12.5, lon = 77.5), BASE_WALL_MS + 2000))

        val spot = fsm.onLinkLost(
            nowMonoMs = BASE_MONO_MS + 6_000,
            nowWallMs = BASE_WALL_MS + 6_000,
            enabled = true,
            hasFinePermission = true,
            odometerKm = 123.4,
            tripId = 7L,
            roadName = "MG Road",
        )
        assertNotNull(spot)
        assertEquals(12.5, spot!!.lat, 1e-9)
        assertEquals(20.0, spot.accuracyM, 1e-9)
        assertEquals(4_000L, spot.fixAgeMs)
        assertEquals(ParkingTrigger.AUTO_DISCONNECT, spot.trigger)
        assertEquals(ParkingQuality.GOOD, spot.quality)
        assertEquals(123.4, spot.odometerKm!!, 1e-9)
        assertEquals(7L, spot.tripId)
        assertEquals("MG Road", spot.roadName)
        assertTrue(spot.isLatest)
        assertFalse(fsm.isStationary)
    }

    @Test
    fun autoSaveMarksApproximateWhenFixIsOldOrLoose() {
        val fsm = ParkingStateMachine()
        fsm.configure(true, true)
        fsm.onSample(zeroSample(0), true, true, true)
        assertTrue(fsm.onFix(fix(BASE_WALL_MS + 1000, 80.0), BASE_WALL_MS + 1000))

        // last fresh sample age 8 s (<= 10 s), wall clock 80 s later => fix age 79 s > 60 s
        val spot = fsm.onLinkLost(
            nowMonoMs = BASE_MONO_MS + 8_000,
            nowWallMs = BASE_WALL_MS + 80_000,
            enabled = true,
            hasFinePermission = true,
            roadName = "On route",
        )!!
        assertEquals(ParkingTrigger.AUTO_APPROX, spot.trigger)
        assertEquals(ParkingQuality.APPROXIMATE, spot.quality)
        assertEquals(79_000L, spot.fixAgeMs)
        assertNull(spot.roadName) // placeholder sanitized away
    }

    @Test
    fun autoSaveRequiresFreshZeroSpeedSample() {
        val fsm = ParkingStateMachine()
        fsm.configure(true, true)
        fsm.onSample(zeroSample(0), true, true, true)
        assertTrue(fsm.onFix(fix(BASE_WALL_MS + 1000, 15.0), BASE_WALL_MS + 1000))
        // stale: last fresh sample 11 s ago (> 10 s)
        assertNull(
            fsm.onLinkLost(BASE_MONO_MS + 11_000, BASE_WALL_MS + 11_000, enabled = true, hasFinePermission = true),
        )

        // moving link loss
        val fsm2 = ParkingStateMachine()
        fsm2.configure(true, true)
        fsm2.onSample(zeroSample(0), true, true, true)
        fsm2.onFix(fix(BASE_WALL_MS + 1000, 15.0), BASE_WALL_MS + 1000)
        fsm2.onSample(movingSample(5), true, true, true)
        assertNull(
            fsm2.onLinkLost(BASE_MONO_MS + 6_000, BASE_WALL_MS + 6_000, enabled = true, hasFinePermission = true),
        )
    }

    @Test
    fun tickRequestsAgainUntilStrongFixOrWindowExpires() {
        val cfg = ParkingConfig(fixRequestIntervalMs = 10_000, fixAttemptWindowMs = 60_000)
        val fsm = ParkingStateMachine(cfg)
        fsm.configure(true, true)
        fsm.onSample(zeroSample(0), true, true, true)
        assertTrue(fsm.onTick(BASE_MONO_MS + 5_000, enabled = true, hasFinePermission = true).isEmpty())
        val again = fsm.onTick(BASE_MONO_MS + 10_000, enabled = true, hasFinePermission = true)
        assertTrue(again.single() is ParkingCommand.RequestLocation)

        // strong fix stops further requests
        assertTrue(fsm.onFix(fix(BASE_WALL_MS + 10_000, 25.0), BASE_WALL_MS + 10_000))
        assertTrue(fsm.hasStrongFix)
        assertTrue(fsm.onTick(BASE_MONO_MS + 20_000, enabled = true, hasFinePermission = true).isEmpty())
        assertTrue(fsm.onTick(BASE_MONO_MS + 30_000, enabled = true, hasFinePermission = true).isEmpty())

        // window expiry stops requests even without strong fix
        val fsm2 = ParkingStateMachine(cfg)
        fsm2.configure(true, true)
        fsm2.onSample(zeroSample(0), true, true, true)
        assertTrue(fsm2.onTick(BASE_MONO_MS + 61_000, enabled = true, hasFinePermission = true).isEmpty())
    }

    @Test
    fun prefersMostAccurateFixInEpisode() {
        val fsm = ParkingStateMachine()
        fsm.configure(true, true)
        fsm.onSample(zeroSample(0), true, true, true)
        fsm.onFix(fix(BASE_WALL_MS + 1000, 120.0, lat = 1.0, lon = 1.0), BASE_WALL_MS + 1000)
        fsm.onFix(fix(BASE_WALL_MS + 2000, 15.0, lat = 2.0, lon = 2.0), BASE_WALL_MS + 2000)
        fsm.onFix(fix(BASE_WALL_MS + 3000, 40.0, lat = 3.0, lon = 3.0), BASE_WALL_MS + 3000)
        val spot = fsm.onLinkLost(BASE_MONO_MS + 4_000, BASE_WALL_MS + 4_000, true, true)!!
        assertEquals(2.0, spot.lat, 1e-9)
        assertEquals(15.0, spot.accuracyM, 1e-9)
        assertEquals(ParkingQuality.GOOD, spot.quality)
    }

    @Test
    fun manualSaveFreshAndFallbackRules() {
        val fsm = ParkingStateMachine()
        fsm.configure(true, true)
        val now = BASE_WALL_MS + 100_000

        assertTrue(
            fsm.createManualSpot(fix(now - 1000, 15.0), false, now, enabled = false, hasFinePermission = true)
                is ManualSaveResult.Failed,
        )
        assertTrue(
            fsm.createManualSpot(fix(now - 1000, 15.0), false, now, enabled = true, hasFinePermission = false)
                is ManualSaveResult.Failed,
        )
        assertTrue(
            fsm.createManualSpot(null, false, now, true, true) is ManualSaveResult.Failed,
        )

        val good = fsm.createManualSpot(
            fix(now - 1000, 15.0), false, now, true, true, odometerKm = 50.0, tripId = 3L, roadName = "Ring Road",
        ) as ManualSaveResult.Saved
        assertEquals(ParkingTrigger.MANUAL, good.spot.trigger)
        assertEquals(ParkingQuality.GOOD, good.spot.quality)
        assertEquals(1_000L, good.spot.fixAgeMs)
        assertEquals("Ring Road", good.spot.roadName)

        val approx = fsm.createManualSpot(fix(now - 1000, 90.0), false, now, true, true) as ManualSaveResult.Saved
        assertEquals(ParkingTrigger.MANUAL, approx.spot.trigger)
        assertEquals(ParkingQuality.APPROXIMATE, approx.spot.quality)

        assertTrue(fsm.createManualSpot(fix(now - 1000, 250.0), false, now, true, true) is ManualSaveResult.Failed)
        assertTrue(fsm.createManualSpot(fix(now - 40_000, 15.0), false, now, true, true) is ManualSaveResult.Failed)

        // fallback: <= 10 min and <= 500 m, always MANUAL_FALLBACK + APPROXIMATE
        val fallback = fsm.createManualSpot(
            fix(now - 5 * 60_000L, 300.0), true, now, true, true,
        ) as ManualSaveResult.Saved
        assertEquals(ParkingTrigger.MANUAL_FALLBACK, fallback.spot.trigger)
        assertEquals(ParkingQuality.APPROXIMATE, fallback.spot.quality)
        assertTrue(fsm.createManualSpot(fix(now - 11 * 60_000L, 30.0), true, now, true, true) is ManualSaveResult.Failed)
        assertTrue(fsm.createManualSpot(fix(now - 60_000L, 600.0), true, now, true, true) is ManualSaveResult.Failed)
        assertTrue(fsm.createManualSpot(null, true, now, true, true) is ManualSaveResult.Failed)
    }

    @Test
    fun togglingOffClearsEpisode() {
        val fsm = ParkingStateMachine()
        fsm.configure(true, true)
        fsm.onSample(zeroSample(0), true, true, true)
        assertTrue(fsm.onFix(fix(BASE_WALL_MS + 1000, 15.0), BASE_WALL_MS + 1000))
        assertTrue(fsm.onSample(null, connected = true, enabled = false, hasFinePermission = true).single() is ParkingCommand.ClearEpisode)
        assertEquals(ParkingStateMachine.Phase.DISABLED, fsm.phase)
        assertNull(fsm.currentBestFix)
    }

    @Test
    fun roadNameSanitizer() {
        assertNull(RoadNameSanitizer.sanitize(null))
        assertNull(RoadNameSanitizer.sanitize("   "))
        assertNull(RoadNameSanitizer.sanitize("On route"))
        assertNull(RoadNameSanitizer.sanitize("—"))
        assertNull(RoadNameSanitizer.sanitize("Turn left onto MG Road"))
        assertNull(RoadNameSanitizer.sanitize("Keep right"))
        assertEquals("MG Road", RoadNameSanitizer.sanitize(" MG Road "))
        assertEquals("NH 48", RoadNameSanitizer.sanitize("NH 48"))
    }
}
