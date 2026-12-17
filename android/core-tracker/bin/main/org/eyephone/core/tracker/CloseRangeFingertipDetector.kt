package org.eyephone.core.tracker

/**
 * Pure-Kotlin, zero-allocation close-range fingertip detector for when a user's finger is
 * 3-6 cm from the camera (too close for MediaPipe's palm detector to see the full palm).
 *
 * Uses YCbCr skin chrominance + border-connected component analysis on a small 64x64 grid
 * to locate the pointing fingertip entering from the bottom or side edge of the frame.
 */
class CloseRangeFingertipDetector {
    private val mask = BooleanArray(GRID_COUNT)
    private val visited = BooleanArray(GRID_COUNT)
    private val queue = IntArray(GRID_COUNT)

    /**
     * Detects a close-range pointing fingertip from a [GRID_SIZE] x [GRID_SIZE] packed ARGB array.
     * Returns normalized [Point2D] in `[0f, 1f]` or `null` if no border-entering finger is present.
     */
    fun detect(argbGrid: IntArray): Point2D? {
        require(argbGrid.size == GRID_COUNT) { "Expected ${GRID_COUNT} ARGB pixels" }

        var skinCount = 0
        for (i in 0 until GRID_COUNT) {
            val px = argbGrid[i]
            val r = (px ushr 16) and 0xFF
            val g = (px ushr 8) and 0xFF
            val b = px and 0xFF
            val isSkin = isSkinPixel(r, g, b)
            mask[i] = isSkin
            visited[i] = false
            if (isSkin) skinCount++
        }

        // Ignore empty frames or frames completely flooded by warm lighting/wood.
        if (skinCount < MIN_BLOB_CELLS || skinCount > MAX_TOTAL_SKIN_CELLS) return null

        var bestArea = 0
        var bestTipX = 0f
        var bestTipY = 0f

        for (i in 0 until GRID_COUNT) {
            if (!mask[i] || visited[i]) continue
            var head = 0
            var tail = 0
            visited[i] = true
            queue[tail++] = i

            var touchesEntryEdge = false
            var minY = GRID_SIZE
            var topSumX = 0
            var topCount = 0

            while (head < tail) {
                val p = queue[head++]
                val x = p % GRID_SIZE
                val y = p / GRID_SIZE

                // Finger pointing at an appliance panel enters from bottom, left, or right edge.
                if (y >= GRID_SIZE - 2 || x <= 1 || x >= GRID_SIZE - 2) {
                    touchesEntryEdge = true
                }

                if (y < minY) {
                    minY = y
                }

                if (x > 0) {
                    val n = p - 1
                    if (mask[n] && !visited[n]) {
                        visited[n] = true
                        queue[tail++] = n
                    }
                }
                if (x < GRID_SIZE - 1) {
                    val n = p + 1
                    if (mask[n] && !visited[n]) {
                        visited[n] = true
                        queue[tail++] = n
                    }
                }
                if (y > 0) {
                    val n = p - GRID_SIZE
                    if (mask[n] && !visited[n]) {
                        visited[n] = true
                        queue[tail++] = n
                    }
                }
                if (y < GRID_SIZE - 1) {
                    val n = p + GRID_SIZE
                    if (mask[n] && !visited[n]) {
                        visited[n] = true
                        queue[tail++] = n
                    }
                }
            }

            if (!touchesEntryEdge) continue
            if (tail < MIN_BLOB_CELLS || tail > MAX_BLOB_CELLS) continue

            // Average the topmost 3 rows of the finger blob to get a stable fingertip apex.
            val apexLimitY = (minY + 2).coerceAtMost(GRID_SIZE - 1)
            for (k in 0 until tail) {
                val p = queue[k]
                val y = p / GRID_SIZE
                if (y <= apexLimitY) {
                    topSumX += p % GRID_SIZE
                    topCount++
                }
            }

            if (tail > bestArea && topCount > 0) {
                bestArea = tail
                bestTipX = (topSumX.toFloat() / topCount + 0.5f) / GRID_SIZE
                // Slightly inside the apex (0.5 cell below minY) matches the tactile pad of the fingertip.
                bestTipY = (minY + 1.0f) / GRID_SIZE
            }
        }

        return if (bestArea >= MIN_BLOB_CELLS) {
            Point2D(bestTipX.coerceIn(0f, 1f), bestTipY.coerceIn(0f, 1f))
        } else {
            null
        }
    }

    /**
     * Illumination-tolerant YCbCr skin-tone classifier covering light to deep skin tones.
     */
    private fun isSkinPixel(r: Int, g: Int, b: Int): Boolean {
        if (r < 45 || g < 25 || b < 15) return false
        if (r <= g || r <= b) return false
        val y = (0.299f * r + 0.587f * g + 0.114f * b)
        if (y < 40f || y > 245f) return false
        val cb = 128f - 0.168736f * r - 0.331264f * g + 0.5f * b
        val cr = 128f + 0.5f * r - 0.418688f * g - 0.081312f * b
        return cb in 77f..127f && cr in 133f..175f
    }

    companion object {
        const val GRID_SIZE = 64
        const val GRID_COUNT = GRID_SIZE * GRID_SIZE
        private const val MIN_BLOB_CELLS = 45 // ~1.1% of frame
        private const val MAX_BLOB_CELLS = 2_800 // ~68% of frame
        private const val MAX_TOTAL_SKIN_CELLS = 3_100 // ~75% of frame
    }
}
