package org.eyephone.core.tracker

import org.junit.Assert.assertEquals
import org.junit.Test

class DepthFusionTest {
    private val pinholeFallback = DepthEstimate(2.8f, 0.45f, DepthSource.PINHOLE_GEOMETRY)

    @Test
    fun `prefers valid ARCore depth over ML and pinhole`() {
        val best = DepthFusion.selectBest(
            candidates = listOf(
                DepthEstimate(2.5f, 0.8f, DepthSource.MONOCULAR_ML),
                DepthEstimate(2.1f, 0.85f, DepthSource.ARCORE_DEPTH),
                pinholeFallback,
            ),
            fallback = pinholeFallback,
        )

        assertEquals(DepthSource.ARCORE_DEPTH, best.source)
        assertEquals(2.1f, best.distanceMeters, 0.001f)
    }

    @Test
    fun `rejects low-confidence or NaN ARCore and falls back to ML or pinhole`() {
        val best = DepthFusion.selectBest(
            candidates = listOf(
                DepthEstimate(Float.NaN, 0.95f, DepthSource.ARCORE_DEPTH),
                DepthEstimate(1.9f, 0.40f, DepthSource.MONOCULAR_ML),
            ),
            fallback = pinholeFallback,
        )

        assertEquals(DepthSource.PINHOLE_GEOMETRY, best.source)
        assertEquals(2.8f, best.distanceMeters, 0.001f)
    }
}
