package org.eyephone.core.tracker

/** Interpret one-based ADE20K IDs. Region size is image coverage, never distance. */
class SurfaceRegions {
    enum class Feature(val title: String, val color: Int) {
        STAIRS("Stairs", 0xFFFFB348.toInt()),
        ESCALATOR("Escalator", 0xFFFF8475.toInt()),
        DOOR("Door", 0xFF48CEBC.toInt()),
        RAIL("Railing", 0xFFE49BF4.toInt()),
        COLUMN("Column", 0xFFDECF78.toInt()),
        POLE("Pole", 0xFFACBEF9.toInt()),
        FENCE("Fence", 0xFFE59170.toInt()),
        WALL("Wall", 0xFF79AAFF.toInt()),
        WINDOW("Window", 0xFFB2EAFF.toInt()),
        SIDEWALK("Sidewalk", 0xFFD8BE95.toInt()),
        PATH("Path", 0xFFCCA1FF.toInt()),
        ROAD("Road", 0xFF9BA5BC.toInt()),
        FLOOR("Floor", 0xFFAEBDA8.toInt()),
        BUILDING("Building", 0xFFA3A0E6.toInt()),
    }

    private val classes = IntArray(COUNT)
    private val queue = IntArray(COUNT)
    private val areas = IntArray(Feature.entries.size)
    private val centers = IntArray(areas.size)
    private val minXs = IntArray(areas.size)
    private val maxXs = IntArray(areas.size)
    val pixels = IntArray(COUNT)

    private fun feature(id: Int) = when (id) {
        1 -> Feature.WALL
        2 -> Feature.BUILDING
        4 -> Feature.FLOOR
        7 -> Feature.ROAD
        9 -> Feature.WINDOW
        12 -> Feature.SIDEWALK
        15 -> Feature.DOOR
        33 -> Feature.FENCE
        39, 96 -> Feature.RAIL
        43 -> Feature.COLUMN
        53 -> Feature.PATH
        54, 60, 122 -> Feature.STAIRS
        94 -> Feature.POLE
        97 -> Feature.ESCALATOR
        else -> null
    }

    fun analyze(pairs: FloatArray) {
        require(pairs.size == COUNT * 2)
        pixels.fill(0xFF172231.toInt())
        areas.fill(0)
        minXs.fill(SIDE)
        maxXs.fill(-1)
        for (i in classes.indices) {
            val id = pairs[i * 2]
            val score = pairs[i * 2 + 1]
            classes[i] = if (score in 0.5f..1f && id == id.toInt().toFloat()) {
                feature(id.toInt())?.ordinal ?: -1
            } else -1
        }
        for (i in classes.indices) if (classes[i] >= 0) visit(i, classes[i])
    }

    private fun enqueue(index: Int, kind: Int, tail: Int): Int {
        if (classes[index] != kind) return tail
        classes[index] = -1
        queue[tail] = index
        return tail + 1
    }

    private fun visit(start: Int, kind: Int) {
        var tail = enqueue(start, kind, 0)
        var head = 0
        var sum = 0
        var minX = SIDE
        var maxX = -1
        while (head < tail) {
            val p = queue[head++]
            val x = p % SIDE
            sum += x
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (x > 0) tail = enqueue(p - 1, kind, tail)
            if (x < SIDE - 1) tail = enqueue(p + 1, kind, tail)
            if (p >= SIDE) tail = enqueue(p - SIDE, kind, tail)
            if (p < COUNT - SIDE) tail = enqueue(p + SIDE, kind, tail)
        }
        if (tail * 100 < COUNT) return
        if (tail > areas[kind]) {
            areas[kind] = tail
            centers[kind] = sum / tail
            minXs[kind] = minX
            maxXs[kind] = maxX
        }
        val color = Feature.entries[kind].color
        for (i in 0 until tail) pixels[queue[i]] = color
    }

    fun seen(f: Feature) = areas[f.ordinal] > 0

    fun coveragePercent(f: Feature): Int = (areas[f.ordinal] * 100) / COUNT

    fun spansCenter(f: Feature): Boolean {
        if (!seen(f)) return false
        val centerStart = SIDE / 3
        val centerEnd = (SIDE * 2 / 3) - 1
        return minXs[f.ordinal] <= centerEnd && maxXs[f.ordinal] >= centerStart
    }

    fun position(f: Feature): String = when {
        !seen(f) -> "unknown"
        centers[f.ordinal] < SIDE / 3 -> "left"
        centers[f.ordinal] >= SIDE * 2 / 3 -> "right"
        else -> "center"
    }

    companion object {
        const val SIDE = 57
        const val COUNT = SIDE * SIDE
    }
}
