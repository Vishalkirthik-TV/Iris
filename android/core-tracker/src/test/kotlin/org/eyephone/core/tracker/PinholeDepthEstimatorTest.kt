package org.eyephone.core.tracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinholeDepthEstimatorTest {
    @Test
    fun `distance scales inversely with bounding box height`() {
        val nearBox = NormalizedBox(0.3f, 0.1f, 0.7f, 0.9f) // height = 0.8
        val farBox = NormalizedBox(0.4f, 0.3f, 0.6f, 0.7f)  // height = 0.4

        val near = PinholeDepthEstimator.estimate(nearBox, "person")
        val far = PinholeDepthEstimator.estimate(farBox, "person")

        assertEquals(DepthSource.PINHOLE_GEOMETRY, near.source)
        assertTrue("Expected far ($far) > near ($near)", far.distanceMeters > near.distanceMeters * 1.7f)
    }

    @Test
    fun `handles degenerate or NaN inputs safely without Infinity or NaN`() {
        val tinyBox = NormalizedBox(0.5f, 0.5f, 0.5f, 0.5f)
        val result = PinholeDepthEstimator.estimate(
            box = tinyBox,
            label = "",
            pitchRad = Float.NaN,
            verticalFovRad = Float.NaN,
        )

        assertTrue(result.distanceMeters.isFinite())
        assertTrue(result.distanceMeters in 0.3f..15.0f)
    }
}
