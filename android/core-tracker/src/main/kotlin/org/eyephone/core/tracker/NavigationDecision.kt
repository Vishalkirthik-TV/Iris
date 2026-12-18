package org.eyephone.core.tracker

import kotlin.math.abs
import kotlin.math.roundToInt
import org.eyephone.core.tracker.RelativeDepth.Band
import org.eyephone.core.tracker.SurfaceRegions.Feature

/** Coarse three-sector horizontal direction used for conservative fusion cues. */
enum class HorizontalSector(val spokenLabel: String, val nominalBearing: Float) {
    LEFT("left", -0.7f),
    CENTER("ahead", 0f),
    RIGHT("right", 0.7f);

    companion object {
        fun fromBearing(bearing: Float): HorizontalSector = when {
            bearing < -0.35f -> LEFT
            bearing > 0.35f -> RIGHT
            else -> CENTER
        }

        fun fromPositionLabel(position: String): HorizontalSector = when (position) {
            "left" -> LEFT
            "right" -> RIGHT
            else -> CENTER
        }
    }
}

/** Timestamped numerical summary from relative inverse depth (never metric meters). */
data class DepthObservation(
    val capturedMs: Long,
    val valid: Boolean,
    val leftBand: Band,
    val centerBand: Band,
    val rightBand: Band,
    val leftScore: Int = 0,
    val centerScore: Int = 0,
    val rightScore: Int = 0,
)

/** Compact region evidence extracted from semantic segmentation. */
data class SurfaceRegionEvidence(
    val feature: Feature,
    val sector: HorizontalSector,
    val coveragePercent: Int,
    val spansCenter: Boolean,
)

/** Timestamped numerical summary from semantic scene segmentation. */
data class SurfaceObservation(
    val capturedMs: Long,
    val valid: Boolean,
    val regions: List<SurfaceRegionEvidence>,
)

/** Which perception path produced the active navigation decision. */
enum class DecisionSource {
    OBJECT_TRACKER,
    STRUCTURAL_HAZARD,
    UNKNOWN_OBSTACLE,
    LANDMARK,
    NONE,
}

/**
 * Single arbitrated guidance decision for a frame.
 *
 * [distanceMeters] is non-null ONLY for metric/pinhole object tracks; auxiliary relative depth
 * and segmentation cues never fabricate meter distances.
 */
data class NavigationDecision(
    val source: DecisionSource,
    val severity: HazardSeverity,
    val sector: HorizontalSector,
    val bearing: Float,
    val message: String,
    val reason: String,
    val shouldEmitAudio: Boolean,
    val shouldSpeak: Boolean,
    val distanceMeters: Float? = null,
)

/**
 * Deterministic, pure-Kotlin decision layer that fuses YOLO tracks, MiDaS relative depth,
 * and DeepLabV3 scene features without blocking the fast reflex loop.
 *
 * Safety invariants:
 * - Immediate YOLO collision cues always take Priority 1.
 * - Auxiliary models require freshness, distinct-frame persistence, and no rapid turn.
 * - Never claims "path clear", never invents meter distances from MiDaS, never issues turns.
 */
