package org.eyephone.core.tracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CloseRangeFingertipDetectorTest {
    @Test
    fun `detects close-range finger entering from bottom edge and locates fingertip apex`() {
        val detector = CloseRangeFingertipDetector()
        val grid = IntArray(CloseRangeFingertipDetector.GRID_COUNT) { 0xFF18202C.toInt() }
        val skinColor = 0xFFD29B7B.toInt()

        // Draw a vertical finger entering from bottom (y = 20..63, x = 28..36)
        for (y in 20 until 64) {
            for (x in 28..36) {
                grid[y * 64 + x] = skinColor
            }
        }

        val tip = detector.detect(grid)
        assertNotNull(tip)
        assertEquals(32.5f / 64f, tip!!.x, 0.03f)
        assertEquals(21f / 64f, tip.y, 0.03f)
    }

    @Test
    fun `ignores isolated warm patch in center that does not enter from frame edge`() {
        val detector = CloseRangeFingertipDetector()
        val grid = IntArray(CloseRangeFingertipDetector.GRID_COUNT) { 0xFF18202C.toInt() }
        val skinColor = 0xFFD29B7B.toInt()

        // Floating skin-colored sticker in the middle (not touching any edge)
        for (y in 20..35) {
            for (x in 20..35) {
                grid[y * 64 + x] = skinColor
            }
        }

        assertNull(detector.detect(grid))
    }
}
