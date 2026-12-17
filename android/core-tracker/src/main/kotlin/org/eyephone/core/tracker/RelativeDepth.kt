package org.eyephone.core.tracker

/** Relative inverse depth only. No conversion to meters or classification of free space. */
class RelativeDepth {
    enum class Band { NEARER, MIDDLE, FARTHER, UNCERTAIN }

    private val cells = FloatArray(SIDE * SIDE)
    private val sorted = FloatArray(cells.size)
    private val samples = FloatArray(8 * 6)
    val levels = IntArray(cells.size)
    val pixels = IntArray(INPUT * INPUT)
    val bands = Array(3) { Band.UNCERTAIN }
    val sectorMedians = IntArray(3)

    /** Scale the full map using tile averages and compare the middle half of each sector. */
    fun analyze(raw: FloatArray): Boolean {
        require(raw.size == pixels.size)
        pixels.fill(0)
        levels.fill(0)
        bands.fill(Band.UNCERTAIN)
        sectorMedians.fill(0)
        cells.fill(0f)
        for (i in raw.indices) {
            val v = raw[i]
            if (!v.isFinite() || v < 0f) return false
            cells[(i / (INPUT * TILE)) * SIDE + (i % INPUT) / TILE] += v / (TILE * TILE)
        }
        cells.copyInto(sorted)
        sorted.sort()
        val low = sorted[12]
        val high = sorted[243]
        val range = high - low
        if (!range.isFinite() || range <= high * 0.15f) return false
        for (i in raw.indices) {
            val index = ((raw[i] - low) * 255f / range).toInt().coerceIn(0, 255)
            pixels[i] = palette[index]
        }
        for (i in cells.indices) {
            levels[i] = (((cells[i] - low) / range).coerceIn(0f, 1f) * 100).toInt()
        }
        for (sector in bands.indices) {
            var n = 0
            for (y in 4..11) {
                for (x in sector * SIDE / 3 until (sector + 1) * SIDE / 3) {
                    samples[n++] = levels[y * SIDE + x].toFloat()
                }
            }
            java.util.Arrays.sort(samples, 0, n)
            val median = samples[n / 2].toInt()
            sectorMedians[sector] = median
            bands[sector] = when {
                median >= 65 -> Band.NEARER
                median <= 35 -> Band.FARTHER
                else -> Band.MIDDLE
            }
        }
        return true
    }

    companion object {
        const val INPUT = 128
        private const val SIDE = 16
        private const val TILE = INPUT / SIDE
        private val palette = IntArray(256) { i ->
            val red = 30 + i * 225 / 255
            val green = 82 + i * 99 / 255
            val blue = 184 - i * 153 / 255
            (255 shl 24) or (red shl 16) or (green shl 8) or blue
        }
    }
}
