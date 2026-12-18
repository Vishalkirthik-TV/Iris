package org.eyephone.core.tracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ActiveNavigationEngineTest {
    @Test
    fun `parses natural spoken destination phrases cleanly`() {
        assertEquals(
            "Friends Colony, Nagpur",
            VoiceDestinationParser.extractDestination("I want to go to Friends Colony in Nagpur"),
        )
        assertEquals(
            "Sitabuldi Metro",
            VoiceDestinationParser.extractDestination("Please take me to Sitabuldi Metro."),
        )
        assertEquals(
            "Central Park",
            VoiceDestinationParser.extractDestination("Navigate to Central Park"),
        )
    }

    @Test
    fun `guides left right straight advances waypoints and honors preferred feedback mode`() {
        val engine = ActiveNavigationEngine()
        // Waypoint 1 is directly North (~111m), Waypoint 2 is East of Waypoint 1.
        val w1 = NavWaypoint(21.1460, 79.0882, "Turn right onto Friends Colony Road", 110)
        val w2 = NavWaypoint(21.1460, 79.0895, "Arrive at Friends Colony", 135)
        engine.start("Friends Colony, Nagpur", listOf(w1, w2))

        // Facing East (90 deg) when target is North (0 deg) -> Turn Left (-90 deg).
        val leftCue = engine.evaluate(
            userLat = 21.1450,
            userLon = 79.0882,
            headingDeg = 90f,
            nowMs = 1_000L,
            guidanceMode = NavGuidanceMode.HAPTICS_ONLY,
        )
        assertNotNull(leftCue)
        assertEquals(TurnDirection.LEFT, leftCue!!.turnDirection)
        assertTrue(leftCue.shouldVibrate)
        assertFalse(leftCue.shouldSpeak)

        // Facing West (270 deg) when target is North (0 deg) -> Turn Right (+90 deg).
        val rightCue = engine.evaluate(
            userLat = 21.1450,
            userLon = 79.0882,
            headingDeg = 270f,
            nowMs = 3_000L,
            guidanceMode = NavGuidanceMode.VOICE_ONLY,
        )
        assertNotNull(rightCue)
        assertEquals(TurnDirection.RIGHT, rightCue!!.turnDirection)
        assertFalse(rightCue.shouldVibrate)
        assertTrue(rightCue.shouldSpeak)

        // Reach Waypoint 1 -> automatically advances to Waypoint 2 (East, ~90 deg).
        val straightToW2 = engine.evaluate(
            userLat = 21.1460,
            userLon = 79.0882,
            headingDeg = 90f,
            nowMs = 5_000L,
            guidanceMode = NavGuidanceMode.VOICE_AND_HAPTICS,
        )
        assertNotNull(straightToW2)
        assertEquals(1, straightToW2!!.stepIndex)
        assertEquals(TurnDirection.STRAIGHT, straightToW2.turnDirection)

        // Reach final destination -> ARRIVED.
        val arrivedCue = engine.evaluate(
            userLat = 21.1460,
            userLon = 79.0895,
            headingDeg = 90f,
            nowMs = 9_000L,
            guidanceMode = NavGuidanceMode.VOICE_AND_HAPTICS,
        )
        assertNotNull(arrivedCue)
        assertTrue(arrivedCue!!.arrived)
        assertEquals(TurnDirection.ARRIVED, arrivedCue.turnDirection)
    }
}
