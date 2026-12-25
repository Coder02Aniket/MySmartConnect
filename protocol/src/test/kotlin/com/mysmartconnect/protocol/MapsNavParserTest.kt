package com.mysmartconnect.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Parser tests covering the Google Maps notification layouts observed on Android 16 (2026):
 *  - ProgressStyle / Live Updates: title = instruction, subText = "Arrive 5:40 PM",
 *    distance = progressSegments[0].length - progress.
 *  - Classic / swapped: title = distance ("450 m"), text = instruction, subText = trip summary.
 */
class MapsNavParserTest {

    @Test
    fun progressStyleLayout_android16Maps() {
        val g = MapsNavParser.parse(
            MapsNavInput(
                title = "Turn right onto MG Road",
                subText = "Arrive 5:40 PM",
                progress = 0,
                progressMax = 165000,
                firstSegmentLengthMeters = 80000,
                nowMinutesOfDay = 17 * 60,
            ),
        )
        assertEquals(RoninManeuver.TURN_RIGHT, g.maneuver)
        assertEquals(80000, g.distanceToTurnMeters)
        assertEquals(165000, g.remainingDistanceMeters)
        assertEquals(40, g.etaMinutes)
        assertEquals("Turn right onto MG Road", g.instruction)
        assertEquals("MG Road", g.roadName)
        assertEquals("MG Road", g.lcdText)
        assertEquals("5:40 PM", g.arrivalClock)
        assertTrue(g.hasUsableGuidance)
    }

    @Test
    fun progressStyleLayout_subtractsProgressWithinLeg() {
        val g = MapsNavParser.parse(
            MapsNavInput(
                title = "Turn left onto NH 48",
                subText = "Arrive 6:15 PM",
                progress = 1200,
                progressMax = 20000,
                firstSegmentLengthMeters = 1500,
                nowMinutesOfDay = 18 * 60,
            ),
        )
        assertEquals(300, g.distanceToTurnMeters)
        assertEquals(18800, g.remainingDistanceMeters)
        assertEquals(15, g.etaMinutes)
        assertEquals(RoninManeuver.TURN_LEFT, g.maneuver)
    }

    @Test
    fun progressStyleLayout_ignoresMeaninglessZeroProgress() {
        val g = MapsNavParser.parse(
            MapsNavInput(
                title = "Head north on Main St",
                firstSegmentLengthMeters = 62434,
                progress = 0,
                progressMax = 165000,
            ),
        )
        assertEquals(62434, g.distanceToTurnMeters)
        assertEquals(165000, g.remainingDistanceMeters)
        assertEquals(RoninManeuver.GO_STRAIGHT, g.maneuver)
        assertEquals("Main St", g.roadName)
    }

    @Test
    fun classicSwappedLayout_titleIsDistance_textIsInstruction_subTextIsTrip() {
        val g = MapsNavParser.parse(
            MapsNavInput(
                title = "450 m",
                text = "Turn left onto NH 48",
                subText = "12 min - 0.8 mi - 7:25 PM ETA",
                nowMinutesOfDay = 19 * 60,
            ),
        )
        assertEquals(RoninManeuver.TURN_LEFT, g.maneuver)
        assertEquals(450, g.distanceToTurnMeters)
        assertEquals(12, g.etaMinutes)
        assertEquals(1287, g.remainingDistanceMeters)
        assertEquals("NH 48", g.lcdText)
        assertEquals("7:25 PM", g.arrivalClock)
    }

    @Test
    fun classicLayout_titleIsInstruction_textIsInDistance() {
        val g = MapsNavParser.parse(
            MapsNavInput(
                title = "Turn right onto MG Road",
                text = "In 300 m",
                subText = "5:55 PM",
                nowMinutesOfDay = 17 * 60 + 30,
            ),
        )
        assertEquals(300, g.distanceToTurnMeters)
        assertEquals(25, g.etaMinutes)
        assertEquals(RoninManeuver.TURN_RIGHT, g.maneuver)
        assertEquals("MG Road", g.lcdText)
    }

