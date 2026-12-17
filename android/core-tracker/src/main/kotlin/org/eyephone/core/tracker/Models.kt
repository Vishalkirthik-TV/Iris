package org.eyephone.core.tracker

import kotlin.math.max
import kotlin.math.min

/**
 * Axis-aligned bounding box in normalized image coordinates `[0f, 1f]`.
 */
data class NormalizedBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = max(0f, right - left)
    val height: Float get() = max(0f, bottom - top)
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
    val area: Float get() = width * height

    /** Computes Intersection-over-Union with [other] in `[0f, 1f]`. */
    fun iou(other: NormalizedBox): Float {
        val interLeft = max(left, other.left)
        val interTop = max(top, other.top)
        val interRight = min(right, other.right)
        val interBottom = min(bottom, other.bottom)
        val interW = max(0f, interRight - interLeft)
        val interH = max(0f, interBottom - interTop)
        val interArea = interW * interH
        if (interArea <= 0f) return 0f
        val unionArea = area + other.area - interArea
        return if (unionArea > 1e-6f) interArea / unionArea else 0f
    }
}

/**
 * Raw detector output prior to depth fusion and temporal tracking.
 */
data class RawDetection(
    val label: String,
    val confidence: Float,
    val box: NormalizedBox,
)

/**
 * Ordered depth-sensing tiers from highest hardware precision to CPU baseline.
 */
enum class DepthSource {
    ARCORE_DEPTH,
    MONOCULAR_ML,
    PINHOLE_GEOMETRY,
}

/**
 * Estimated distance to an obstacle in meters.
 */
data class DepthEstimate(
    val distanceMeters: Float,
    val confidence: Float,
    val source: DepthSource,
)

/**
 * Escalation levels used to drive spatial earcons, haptics, and critical speech.
 */
enum class HazardSeverity {
    INFO,
    CAUTION,
    URGENT,
    CRITICAL,
}

/**
 * Temporally smoothed obstacle state maintained by [HazardTracker].
 */
data class TrackedHazard(
    val trackId: Int,
    val label: String,
    val box: NormalizedBox,
    val distanceMeters: Float,
    /** Horizontal bearing in `[-1f, +1f]` where `-1` is far left and `+1` is far right. */
    val bearing: Float,
    /** Positive when the obstacle is approaching the user (m/s). */
    val closingSpeedMps: Float,
    val timeToCollisionSec: Float?,
    val severity: HazardSeverity,
    val depthSource: DepthSource,
    val isHeadHeightHazard: Boolean,
    val isDropOffHazard: Boolean,
)

/**
 * Immediate audio/haptic cue emitted by [HazardTracker] after cooldown filtering.
 */
data class SpatialCue(
    val trackId: Int,
    val label: String,
    val distanceMeters: Float,
    val bearing: Float,
    val severity: HazardSeverity,
    val shouldSpeak: Boolean,
)

/**
 * Result of a single tracker update tick.
 */
data class TrackerUpdate(
    val hazards: List<TrackedHazard>,
    val primaryCue: SpatialCue?,
    val focus: TrackedHazard? = null,
)
