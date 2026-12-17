package org.eyephone.core.perception

import org.eyephone.core.tracker.DepthEstimate
import org.eyephone.core.tracker.DepthSource
import org.eyephone.core.tracker.NormalizedBox
import org.eyephone.core.tracker.PinholeDepthEstimator

/**
 * Progressive distance estimator abstraction (DEC-004).
 */
interface DepthProvider {
    val tier: DepthSource

    fun estimate(
        box: NormalizedBox,
        label: String,
        pitchRad: Float,
        verticalFovRad: Float,
    ): DepthEstimate
}

/**
 * Guaranteed CPU-only (<0.1 ms) baseline depth provider backed by [PinholeDepthEstimator].
 */
class PinholeDepthProvider : DepthProvider {
    override val tier: DepthSource = DepthSource.PINHOLE_GEOMETRY

    override fun estimate(
        box: NormalizedBox,
        label: String,
        pitchRad: Float,
        verticalFovRad: Float,
    ): DepthEstimate {
        return PinholeDepthEstimator.estimate(
            box = box,
            label = label,
            pitchRad = pitchRad,
            verticalFovRad = verticalFovRad,
        )
    }
}

/**
 * Selects the highest-tier working depth provider available on the current device.
 * Milestone 2 plugs ARCore Depth API and Depth Anything V2 Metric into this selector.
 */
object ProgressiveDepthSelector {
    fun selectDefault(): DepthProvider = PinholeDepthProvider()
}
