package org.eyephone.core.tracker

import org.junit.Assert.*
import org.junit.Test

class RelativeDepthTest {
    private val depth = RelativeDepth()

    @Test fun comparesSectorsWithoutMeters() {
        val raw = FloatArray(128 * 128) { (it % 128).toFloat() }
        assertTrue(depth.analyze(raw))
        assertArrayEquals(arrayOf(RelativeDepth.Band.FARTHER, RelativeDepth.Band.MIDDLE,
            RelativeDepth.Band.NEARER), depth.bands)
        val previous = depth.levels.copyOf()
        assertTrue(depth.analyze(FloatArray(raw.size) { raw[it] * 2 }))
        assertArrayEquals(previous, depth.levels)
    }

    @Test fun narrowFeaturesSurviveTileAveraging() {
        val raw = FloatArray(128 * 128) { (it % 128).toFloat() }
        raw[64] = 200f
        assertTrue(depth.analyze(raw))
        assertNotEquals(depth.pixels[64], depth.pixels[65])
        assertFalse(depth.analyze(FloatArray(raw.size)))
        assertTrue(depth.pixels.all { it == 0 })
    }

    @Test fun rejectsFlatNoisyAndInvalidMapsAndClearsPreviousReading() {
        assertTrue(depth.analyze(FloatArray(128 * 128) { it.toFloat() }))
        val flat = FloatArray(128 * 128) { 100f + it % 2 }
        flat[100] = 5000f
        assertFalse(depth.analyze(flat))
        assertTrue(depth.bands.all { it == RelativeDepth.Band.UNCERTAIN })
        assertTrue(depth.levels.all { it == 0 })
        for (bad in listOf(Float.NaN, Float.POSITIVE_INFINITY, -1f)) {
            flat[100] = bad
            assertFalse(depth.analyze(flat))
        }
    }
}