    @Test
    fun inlineDistanceWithInstruction_isSplit() {
        val g = MapsNavParser.parse(
            MapsNavInput(title = "3.7 km · Jl. Antapani City Mas III No.12"),
        )
        assertEquals(3700, g.distanceToTurnMeters)
        assertEquals("Jl. Antapani City Mas III No.12", g.instruction)
        assertEquals("Jl. Antapani", g.lcdText)
        assertEquals(RoninManeuver.GO_STRAIGHT, g.maneuver)
    }

    @Test
    fun instructionWithEmbeddedDistance_parsesDistanceAndRoad() {
        val g = MapsNavParser.parse(MapsNavInput(title = "In 300 m, turn right onto MG Road"))
        assertEquals(300, g.distanceToTurnMeters)
        assertEquals(RoninManeuver.TURN_RIGHT, g.maneuver)
        assertEquals("MG Road", g.roadName)
    }

    @Test
    fun distanceFirstWithInstructionOnOneLine_isSplit() {
        val g = MapsNavParser.parse(
            MapsNavInput(title = "140 m · Turn right onto Rue du Houblon/Hopstraat"),
        )
        assertEquals(140, g.distanceToTurnMeters)
        assertEquals("Turn right onto Rue du Houblon/Hopstraat", g.instruction)
        assertEquals("Rue du Houblon/H", g.lcdText)
        assertEquals(RoninManeuver.TURN_RIGHT, g.maneuver)
    }

    @Test
    fun roundabout_usesRoundaboutCodeAndRoadText() {
        val g = MapsNavParser.parse(
            MapsNavInput(
                title = "At roundabout, take 2nd exit onto Station Rd",
                subText = "Arrive 5:55 PM",
                progress = 0,
                firstSegmentLengthMeters = 300,
                nowMinutesOfDay = 17 * 60 + 30,
            ),
        )
        assertEquals(RoninManeuver.ROUNDABOUT, g.maneuver)
        assertEquals(68, g.maneuver.code)
        assertEquals("Station Rd", g.roadName)
        assertEquals("Station Rd", g.lcdText)
        assertEquals(25, g.etaMinutes)
    }

    @Test
    fun uTurn_detected() {
        val g = MapsNavParser.parse(MapsNavInput(title = "Make a U-turn onto Ring Rd"))
        assertEquals(RoninManeuver.U_TURN, g.maneuver)
        assertEquals(41, g.maneuver.code)
        assertEquals("Ring Rd", g.lcdText)
    }

    @Test
    fun keepSlightSharpManeuvers_areDistinguished() {
        assertEquals(RoninManeuver.KEEP_LEFT, MapsNavParser.guessManeuver("Keep left onto NH 48"))
        assertEquals(RoninManeuver.KEEP_RIGHT, MapsNavParser.guessManeuver("Keep right at the fork"))
        assertEquals(RoninManeuver.SLIGHT_LEFT, MapsNavParser.guessManeuver("Slight left onto Temple St"))
        assertEquals(RoninManeuver.SLIGHT_RIGHT, MapsNavParser.guessManeuver("Slight right toward Airport Rd"))
        assertEquals(RoninManeuver.SHARP_LEFT, MapsNavParser.guessManeuver("Sharp left onto Old Rd"))
        assertEquals(RoninManeuver.SHARP_RIGHT, MapsNavParser.guessManeuver("Sharp right onto Hill Rd"))
        assertEquals(RoninManeuver.TURN_LEFT, MapsNavParser.guessManeuver("Turn left"))
        assertEquals(RoninManeuver.TURN_RIGHT, MapsNavParser.guessManeuver("Turn right onto Left Bank Rd"))
        assertEquals(RoninManeuver.GO_STRAIGHT, MapsNavParser.guessManeuver("Continue onto Ring Rd"))
        assertEquals(RoninManeuver.GO_STRAIGHT, MapsNavParser.guessManeuver("Head northwest on Main St"))
    }

