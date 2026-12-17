package org.eyephone.core.tracker

import org.eyephone.core.tracker.RelativeDepth.Band
import org.eyephone.core.tracker.SurfaceRegions.Feature
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationDecisionEngineTest {
    private val emptyTracker = TrackerUpdate(hazards = emptyList(), primaryCue = null, focus = null)

    private fun nearCenterDepth(capturedMs: Long, valid: Boolean = true) = DepthObservation(
        capturedMs = capturedMs,
        valid = valid,
        leftBand = Band.FARTHER,
        centerBand = Band.NEARER,
        rightBand = Band.FARTHER,
        leftScore = 25,
        centerScore = 78,
        rightScore = 30,
    )

    private fun surfaceWith(
        capturedMs: Long,
        vararg regions: SurfaceRegionEvidence,
        valid: Boolean = true,
    ) = SurfaceObservation(
        capturedMs = capturedMs,
        valid = valid,
        regions = regions.toList(),
    )

    @Test
    fun `priority 1 yolo immediate cue wins over stairs and depth without waiting`() {
        val engine = NavigationDecisionEngine()
        val cue = SpatialCue(
            trackId = 1,
            label = "chair",
            distanceMeters = 1.1f,
            bearing = 0.05f,
            severity = HazardSeverity.CRITICAL,
            shouldSpeak = true,
        )
        val trackerUpdate = TrackerUpdate(hazards = emptyList(), primaryCue = cue, focus = null)

        val decision = engine.evaluate(
            nowMs = 1_000L,
            trackerUpdate = trackerUpdate,
            depth = null,
            surface = null,
        )

        assertEquals(DecisionSource.OBJECT_TRACKER, decision.source)
        assertEquals(HazardSeverity.CRITICAL, decision.severity)
        assertEquals("Chair ahead", decision.message)
        assertEquals(1.1f, decision.distanceMeters)
        assertTrue(decision.shouldEmitAudio)
        assertTrue(decision.shouldSpeak)
    }

    @Test
    fun `stairs require two distinct surface scans and ignore duplicate timestamps`() {
        val engine = NavigationDecisionEngine()
        val stairs = SurfaceRegionEvidence(
            feature = Feature.STAIRS,
            sector = HorizontalSector.CENTER,
            coveragePercent = 12,
            spansCenter = true,
        )

        // First scan: only 1/2 confirmation, must not emit yet.
        val first = engine.evaluate(
            nowMs = 1_000L,
            trackerUpdate = emptyTracker,
            depth = null,
            surface = surfaceWith(900L, stairs),
        )
        assertEquals(DecisionSource.NONE, first.source)
        assertFalse(first.shouldEmitAudio)

        // Same surface timestamp re-evaluated on next YOLO frame must NOT advance streak.
        val duplicate = engine.evaluate(
            nowMs = 1_080L,
            trackerUpdate = emptyTracker,
            depth = null,
            surface = surfaceWith(900L, stairs),
        )
        assertEquals(DecisionSource.NONE, duplicate.source)

        // Second distinct scan confirms stairs.
        val confirmed = engine.evaluate(
            nowMs = 1_300L,
            trackerUpdate = emptyTracker,
            depth = null,
            surface = surfaceWith(1_250L, stairs),
        )
        assertEquals(DecisionSource.STRUCTURAL_HAZARD, confirmed.source)
        assertEquals(HazardSeverity.URGENT, confirmed.severity)
        assertEquals("Possible stairs ahead", confirmed.message)
        assertNull(confirmed.distanceMeters)
        assertTrue(confirmed.shouldEmitAudio)
        assertTrue(confirmed.shouldSpeak)
    }

    @Test
    fun `unknown close obstacle requires three distinct depth updates and uses surface label when corroborating`() {
        val engine = NavigationDecisionEngine()
        val wall = SurfaceRegionEvidence(
            feature = Feature.WALL,
            sector = HorizontalSector.LEFT,
            coveragePercent = 28,
            spansCenter = true,
        )

        val d1 = engine.evaluate(1_000L, emptyTracker, nearCenterDepth(950L), surfaceWith(940L, wall))
        val d2 = engine.evaluate(1_200L, emptyTracker, nearCenterDepth(1_150L), surfaceWith(940L, wall))
        assertEquals(DecisionSource.NONE, d1.source)
        assertEquals(DecisionSource.NONE, d2.source)

        val d3 = engine.evaluate(1_400L, emptyTracker, nearCenterDepth(1_350L), surfaceWith(1_300L, wall))
        assertEquals(DecisionSource.UNKNOWN_OBSTACLE, d3.source)
        assertEquals(HazardSeverity.CAUTION, d3.severity)
        assertEquals("Possible wall ahead", d3.message)
        assertNull(d3.distanceMeters)
        assertTrue(d3.shouldEmitAudio)
        assertTrue(d3.shouldSpeak)
    }

    @Test
    fun `low texture invalid depth or stale observations reset streaks and stay silent`() {
        val engine = NavigationDecisionEngine()

        engine.evaluate(1_000L, emptyTracker, nearCenterDepth(950L), null)
        engine.evaluate(1_200L, emptyTracker, nearCenterDepth(1_150L), null)

        // Blank wall produces invalid depth -> resets streak.
        val blankWall = engine.evaluate(1_400L, emptyTracker, nearCenterDepth(1_350L, valid = false), null)
        assertEquals(DecisionSource.NONE, blankWall.source)
        assertTrue(blankWall.reason.contains("uncertain", ignoreCase = true))

        // Next valid depth starts back at 1/3, not 3/3.
        val afterReset = engine.evaluate(1_600L, emptyTracker, nearCenterDepth(1_550L, valid = true), null)
        assertEquals(DecisionSource.NONE, afterReset.source)

        // Stale depth (>950ms old) is ignored.
        val stale = engine.evaluate(3_000L, emptyTracker, nearCenterDepth(1_550L, valid = true), null)
        assertEquals(DecisionSource.NONE, stale.source)
        assertTrue(stale.reason.contains("stale", ignoreCase = true))
    }

    @Test
    fun `rapid turn clears auxiliary streaks and withholds auxiliary cues`() {
        val engine = NavigationDecisionEngine()
        val stairs = SurfaceRegionEvidence(
            feature = Feature.STAIRS,
            sector = HorizontalSector.CENTER,
            coveragePercent = 15,
            spansCenter = true,
        )

        engine.evaluate(1_000L, emptyTracker, nearCenterDepth(950L), surfaceWith(950L, stairs))
        val turning = engine.evaluate(
            nowMs = 1_200L,
            trackerUpdate = emptyTracker,
            depth = nearCenterDepth(1_150L),
            surface = surfaceWith(1_150L, stairs),
            isTurningRapidly = true,
        )
        assertEquals(DecisionSource.NONE, turning.source)
        assertEquals("Withheld: turning rapidly", turning.reason)

        // After turn stops, streak must rebuild from 1/2 instead of firing immediately.
        val afterTurn = engine.evaluate(
            nowMs = 1_500L,
            trackerUpdate = emptyTracker,
            depth = null,
            surface = surfaceWith(1_450L, stairs),
            isTurningRapidly = false,
        )
        assertEquals(DecisionSource.NONE, afterTurn.source)
    }

    @Test
    fun `orientation landmarks persist silently without interrupting audio`() {
        val engine = NavigationDecisionEngine()
        val door = SurfaceRegionEvidence(
            feature = Feature.DOOR,
            sector = HorizontalSector.RIGHT,
            coveragePercent = 10,
            spansCenter = false,
        )

        engine.evaluate(1_000L, emptyTracker, null, surfaceWith(950L, door))
        val confirmed = engine.evaluate(1_400L, emptyTracker, null, surfaceWith(1_350L, door))

        assertEquals(DecisionSource.LANDMARK, confirmed.source)
        assertEquals("Possible doorway right", confirmed.message)
        assertFalse(confirmed.shouldEmitAudio)
        assertFalse(confirmed.shouldSpeak)
    }
}
