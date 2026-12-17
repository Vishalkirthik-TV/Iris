package org.eyephone.core.tracker

/**
 * Selects the highest-reliability valid depth estimate across progressive sensor tiers:
 * ARCore Depth -> Monocular ML Depth -> Pinhole Geometry.
 */
object DepthFusion {
    private const val MIN_ARCORE_CONFIDENCE = 0.70f
    private const val MIN_ML_CONFIDENCE = 0.55f
    private const val MIN_VALID_DISTANCE_M = 0.15f
    private const val MAX_VALID_DISTANCE_M = 25.0f

    /**
     * Picks the best valid depth candidate from [candidates], falling back to [fallback].
     */
    fun selectBest(
        candidates: List<DepthEstimate>,
        fallback: DepthEstimate,
    ): DepthEstimate {
        var bestArCore: DepthEstimate? = null
        var bestMl: DepthEstimate? = null
        var bestPinhole: DepthEstimate? = null

        for (i in candidates.indices) {
            val c = candidates[i]
            if (!isValid(c)) continue
            when (c.source) {
                DepthSource.ARCORE_DEPTH -> {
                    if (c.confidence >= MIN_ARCORE_CONFIDENCE &&
                        (bestArCore == null || c.confidence > bestArCore.confidence)
                    ) {
                        bestArCore = c
                    }
                }
                DepthSource.MONOCULAR_ML -> {
                    if (c.confidence >= MIN_ML_CONFIDENCE &&
                        (bestMl == null || c.confidence > bestMl.confidence)
                    ) {
                        bestMl = c
                    }
                }
                DepthSource.PINHOLE_GEOMETRY -> {
                    if (bestPinhole == null || c.confidence > bestPinhole.confidence) {
                        bestPinhole = c
                    }
                }
            }
        }

        return bestArCore ?: bestMl ?: bestPinhole ?: fallback
    }

    private fun isValid(estimate: DepthEstimate): Boolean {
        return estimate.distanceMeters.isFinite() &&
            estimate.confidence.isFinite() &&
            estimate.distanceMeters in MIN_VALID_DISTANCE_M..MAX_VALID_DISTANCE_M &&
            estimate.confidence > 0f
    }
}