    @Test
    fun arrival_isDestinationWithShortLabel() {
        val g = MapsNavParser.parse(
            MapsNavInput(
                title = "Arriving at destination",
                subText = "50 m",
            ),
        )
        assertEquals(RoninManeuver.DESTINATION, g.maneuver)
        assertEquals("You Arrived", g.lcdText)
        assertEquals(50, g.remainingDistanceMeters)
        assertFalse(g.isPrematureArrival)
        assertTrue(g.hasUsableGuidance)
    }

    @Test
    fun arrivalAtRouteStart_isPrematureAndIgnored() {
        val g = MapsNavParser.parse(
            MapsNavInput(
                title = "Arriving at destination",
                progress = 0,
                progressMax = 12000,
                firstSegmentLengthMeters = 12000,
            ),
        )
        assertEquals(RoninManeuver.DESTINATION, g.maneuver)
        assertTrue(g.isPrematureArrival)
        assertFalse(g.hasUsableGuidance)
    }

    @Test
    fun emptyAndStartingPlaceholders_areNotUsable() {
        val empty = MapsNavParser.parse(MapsNavInput())
        assertTrue(empty.isPlaceholder)
        assertFalse(empty.hasUsableGuidance)
        assertNull(empty.distanceToTurnMeters)

        val starting = MapsNavParser.parse(MapsNavInput(title = "Starting navigation…"))
        assertTrue(starting.isPlaceholder)
        assertFalse(starting.hasUsableGuidance)
    }

    @Test
    fun departureWithNoRoadMarker_keepsTowardRoad() {
        val g = MapsNavParser.parse(
            MapsNavInput(
                title = "0 ft",
                text = "toward E Virginia Ave",
                subText = "17 min - 0.8 mi - 7:25 PM ETA",
                nowMinutesOfDay = 19 * 60 + 8,
            ),
        )
        assertEquals(0, g.distanceToTurnMeters)
        assertEquals(RoninManeuver.GO_STRAIGHT, g.maneuver)
        assertEquals("E Virginia Ave", g.roadName)
        assertEquals("E Virginia Ave", g.lcdText)
        assertEquals(17, g.etaMinutes)
    }

    @Test
    fun units_areParsedIncludingThousandsAndDecimalComma() {
        assertEquals(305, MapsNavParser.parse(MapsNavInput(title = "1,000 ft")).distanceToTurnMeters)
        assertEquals(1200, MapsNavParser.parse(MapsNavInput(title = "1,2 km")).distanceToTurnMeters)
        assertEquals(1609, MapsNavParser.parse(MapsNavInput(title = "1 mi")).distanceToTurnMeters)
        assertEquals(300, MapsNavParser.parse(MapsNavInput(title = "300 m")).distanceToTurnMeters)
    }

    @Test
    fun lcdText_isSanitizedToAsciiAndMax16Chars() {
        assertEquals("Turn Left", MapsNavParser.toLcdAscii("Turn Left"))
        assertEquals("Go Straight", MapsNavParser.toLcdAscii("Go Straight"))
        assertEquals("You Arrived", MapsNavParser.toLcdAscii("You Arrived"))
        assertEquals(16, MapsNavParser.toLcdAscii("ABCDEFGHIJKLMNOPQRSTUV").length)
        assertEquals("A B", MapsNavParser.toLcdAscii("A  •  B"))
        assertEquals("Road", MapsNavParser.toLcdAscii("Röad"))
    }

    @Test
    fun clusterDistanceRoundsTo50mBuckets() {
        assertEquals(0, MapsNavParser.clusterDistanceMeters(0))
        assertEquals(40, MapsNavParser.clusterDistanceMeters(40))
        assertEquals(100, MapsNavParser.clusterDistanceMeters(120))
        assertEquals(150, MapsNavParser.clusterDistanceMeters(130))
        assertEquals(1000, MapsNavParser.clusterDistanceMeters(1000))
        assertEquals(1050, MapsNavParser.clusterDistanceMeters(1074))
    }
}
