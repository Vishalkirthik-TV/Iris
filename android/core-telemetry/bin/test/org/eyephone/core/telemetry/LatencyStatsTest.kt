package org.eyephone.core.telemetry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LatencyStatsTest {
    @Test
    fun `computes percentiles and rolling fps accurately`() {
        val stats = LatencyStats(capacity = 10)
        for (i in 1..10) {
            stats.record(durationMs = i * 5f, timestampMs = i * 50L)
        }

        val snap = stats.snapshot()
        assertEquals(10, snap.sampleCount)
        assertEquals(25f, snap.p50Ms, 0.01f)
        assertEquals(50f, snap.p95Ms, 0.01f)
        assertEquals(50f, snap.maxMs, 0.01f)
        assertTrue("Expected ~20 FPS, got ${snap.fps}", snap.fps in 19f..21f)
    }

    @Test
    fun `overwrites oldest samples on ring wraparound`() {
        val stats = LatencyStats(capacity = 4)
        stats.record(100f, 100L)
        stats.record(100f, 200L)
        stats.record(100f, 300L)
        stats.record(100f, 400L)
        // Overwrite all 4 entries with fast 20ms samples.
        stats.record(20f, 500L)
        stats.record(20f, 600L)
        stats.record(20f, 700L)
        stats.record(20f, 800L)

        val snap = stats.snapshot()
        assertEquals(20f, snap.maxMs, 0.01f)
        assertEquals(20f, snap.p95Ms, 0.01f)
    }
}
