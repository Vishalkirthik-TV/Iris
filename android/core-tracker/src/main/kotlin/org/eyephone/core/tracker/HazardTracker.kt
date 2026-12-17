package org.eyephone.core.tracker

import kotlin.math.abs

/**
 * Multi-frame IoU tracker that smooths distance & bearing, computes time-to-collision (TTC),
 * ranks hazard severity, and suppresses alert spam via per-track cooldowns.
 *
 * Pure Kotlin with zero Android dependencies.
 */
class HazardTracker(
    private val iouThreshold: Float = 0.30f,
    private val trackTtlMs: Long = 800L,
    private val emaAlpha: Float = 0.35f,
    private val speechCooldownMs: Long = 3_500L,
    private val maxTracks: Int = 24,
) {
    private data class MutableTrack(
        var id: Int,
        var label: String,
        var box: NormalizedBox,
        var distanceMeters: Float,
        var bearing: Float,
        var closingSpeedMps: Float,
        var depthSource: DepthSource,
        var lastSeenMs: Long,
        var lastEarconMs: Long,
        var lastSpeechMs: Long,
        var lastCueSeverity: HazardSeverity = HazardSeverity.INFO,
    )

    private var focusId = -1
    private var focusSince = 0L
    private val spokenLabels = arrayOfNulls<String>(3)
    private val spokenAt = LongArray(3)
    private var nextTrackId = 1
    private val tracks = ArrayList<MutableTrack>(maxTracks)
    private val matchedTrackIds = BooleanArray(maxTracks)

    /**
     * Associates [detections] and matching [depths] at [timestampMs], returning active hazards
     * sorted by urgency plus at most one [SpatialCue] ready for immediate playback.
     */
    fun update(
        detections: List<RawDetection>,
        depths: List<DepthEstimate>,
        timestampMs: Long,
    ): TrackerUpdate {
        require(detections.size == depths.size) {
            "detections (${detections.size}) and depths (${depths.size}) must align 1:1"
        }

        // Purge expired tracks in-place.
        var idx = tracks.size - 1
        while (idx >= 0) {
            if (timestampMs - tracks[idx].lastSeenMs > trackTtlMs) {
                tracks.removeAt(idx)
            }
            idx--
        }

        matchedTrackIds.fill(false)

        for (dIdx in detections.indices) {
            val det = detections[dIdx]
            val depth = depths[dIdx]
            val bearing = ((det.box.centerX - 0.5f) * 2f).coerceIn(-1f, 1f)

            var bestTrackIdx = -1
            var bestIou = iouThreshold
            for (tIdx in tracks.indices) {
                if (matchedTrackIds[tIdx]) continue
                val t = tracks[tIdx]
                if (t.label != det.label) continue
                val iou = t.box.iou(det.box)
                if (iou >= bestIou) {
                    bestIou = iou
                    bestTrackIdx = tIdx
                }
            }

            if (bestTrackIdx >= 0) {
                matchedTrackIds[bestTrackIdx] = true
                val t = tracks[bestTrackIdx]
                val dtSec = ((timestampMs - t.lastSeenMs).coerceAtLeast(1L)) / 1000f
                val prevDistance = t.distanceMeters
                val smoothedDistance = ema(prevDistance, depth.distanceMeters, emaAlpha)
                val rawClosing = (prevDistance - smoothedDistance) / dtSec
                val smoothedClosing = ema(t.closingSpeedMps, rawClosing, emaAlpha)

                t.box = det.box
                t.distanceMeters = smoothedDistance
                t.bearing = ema(t.bearing, bearing, emaAlpha)
                t.closingSpeedMps = smoothedClosing
                t.depthSource = depth.source
                t.lastSeenMs = timestampMs
            } else if (tracks.size < maxTracks) {
                val insertedIdx = tracks.size
                tracks.add(
                    MutableTrack(
                        id = nextTrackId++,
                        label = det.label,
                        box = det.box,
                        distanceMeters = depth.distanceMeters,
                        bearing = bearing,
                        closingSpeedMps = 0f,
                        depthSource = depth.source,
                        lastSeenMs = timestampMs,
                        lastEarconMs = Long.MIN_VALUE / 4,
                        lastSpeechMs = Long.MIN_VALUE / 4,
                    ),
                )
                matchedTrackIds[insertedIdx] = true
            }
        }

        val activeHazards = ArrayList<TrackedHazard>(tracks.size)
        for (i in tracks.indices) {
            // Keep unmatched tracks for reassociation only. Never replay a stale warning.
            if (!matchedTrackIds[i]) continue
            val t = tracks[i]
            val spec = HazardCatalog.lookup(t.label)
            val ttc = if (t.closingSpeedMps > 0.25f) {
                t.distanceMeters / t.closingSpeedMps
            } else {
                null
            }
            val severity = classifySeverity(t.distanceMeters, t.bearing, ttc, spec)
            activeHazards.add(
                TrackedHazard(
                    trackId = t.id,
                    label = t.label,
                    box = t.box,
                    distanceMeters = t.distanceMeters,
                    bearing = t.bearing,
                    closingSpeedMps = t.closingSpeedMps,
                    timeToCollisionSec = ttc,
                    severity = severity,
                    depthSource = t.depthSource,
                    isHeadHeightHazard = spec.isHeadHeightHazard,
                    isDropOffHazard = spec.isDropOffHazard,
                ),
            )
        }

        activeHazards.sortWith(
            compareByDescending<TrackedHazard> { it.severity.ordinal }
                .thenBy { it.distanceMeters }
                .thenBy { abs(it.bearing) },
        )

        val focus = selectFocus(activeHazards, timestampMs)
        var primaryCue = focus?.let { pickPrimaryCue(it, timestampMs) }
        // A second critical hazard must remain audible during the first one's cooldown.
        if (primaryCue == null && focus?.severity == HazardSeverity.CRITICAL) {
            for (i in 1 until activeHazards.size) {
                val other = activeHazards[i]
                if (other.severity != HazardSeverity.CRITICAL) break
                primaryCue = pickPrimaryCue(other, timestampMs) ?: continue
                break
            }
        }
        return TrackerUpdate(hazards = activeHazards, primaryCue = primaryCue, focus = focus)
    }

    /** Clears all tracked state (e.g., on camera pause). */
    fun reset() {
        tracks.clear()
        focusId = -1
        spokenLabels.fill(null)
    }

    private fun selectFocus(hazards: List<TrackedHazard>, now: Long): TrackedHazard? {
        val best = hazards.firstOrNull()
        if (best == null) {
            focusId = -1
            return null
        }
        // Hold only comparable risks. Never hold back a critical or rapidly closing threat.
        if (best.severity != HazardSeverity.CRITICAL && now - focusSince < 2_000L) {
            for (i in hazards.indices) {
                val held = hazards[i]
                if (held.trackId == focusId && held.severity == best.severity &&
                    held.distanceMeters <= best.distanceMeters + 0.35f &&
                    (best.timeToCollisionSec ?: Float.MAX_VALUE) >=
                    (held.timeToCollisionSec ?: Float.MAX_VALUE)
                ) return held
            }
        }
        focusId = best.trackId
        focusSince = now
        return best
    }

    private fun pickPrimaryCue(h: TrackedHazard, nowMs: Long): SpatialCue? {
        if (h.severity == HazardSeverity.INFO) return null
        val track = tracks.firstOrNull { it.id == h.trackId } ?: return null
        val cadenceMs = earconCadenceMs(h.severity)
        if (nowMs - track.lastEarconMs < cadenceMs && h.severity <= track.lastCueSeverity) return null
        track.lastCueSeverity = h.severity

        track.lastEarconMs = nowMs
        val sector = when {
            h.bearing < -0.35f -> 0
            h.bearing > 0.35f -> 2
            else -> 1
        }
        val shouldSpeak = h.severity == HazardSeverity.CRITICAL &&
            nowMs - track.lastSpeechMs >= speechCooldownMs &&
            (spokenLabels[sector] != h.label || nowMs - spokenAt[sector] >= speechCooldownMs)
        if (shouldSpeak) {
            track.lastSpeechMs = nowMs
            spokenLabels[sector] = h.label
            spokenAt[sector] = nowMs
        }
        return SpatialCue(
            trackId = h.trackId,
            label = h.label,
            distanceMeters = h.distanceMeters,
            bearing = h.bearing,
            severity = h.severity,
            shouldSpeak = shouldSpeak,
        )
    }

    private fun classifySeverity(
        distanceM: Float,
        bearing: Float,
        ttcSec: Float?,
        spec: HazardSpec,
    ): HazardSeverity {
        val inCenterCorridor = abs(bearing) <= 0.45f
        val effectiveDistance = distanceM / spec.baseRiskWeight.coerceIn(1.0f, 1.5f)
        val urgentTtc = ttcSec != null && ttcSec <= 1.2f
        val cautionTtc = ttcSec != null && ttcSec <= 2.2f

        return when {
            (inCenterCorridor && effectiveDistance <= 1.2f) || urgentTtc -> HazardSeverity.CRITICAL
            (inCenterCorridor && effectiveDistance <= 2.2f) || cautionTtc -> HazardSeverity.URGENT
            effectiveDistance <= 3.8f -> HazardSeverity.CAUTION
            else -> HazardSeverity.INFO
        }
    }

    private fun earconCadenceMs(severity: HazardSeverity): Long = when (severity) {
        HazardSeverity.CRITICAL -> 180L
        HazardSeverity.URGENT -> 380L
        HazardSeverity.CAUTION -> 850L
        HazardSeverity.INFO -> Long.MAX_VALUE
    }

    private fun ema(prev: Float, current: Float, alpha: Float): Float {
        return prev * (1f - alpha) + current * alpha
    }
}