class NavigationDecisionEngine(
    private val maxAuxAgeMs: Long = 950L,
    private val stairsConfirmScans: Int = 2,
    private val unknownObstacleConfirmScans: Int = 3,
    private val landmarkConfirmScans: Int = 2,
    private val auxEarconCooldownMs: Long = 1_300L,
    private val auxSpeechCooldownMs: Long = 4_200L,
) {
    private var lastDepthCapturedMs: Long = Long.MIN_VALUE
    private var lastSurfaceCapturedMs: Long = Long.MIN_VALUE

    private var centerNearStreak: Int = 0
    private var stairsStreak: Int = 0
    private var lastStairsFeature: Feature? = null

    private var landmarkStreak: Int = 0
    private var lastLandmarkFeature: Feature? = null
    private var lastLandmarkSector: HorizontalSector? = null

    private var lastStairsEarconMs: Long = Long.MIN_VALUE / 4
    private var lastStairsSpeechMs: Long = Long.MIN_VALUE / 4
    private var lastUnknownEarconMs: Long = Long.MIN_VALUE / 4
    private var lastUnknownSpeechMs: Long = Long.MIN_VALUE / 4

    fun reset() {
        lastDepthCapturedMs = Long.MIN_VALUE
        lastSurfaceCapturedMs = Long.MIN_VALUE
        clearAuxStreaks()
        lastStairsEarconMs = Long.MIN_VALUE / 4
        lastStairsSpeechMs = Long.MIN_VALUE / 4
        lastUnknownEarconMs = Long.MIN_VALUE / 4
        lastUnknownSpeechMs = Long.MIN_VALUE / 4
    }

    fun evaluate(
        nowMs: Long,
        trackerUpdate: TrackerUpdate,
        depth: DepthObservation?,
        surface: SurfaceObservation?,
        isTurningRapidly: Boolean = false,
    ): NavigationDecision {
        // Priority 1: Confirmed immediate YOLO object hazard never waits for auxiliary models.
        val cue = trackerUpdate.primaryCue
        if (cue != null) {
            if (isTurningRapidly) clearAuxStreaks()
            val sector = HorizontalSector.fromBearing(cue.bearing)
            val roundedM = (cue.distanceMeters * 10f).roundToInt() / 10f
            val matchedHazard = trackerUpdate.hazards.firstOrNull { it.trackId == cue.trackId }
            val message = if (cue.label.equals("person", ignoreCase = true) && matchedHazard != null) {
                val posture = PersonPostureEstimator.estimate(matchedHazard.box, matchedHazard.closingSpeedMps)
                PersonPostureEstimator.formatMessage(posture, sector)
            } else {
                "${capitalize(cue.label)} ${sector.spokenLabel}"
            }
            return NavigationDecision(
                source = DecisionSource.OBJECT_TRACKER,
                severity = cue.severity,
                sector = sector,
                bearing = cue.bearing,
                message = message,
                reason = "YOLO ${cue.severity.name.lowercase()} (${roundedM}m)",
                shouldEmitAudio = true,
                shouldSpeak = cue.shouldSpeak,
                distanceMeters = cue.distanceMeters,
            )
        }

        // Turn guard: discard short-term auxiliary memory during rapid camera pans/turns.
        if (isTurningRapidly) {
            clearAuxStreaks()
            return NavigationDecision(
                source = DecisionSource.NONE,
                severity = HazardSeverity.INFO,
                sector = HorizontalSector.CENTER,
                bearing = 0f,
                message = "No active hazard",
                reason = "Withheld: turning rapidly",
                shouldEmitAudio = false,
                shouldSpeak = false,
            )
        }

        val depthAgeMs = if (depth != null) nowMs - depth.capturedMs else Long.MAX_VALUE
        val surfaceAgeMs = if (surface != null) nowMs - surface.capturedMs else Long.MAX_VALUE
        val depthFresh = depth != null && depth.valid && depthAgeMs in 0..maxAuxAgeMs
        val surfaceFresh = surface != null && surface.valid && surfaceAgeMs in 0..maxAuxAgeMs

        updateDepthPersistence(depth, depthFresh)
        val stairsRegion = findStructuralHazard(surface, surfaceFresh)
        val landmarkRegion = findLandmark(surface, surfaceFresh)
        updateSurfacePersistence(surface, surfaceFresh, stairsRegion, landmarkRegion)

        // Never talk over an active CRITICAL or URGENT tracked object even during its cooldown.
        val focus = trackerUpdate.focus
        if (focus != null && focus.severity >= HazardSeverity.URGENT) {
            val sector = HorizontalSector.fromBearing(focus.bearing)
            val roundedM = (focus.distanceMeters * 10f).roundToInt() / 10f
            return NavigationDecision(
                source = DecisionSource.OBJECT_TRACKER,
                severity = focus.severity,
                sector = sector,
                bearing = focus.bearing,
                message = "${capitalize(focus.label)} ${sector.spokenLabel}",
                reason = "YOLO ${focus.severity.name.lowercase()} active (${roundedM}m, cooldown)",
                shouldEmitAudio = false,
                shouldSpeak = false,
                distanceMeters = focus.distanceMeters,
            )
        }

        // Priority 2: Persistent structural safety hazard (stairs / escalator).
        if (stairsRegion != null && stairsStreak >= stairsConfirmScans) {
            val sector = if (stairsRegion.spansCenter) HorizontalSector.CENTER else stairsRegion.sector
            val name = if (stairsRegion.feature == Feature.ESCALATOR) "escalator" else "stairs"
            val emitEarcon = nowMs - lastStairsEarconMs >= auxEarconCooldownMs
            val emitSpeech = emitEarcon && nowMs - lastStairsSpeechMs >= auxSpeechCooldownMs
            if (emitEarcon) lastStairsEarconMs = nowMs
            if (emitSpeech) lastStairsSpeechMs = nowMs
            return NavigationDecision(
                source = DecisionSource.STRUCTURAL_HAZARD,
                severity = HazardSeverity.URGENT,
                sector = sector,
                bearing = sector.nominalBearing,
                message = "Possible $name ${sector.spokenLabel}",
                reason = "${stairsRegion.feature.title} persisted $stairsStreak scans (${stairsRegion.coveragePercent}% area)",
                shouldEmitAudio = emitEarcon,
                shouldSpeak = emitSpeech,
                distanceMeters = null,
            )
        }

        // Priority 3: Persistent unknown close obstacle in center corridor (MiDaS + optional surface label).
        val yoloCoversCenter = focus != null && abs(focus.bearing) <= 0.45f
        if (!yoloCoversCenter && depthFresh && centerNearStreak >= unknownObstacleConfirmScans) {
            val obstacleSurface = findCenterObstacleSurface(surface, surfaceFresh)
            val label = when (obstacleSurface?.feature) {
                Feature.WALL -> "Possible wall ahead"
                Feature.POLE -> "Possible pole ahead"
                Feature.COLUMN -> "Possible column ahead"
                Feature.FENCE -> "Possible fence ahead"
                Feature.DOOR -> "Possible door ahead"
                else -> "Obstacle ahead"
            }
            val reason = if (obstacleSurface != null) {
                "Depth center nearer $centerNearStreak updates + ${obstacleSurface.feature.title.lowercase()}"
            } else {
                "Depth center nearer $centerNearStreak updates (unlabeled)"
            }
            val emitEarcon = nowMs - lastUnknownEarconMs >= auxEarconCooldownMs
            val emitSpeech = emitEarcon && nowMs - lastUnknownSpeechMs >= auxSpeechCooldownMs
            if (emitEarcon) lastUnknownEarconMs = nowMs
            if (emitSpeech) lastUnknownSpeechMs = nowMs
            return NavigationDecision(
                source = DecisionSource.UNKNOWN_OBSTACLE,
                severity = HazardSeverity.CAUTION,
                sector = HorizontalSector.CENTER,
                bearing = 0f,
                message = label,
                reason = reason,
                shouldEmitAudio = emitEarcon,
                shouldSpeak = emitSpeech,
                distanceMeters = null,
            )
        }

        // Priority 4: Orientation landmarks (diagnostic/visual only by default to prevent chatter).
        if (landmarkRegion != null && landmarkStreak >= landmarkConfirmScans) {
            val sector = landmarkRegion.sector
            val label = when (landmarkRegion.feature) {
                Feature.DOOR -> "Possible doorway ${sector.spokenLabel}"
                Feature.RAIL -> "Railing ${sector.spokenLabel}"
                Feature.SIDEWALK -> "Sidewalk ${sector.spokenLabel}"
                else -> "${landmarkRegion.feature.title} ${sector.spokenLabel}"
            }
            return NavigationDecision(
                source = DecisionSource.LANDMARK,
                severity = HazardSeverity.INFO,
                sector = sector,
                bearing = sector.nominalBearing,
                message = label,
                reason = "Landmark persisted $landmarkStreak scans (silent)",
                shouldEmitAudio = false,
                shouldSpeak = false,
                distanceMeters = null,
            )
        }

        // Diagnostic explanation of why no fused cue was emitted.
        val diagnostic = when {
            stairsRegion != null -> "Waiting for confirmation (stairs $stairsStreak/$stairsConfirmScans)"
            depthFresh && centerNearStreak > 0 && !yoloCoversCenter ->
                "Waiting for confirmation (depth near $centerNearStreak/$unknownObstacleConfirmScans)"
            depth != null && !depth.valid -> "Depth uncertain (low texture or contrast)"
            depth != null && depthAgeMs > maxAuxAgeMs -> "Depth stale (${depthAgeMs}ms)"
            surface != null && surfaceAgeMs > maxAuxAgeMs -> "Surface scan stale (${surfaceAgeMs}ms)"
            else -> "No active hazard"
        }
        return NavigationDecision(
            source = DecisionSource.NONE,
            severity = HazardSeverity.INFO,
            sector = HorizontalSector.CENTER,
            bearing = 0f,
            message = "No active hazard",
            reason = diagnostic,
            shouldEmitAudio = false,
            shouldSpeak = false,
        )
    }

    private fun updateDepthPersistence(depth: DepthObservation?, depthFresh: Boolean) {
        if (!depthFresh || depth == null) {
            centerNearStreak = 0
            return
        }
        if (depth.capturedMs == lastDepthCapturedMs) return
        lastDepthCapturedMs = depth.capturedMs
        centerNearStreak = if (depth.centerBand == Band.NEARER) {
            (centerNearStreak + 1).coerceAtMost(10)
        } else {
            0
        }
    }

    private fun updateSurfacePersistence(
        surface: SurfaceObservation?,
        surfaceFresh: Boolean,
        stairs: SurfaceRegionEvidence?,
        landmark: SurfaceRegionEvidence?,
    ) {
        if (!surfaceFresh || surface == null) {
            stairsStreak = 0
            lastStairsFeature = null
            landmarkStreak = 0
            lastLandmarkFeature = null
            lastLandmarkSector = null
            return
        }
        if (surface.capturedMs == lastSurfaceCapturedMs) return
        lastSurfaceCapturedMs = surface.capturedMs

        if (stairs != null) {
            stairsStreak = if (lastStairsFeature == stairs.feature) {
                (stairsStreak + 1).coerceAtMost(10)
            } else {
                1
            }
            lastStairsFeature = stairs.feature
        } else {
            stairsStreak = 0
            lastStairsFeature = null
        }

        if (landmark != null) {
            landmarkStreak = if (lastLandmarkFeature == landmark.feature && lastLandmarkSector == landmark.sector) {
                (landmarkStreak + 1).coerceAtMost(10)
            } else {
                1
            }
            lastLandmarkFeature = landmark.feature
            lastLandmarkSector = landmark.sector
        } else {
            landmarkStreak = 0
            lastLandmarkFeature = null
            lastLandmarkSector = null
        }
    }

    private fun findStructuralHazard(
        surface: SurfaceObservation?,
        surfaceFresh: Boolean,
    ): SurfaceRegionEvidence? {
        if (!surfaceFresh || surface == null) return null
        var best: SurfaceRegionEvidence? = null
        for (i in surface.regions.indices) {
            val r = surface.regions[i]
            if (r.coveragePercent < 2) continue
            if (r.feature != Feature.STAIRS && r.feature != Feature.ESCALATOR) continue
            if (best == null || (r.spansCenter && !best.spansCenter) || r.coveragePercent > best.coveragePercent) {
                best = r
            }
        }
        return best
    }

    private fun findCenterObstacleSurface(
        surface: SurfaceObservation?,
        surfaceFresh: Boolean,
    ): SurfaceRegionEvidence? {
        if (!surfaceFresh || surface == null) return null
        var best: SurfaceRegionEvidence? = null
        for (i in surface.regions.indices) {
            val r = surface.regions[i]
            if (!r.spansCenter && r.sector != HorizontalSector.CENTER) continue
            val isObstacleSurface = when (r.feature) {
                Feature.WALL, Feature.POLE, Feature.COLUMN, Feature.FENCE, Feature.DOOR -> true
                else -> false
            }
            if (!isObstacleSurface) continue
            if (best == null || r.coveragePercent > best.coveragePercent) {
                best = r
            }
        }
        return best
    }

    private fun findLandmark(
        surface: SurfaceObservation?,
        surfaceFresh: Boolean,
    ): SurfaceRegionEvidence? {
        if (!surfaceFresh || surface == null) return null
        var best: SurfaceRegionEvidence? = null
        for (i in surface.regions.indices) {
            val r = surface.regions[i]
            if (r.coveragePercent < 2) continue
            val priority = landmarkPriority(r.feature)
            if (priority == 0) continue
            if (best == null || priority > landmarkPriority(best.feature) ||
                (priority == landmarkPriority(best.feature) && r.coveragePercent > best.coveragePercent)
            ) {
                best = r
            }
        }
        return best
    }

    private fun landmarkPriority(feature: Feature): Int = when (feature) {
        Feature.DOOR -> 3
        Feature.RAIL -> 2
        Feature.SIDEWALK -> 1
        else -> 0
    }

    private fun clearAuxStreaks() {
        centerNearStreak = 0
        stairsStreak = 0
        lastStairsFeature = null
        landmarkStreak = 0
        lastLandmarkFeature = null
        lastLandmarkSector = null
    }

    private fun capitalize(text: String): String {
        if (text.isEmpty()) return text
        val first = text[0]
        return if (first in 'a'..'z') first.uppercaseChar() + text.substring(1) else text
    }
}
