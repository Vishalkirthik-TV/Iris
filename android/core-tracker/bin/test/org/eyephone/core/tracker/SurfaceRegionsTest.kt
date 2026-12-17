package org.eyephone.core.tracker

import org.eyephone.core.tracker.SurfaceRegions.Feature
import org.junit.Assert.*
import org.junit.Test

class SurfaceRegionsTest {
    private val regions = SurfaceRegions()
    private val map = FloatArray(SurfaceRegions.COUNT * 2)

    private fun fill(x: Int, label: Int, confidence: Float = 0.8f) {
        for (y in 10..19) for (col in x until x + 8) {
            val i = (y * SurfaceRegions.SIDE + col) * 2
            map[i] = label.toFloat()
            map[i + 1] = confidence
        }
    }

    @Test fun mapsOneBasedADEClassesAndStairVariants() {
        for (stairs in listOf(54, 60, 122)) {
            fill(0, 1)
            fill(30, stairs)
            fill(SurfaceRegions.SIDE - 8, 15)
            regions.analyze(map)
            assertEquals("left", regions.position(Feature.WALL))
            assertEquals("center", regions.position(Feature.STAIRS))
            assertEquals("right", regions.position(Feature.DOOR))
        }
    }

    @Test fun clearsOldRegionsAndRejectsNoiseAndInvalidScores() {
        fill(10, 54)
        regions.analyze(map)
        assertTrue(regions.seen(Feature.STAIRS))
        fill(10, 54, 0.3f)
        fill(22, 15, Float.NaN)
        fill(32, 200)
        for (i in 0 until 600 step 2) {
            map[2 * i] = 1f
            map[2 * i + 1] = 0.95f
        }
        regions.analyze(map)
        assertTrue(Feature.entries.none { regions.seen(it) })
    }
}
