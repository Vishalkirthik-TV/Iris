package org.eyephone.core.telemetry

import kotlin.math.ceil

/**
 * Snapshot of pipeline latency and throughput metrics.
 */
data class LatencySnapshot(
    val sampleCount: Int,
    val p50Ms: Float,
    val p95Ms: Float,
    val maxMs: Float,
    val fps: Float,
)

/**
 * Fixed-capacity ring buffer computing p50/p95/max inference latency and rolling FPS
 * with zero allocations on [record].
 */
class LatencyStats(capacity: Int = 60) {
    init {
        require(capacity >= 4) { "capacity must be >= 4" }
    }

    private val durationsMs = FloatArray(capacity)
    private val frameIntervalsMs = FloatArray(capacity)
    private val scratch = FloatArray(capacity)

    private var writeIdx = 0
    private var count = 0
    private var lastTimestampMs = -1L

    /** Records a frame latency sample in milliseconds along with monotonic [timestampMs]. */
    fun record(durationMs: Float, timestampMs: Long) {
        val safeDuration = durationMs.takeIf { it.isFinite() && it >= 0f } ?: 0f
        durationsMs[writeIdx] = safeDuration
        frameIntervalsMs[writeIdx] = if (lastTimestampMs >= 0L && timestampMs > lastTimestampMs) {
            (timestampMs - lastTimestampMs).toFloat()
        } else {
            0f
        }
        lastTimestampMs = timestampMs
        writeIdx = (writeIdx + 1) % durationsMs.size
        if (count < durationsMs.size) count++
    }

    /** Computes a [LatencySnapshot] from recorded samples. */
    fun snapshot(): LatencySnapshot {
        if (count == 0) return LatencySnapshot(0, 0f, 0f, 0f, 0f)

        for (i in 0 until count) {
            scratch[i] = durationsMs[i]
        }
        scratch.sort(0, count)

        val p50 = percentileSorted(scratch, count, 0.50f)
        val p95 = percentileSorted(scratch, count, 0.95f)
        val maxVal = scratch[count - 1]

        var intervalSum = 0f
        var intervalCount = 0
        for (i in 0 until count) {
            val dt = frameIntervalsMs[i]
            if (dt > 0f) {
                intervalSum += dt
                intervalCount++
            }
        }
        val fps = if (intervalCount > 0 && intervalSum > 0f) {
            (1000f * intervalCount) / intervalSum
        } else {
            0f
        }

        return LatencySnapshot(
            sampleCount = count,
            p50Ms = p50,
            p95Ms = p95,
            maxMs = maxVal,
            fps = fps,
        )
    }

    /** Clears all recorded metrics. */
    fun reset() {
        writeIdx = 0
        count = 0
        lastTimestampMs = -1L
    }

    private fun percentileSorted(sorted: FloatArray, len: Int, q: Float): Float {
        val rank = ceil(q * len).toInt().coerceIn(1, len)
        return sorted[rank - 1]
    }
}
