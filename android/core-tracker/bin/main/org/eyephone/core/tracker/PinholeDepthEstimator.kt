package org.eyephone.core.tracker

import kotlin.math.cos
import kotlin.math.tan

/**
 * Tier 3 guaranteed CPU-only (<0.1 ms) distance estimator using calibrated pinhole geometry
 * and IMU pitch compensation.
 */
object PinholeDepthEstimator {
    private const val DEFAULT_VERTICAL_FOV_RAD = 0.9075712f // ~52 degrees
    private const val MIN_BOX_HEIGHT = 0.02f
    private const val MIN_DISTANCE_M = 0.3f
    private const val MAX_DISTANCE_M = 15.0f

    /**
     * Estimates distance in meters from [box] normalized height, [label] typical height,
     * camera [verticalFovRad], and phone [pitchRad].
     */
    fun estimate(
        box: NormalizedBox,
        label: String,
        pitchRad: Float = 0f,
        verticalFovRad: Float = DEFAULT_VERTICAL_FOV_RAD,
    ): DepthEstimate {
        val spec = HazardCatalog.lookup(label)
        val safeFov = verticalFovRad.takeIf { it.isFinite() && it in 0.3f..2.2f }
            ?: DEFAULT_VERTICAL_FOV_RAD
        val safeBoxHeight = box.height.takeIf { it.isFinite() && it >= MIN_BOX_HEIGHT }
            ?: MIN_BOX_HEIGHT

        val focalNorm = 0.5f / tan(safeFov * 0.5f)
        val rawDistance = (spec.typicalHeightMeters * focalNorm) / safeBoxHeight

        // Mild pitch compensation so slight chest-mount tilt doesn't distort vertical height.
        val safePitch = pitchRad.takeIf { it.isFinite() }?.coerceIn(-0.9f, 0.9f) ?: 0f
        val pitchScale = cos(safePitch).coerceIn(0.65f, 1.0f)
        val distanceMeters = (rawDistance * pitchScale).coerceIn(MIN_DISTANCE_M, MAX_DISTANCE_M)

        return DepthEstimate(
            distanceMeters = distanceMeters,
            confidence = 0.45f,
            source = DepthSource.PINHOLE_GEOMETRY,
        )
    }
}
