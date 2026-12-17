package org.eyephone.core.tracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HazardTrackerTest {
    @Test
    fun `maintains track identity and escalates approaching center hazard to critical`() {
        val tracker = HazardTracker()
        val box1 = NormalizedBox(0.35f, 0.25f, 0.65f, 0.75f)
        val box2 = NormalizedBox(0.34f, 0.22f, 0.66f, 0.78f)

        val t1 = tracker.update(
            detections = listOf(RawDetection("person", 0.88f, box1)),
            depths = listOf(DepthEstimate(2.4f, 0.6f, DepthSource.PINHOLE_GEOMETRY)),
            timestampMs = 1_000L,
        )
        assertEquals(1, t1.hazards.size)
        val initialId = t1.hazards.first().trackId

        val t2 = tracker.update(
            detections = listOf(RawDetection("person", 0.91f, box2)),
            depths = listOf(DepthEstimate(1.0f, 0.6f, DepthSource.PINHOLE_GEOMETRY)),
            timestampMs = 1_200L,
        )
        val t3 = tracker.update(
            detections = listOf(RawDetection("person", 0.93f, box2)),
            depths = listOf(DepthEstimate(0.85f, 0.6f, DepthSource.PINHOLE_GEOMETRY)),
            timestampMs = 1_400L,
        )
        val updated = t3.hazards.first()
        assertEquals(initialId, updated.trackId)
        assertTrue("Expected positive closing speed", updated.closingSpeedMps > 0.5f)
        assertEquals(HazardSeverity.CRITICAL, updated.severity)
        assertNotNull(t3.primaryCue)
        assertTrue(t3.primaryCue!!.shouldSpeak)
    }

    @Test
    fun `suppresses rapid earcon and speech spam via cooldowns`() {
        val tracker = HazardTracker(speechCooldownMs = 3_500L)
        val centerBox = NormalizedBox(0.35f, 0.2f, 0.65f, 0.9f)
        val closeDepth = DepthEstimate(0.8f, 0.8f, DepthSource.PINHOLE_GEOMETRY)

        val first = tracker.update(
            listOf(RawDetection("chair", 0.9f, centerBox)),
            listOf(closeDepth),
            timestampMs = 1_000L,
        )
        assertNotNull(first.primaryCue)
        assertTrue(first.primaryCue!!.shouldSpeak)

        // 50ms later: earcon and speech should both be suppressed.
        val tooSoon = tracker.update(
            listOf(RawDetection("chair", 0.9f, centerBox)),
            listOf(closeDepth),
            timestampMs = 1_050L,
        )
        assertNull(tooSoon.primaryCue)

        // 250ms later (>180ms critical earcon cadence, <3500ms speech cooldown): earcon fires, speech suppressed.
        val earconOnly = tracker.update(
            listOf(RawDetection("chair", 0.9f, centerBox)),
            listOf(closeDepth),
            timestampMs = 1_250L,
        )
        assertNotNull(earconOnly.primaryCue)
        assertFalse(earconOnly.primaryCue!!.shouldSpeak)
    }

    @Test
    fun `expires stale tracks after TTL`() {
        val tracker = HazardTracker(trackTtlMs = 500L)
        val box = NormalizedBox(0.3f, 0.3f, 0.6f, 0.7f)

        tracker.update(
            listOf(RawDetection("bench", 0.85f, box)),
            listOf(DepthEstimate(2.0f, 0.5f, DepthSource.PINHOLE_GEOMETRY)),
            timestampMs = 1_000L,
        )

        val afterExpiry = tracker.update(emptyList(), emptyList(), timestampMs = 1_600L)
        assertTrue(afterExpiry.hazards.isEmpty())
    }

    private val chair = RawDetection("chair", 0.9f, NormalizedBox(0.3f, 0.2f, 0.6f, 0.8f))
    private val bench = RawDetection("bench", 0.9f, NormalizedBox(0.4f, 0.2f, 0.7f, 0.8f))
    private fun depth(m: Float) = DepthEstimate(m, 0.8f, DepthSource.PINHOLE_GEOMETRY)

    @Test fun holdsComparableFocusThenReevaluates() {
        val tracker = HazardTracker()
        fun frame(ms: Long) = tracker.update(listOf(chair, bench), listOf(depth(3.2f), depth(3f)), ms)
        tracker.update(listOf(chair), listOf(depth(3.2f)), 0)
        for (ms in 500L..1500L step 500) assertEquals("chair", frame(ms).focus?.label)
        assertEquals("bench", frame(2000).focus?.label)
    }

    @Test fun newCriticalHazardInterruptsAndOtherCriticalStillAlerts() {
        val tracker = HazardTracker()
        tracker.update(listOf(chair), listOf(depth(3f)), 0)
        val hit = tracker.update(listOf(chair, bench), listOf(depth(3f), depth(0.5f)), 100)
        assertEquals("bench", hit.primaryCue?.label)
        assertEquals("bench", hit.focus?.label)
        val next = tracker.update(listOf(chair, bench), listOf(depth(0.6f), depth(0.5f)), 150)
        assertEquals("chair", next.primaryCue?.label)
    }

    @Test fun missesAreSilentAndReacquiredSpeechIsDebouncedUntilReset() {
        val tracker = HazardTracker()
        fun detect(ms: Long) = tracker.update(listOf(chair), listOf(depth(0.7f)), ms)
        assertTrue(detect(0).primaryCue!!.shouldSpeak)
        val missed = tracker.update(emptyList(), emptyList(), 300)
        assertNull(missed.focus)
        assertNull(missed.primaryCue)
        assertFalse(detect(1000).primaryCue!!.shouldSpeak)
        tracker.reset()
        assertTrue(detect(1100).primaryCue!!.shouldSpeak)
    }
}
