package org.eyephone.core.tracker

import kotlin.math.abs
import kotlin.math.hypot

/** Normalized 2D coordinate in `[0f, 1f]`. */
data class Point2D(val x: Float, val y: Float)

/** Single registered control on an appliance panel in canonical `[0f, 1f]` coordinates. */
data class PanelControl(
    val id: String,
    val label: String,
    val box: NormalizedBox,
)

/** Saved appliance control panel layout (100% local on-device). */
data class RegisteredPanel(
    val id: String,
    val name: String,
    val controls: List<PanelControl>,
)

/** Live OCR text label and normalized bounding box detected in a camera frame. */
data class OcrObservation(
    val label: String,
    val box: NormalizedBox,
)

/**
 * 3x3 projective transform mapping live camera coordinates into a registered panel's
 * canonical `[0f, 1f]` coordinate space.
 */
class PerspectiveTransform(
    private val h: DoubleArray,
    val matchedAnchors: Int,
    val mode: String,
) {
    init {
        require(h.size == 9) { "Homography matrix must have 9 entries" }
    }

    fun map(point: Point2D): Point2D {
        val x = point.x.toDouble()
        val y = point.y.toDouble()
        val w = h[6] * x + h[7] * y + h[8]
        if (abs(w) < 1e-6) return point
        val mx = ((h[0] * x + h[1] * y + h[2]) / w).toFloat()
        val my = ((h[3] * x + h[4] * y + h[5]) / w).toFloat()
        return Point2D(mx.coerceIn(-0.25f, 1.25f), my.coerceIn(-0.25f, 1.25f))
    }

    companion object {
        fun identity(): PerspectiveTransform = PerspectiveTransform(
            h = doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0),
            matchedAnchors = 0,
            mode = "Direct",
        )
    }
}

/**
 * Pure-Kotlin planar homography and similarity solver for perspective-corrected
 * appliance panel alignment (zero native OpenCV dependency).
 */
object PanelPerspectiveSolver {
    fun normalizeLabel(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (c in raw) {
            if (c.isLetterOrDigit()) sb.append(c.lowercaseChar())
        }
        return sb.toString()
    }

    /** Matches live OCR detections to registered panel controls and computes perspective alignment. */
    fun alignPanel(
        panel: RegisteredPanel,
        liveOcr: List<OcrObservation>,
    ): PerspectiveTransform? {
        if (panel.controls.isEmpty() || liveOcr.isEmpty()) return null

        val srcPts = ArrayList<Point2D>()
        val dstPts = ArrayList<Point2D>()
        val usedLive = BooleanArray(liveOcr.size)

        for (ctrl in panel.controls) {
            val targetNorm = normalizeLabel(ctrl.label)
            if (targetNorm.isEmpty()) continue

            var bestIdx = -1
            var bestScore = 0
            for (i in liveOcr.indices) {
                if (usedLive[i]) continue
                val obsNorm = normalizeLabel(liveOcr[i].label)
                if (obsNorm.isEmpty()) continue
                val matchScore = when {
                    obsNorm == targetNorm -> 3
                    targetNorm.length >= 3 && (obsNorm.contains(targetNorm) || targetNorm.contains(obsNorm)) -> 2
                    else -> 0
                }
                if (matchScore > bestScore) {
                    bestScore = matchScore
                    bestIdx = i
                }
            }
            if (bestIdx >= 0) {
                usedLive[bestIdx] = true
                srcPts.add(Point2D(liveOcr[bestIdx].box.centerX, liveOcr[bestIdx].box.centerY))
                dstPts.add(Point2D(ctrl.box.centerX, ctrl.box.centerY))
            }
        }

        if (srcPts.isEmpty()) return null

        if (srcPts.size >= 4) {
            solveHomographyDlt(srcPts, dstPts)?.let { h ->
                return PerspectiveTransform(h, srcPts.size, "Perspective (${srcPts.size} anchors)")
            }
        }
        if (srcPts.size >= 2) {
            solveSimilarity(srcPts, dstPts)?.let { h ->
                return PerspectiveTransform(h, srcPts.size, "Similarity (${srcPts.size} anchors)")
            }
        }

        val dx = (dstPts[0].x - srcPts[0].x).toDouble()
        val dy = (dstPts[0].y - srcPts[0].y).toDouble()
        return PerspectiveTransform(
            h = doubleArrayOf(1.0, 0.0, dx, 0.0, 1.0, dy, 0.0, 0.0, 1.0),
            matchedAnchors = 1,
            mode = "Translation (1 anchor)",
        )
    }

    /** Recognizes which registered panel best matches the current live OCR observations. */
    fun recognizeBestPanel(
        panels: List<RegisteredPanel>,
        liveOcr: List<OcrObservation>,
    ): Pair<RegisteredPanel, PerspectiveTransform>? {
        var bestPanel: RegisteredPanel? = null
        var bestTransform: PerspectiveTransform? = null
        for (panel in panels) {
            val transform = alignPanel(panel, liveOcr) ?: continue
            if (bestTransform == null || transform.matchedAnchors > bestTransform.matchedAnchors) {
                bestPanel = panel
                bestTransform = transform
            }
        }
        return if (bestPanel != null && bestTransform != null) bestPanel to bestTransform else null
    }

    /**
     * Solves exact 8-DOF planar homography via Direct Linear Transform (normal equations A^T A x = A^T b)
     * using partial-pivoting Gaussian elimination.
     */
    private fun solveHomographyDlt(src: List<Point2D>, dst: List<Point2D>): DoubleArray? {
        val ata = Array(8) { DoubleArray(8) }
        val atb = DoubleArray(8)

        fun accumulateRow(row: DoubleArray, rhs: Double) {
            for (r in 0..7) {
                val vr = row[r]
                atb[r] += vr * rhs
                for (c in 0..7) {
                    ata[r][c] += vr * row[c]
                }
            }
        }

        val r1 = DoubleArray(8)
        val r2 = DoubleArray(8)
        for (i in src.indices) {
            val sx = src[i].x.toDouble()
            val sy = src[i].y.toDouble()
            val dx = dst[i].x.toDouble()
            val dy = dst[i].y.toDouble()

            r1[0] = sx; r1[1] = sy; r1[2] = 1.0
            r1[3] = 0.0; r1[4] = 0.0; r1[5] = 0.0
            r1[6] = -dx * sx; r1[7] = -dx * sy
            accumulateRow(r1, dx)

            r2[0] = 0.0; r2[1] = 0.0; r2[2] = 0.0
            r2[3] = sx; r2[4] = sy; r2[5] = 1.0
            r2[6] = -dy * sx; r2[7] = -dy * sy
            accumulateRow(r2, dy)
        }

        val sol = solveLinearSystem(ata, atb) ?: return null
        return doubleArrayOf(sol[0], sol[1], sol[2], sol[3], sol[4], sol[5], sol[6], sol[7], 1.0)
    }

    /** Solves 2D similarity transform (scale + rotation + translation) from >= 2 correspondences. */
    private fun solveSimilarity(src: List<Point2D>, dst: List<Point2D>): DoubleArray? {
        val n = src.size.toDouble()
        var sMx = 0.0
        var sMy = 0.0
        var dMx = 0.0
        var dMy = 0.0
        for (i in src.indices) {
            sMx += src[i].x; sMy += src[i].y
            dMx += dst[i].x; dMy += dst[i].y
        }
        sMx /= n; sMy /= n; dMx /= n; dMy /= n

        var numA = 0.0
        var numB = 0.0
        var denom = 0.0
        for (i in src.indices) {
            val sx = src[i].x - sMx
            val sy = src[i].y - sMy
            val dx = dst[i].x - dMx
            val dy = dst[i].y - dMy
            numA += sx * dx + sy * dy
            numB += sx * dy - sy * dx
            denom += sx * sx + sy * sy
        }
        if (denom < 1e-6) return null
        val a = numA / denom
        val b = numB / denom
        val tx = dMx - (a * sMx - b * sMy)
        val ty = dMy - (b * sMx + a * sMy)
        return doubleArrayOf(a, -b, tx, b, a, ty, 0.0, 0.0, 1.0)
    }

    private fun solveLinearSystem(a: Array<DoubleArray>, b: DoubleArray): DoubleArray? {
        val n = b.size
        val aug = Array(n) { r -> DoubleArray(n + 1) { c -> if (c < n) a[r][c] else b[r] } }

        for (col in 0 until n) {
            var pivot = col
            var maxVal = abs(aug[col][col])
            for (row in col + 1 until n) {
                val v = abs(aug[row][col])
                if (v > maxVal) {
                    maxVal = v
                    pivot = row
                }
            }
            if (maxVal < 1e-9) return null
            if (pivot != col) {
                val tmp = aug[col]
                aug[col] = aug[pivot]
                aug[pivot] = tmp
            }
            val div = aug[col][col]
            for (c in col..n) aug[col][c] /= div
            for (row in 0 until n) {
                if (row == col) continue
                val factor = aug[row][col]
                for (c in col..n) aug[row][c] -= factor * aug[col][c]
            }
        }
        return DoubleArray(n) { r -> aug[r][n] }
    }
}

/** Output of a single Invisible Touchscreen guidance evaluation tick. */
data class TouchscreenGuidance(
    val panelName: String,
    val alignmentMode: String,
    val matchedAnchors: Int,
    val mappedFingertip: Point2D?,
    val hoveredControl: PanelControl?,
    val targetControl: PanelControl?,
    val isOnTarget: Boolean,
    val message: String,
    val shouldSpeak: Boolean,
    val shouldPulseHaptic: Boolean,
)

/**
 * Pure-Kotlin fingertip guidance engine that translates perspective-corrected fingertip
 * coordinates into calm directional cues ("Your finger is over Temperature. Start is to the right.").
 */
class TouchscreenGuidanceEngine(
    private val emaAlpha: Float = 0.45f,
    private val touchMargin: Float = 0.025f,
    private val sameCueCooldownMs: Long = 2_200L,
    private val controlChangeCooldownMs: Long = 700L,
) {
    private var smoothTip: Point2D? = null
    private var lastHoveredId: String? = null
    private var lastSpokenMessage: String? = null
    private var lastSpokenMs: Long = Long.MIN_VALUE / 4

    fun reset() {
        smoothTip = null
        lastHoveredId = null
        lastSpokenMessage = null
        lastSpokenMs = Long.MIN_VALUE / 4
    }

    fun evaluate(
        nowMs: Long,
        panel: RegisteredPanel,
        transform: PerspectiveTransform,
        rawFingertip: Point2D?,
        targetControlId: String?,
    ): TouchscreenGuidance {
        val target = targetControlId?.let { id -> panel.controls.firstOrNull { it.id == id } }

        if (rawFingertip == null) {
            smoothTip = null
            lastHoveredId = null
            val msg = if (target != null) {
                "Point your index finger at the panel to find ${target.label}"
            } else {
                "Place your index finger over the panel to explore controls"
            }
            return TouchscreenGuidance(
                panelName = panel.name,
                alignmentMode = transform.mode,
                matchedAnchors = transform.matchedAnchors,
                mappedFingertip = null,
                hoveredControl = null,
                targetControl = target,
                isOnTarget = false,
                message = msg,
                shouldSpeak = false,
                shouldPulseHaptic = false,
            )
        }

        val mapped = transform.map(rawFingertip)
        val prev = smoothTip
        val tip = if (prev == null) {
            mapped
        } else {
            val jump = hypot((mapped.x - prev.x).toDouble(), (mapped.y - prev.y).toDouble()).toFloat()
            val alpha = if (jump >= 0.12f) 0.90f else emaAlpha
            Point2D(
                x = prev.x * (1f - alpha) + mapped.x * alpha,
                y = prev.y * (1f - alpha) + mapped.y * alpha,
            )
        }
        smoothTip = tip

        val hovered = findHoveredControl(panel.controls, tip)
        val nearest = hovered ?: findNearestControl(panel.controls, tip)
        val onTarget = target != null && hovered?.id == target.id

        val message = when {
            onTarget ->
                "Your finger is on ${target!!.label}. Press now."
            hovered != null && target != null -> {
                val dir = directionPhrase(
                    dx = target.box.centerX - tip.x,
                    dy = target.box.centerY - tip.y,
                )
                "Your finger is over ${hovered.label}. ${target.label} is $dir."
            }
            hovered != null ->
                "Your finger is over ${hovered.label}."
            target != null -> {
                val dir = directionPhrase(
                    dx = target.box.centerX - tip.x,
                    dy = target.box.centerY - tip.y,
                )
                "Move $dir toward ${target.label}."
            }
            nearest != null -> {
                val dir = directionPhrase(
                    dx = nearest.box.centerX - tip.x,
                    dy = nearest.box.centerY - tip.y,
                )
                "${nearest.label} is $dir."
            }
            else -> "No controls registered on this panel."
        }

        val hoveredChanged = hovered?.id != lastHoveredId
        lastHoveredId = hovered?.id

        val elapsed = nowMs - lastSpokenMs
        val shouldSpeak = when {
            message != lastSpokenMessage && elapsed >= controlChangeCooldownMs -> true
            elapsed >= sameCueCooldownMs -> true
            else -> false
        }
        if (shouldSpeak) {
            lastSpokenMessage = message
            lastSpokenMs = nowMs
        }

        val shouldPulse = hoveredChanged && hovered != null

        return TouchscreenGuidance(
            panelName = panel.name,
            alignmentMode = transform.mode,
            matchedAnchors = transform.matchedAnchors,
            mappedFingertip = tip,
            hoveredControl = hovered,
            targetControl = target,
            isOnTarget = onTarget,
            message = message,
            shouldSpeak = shouldSpeak,
            shouldPulseHaptic = shouldPulse,
        )
    }

    private fun findHoveredControl(controls: List<PanelControl>, tip: Point2D): PanelControl? {
        var best: PanelControl? = null
        var bestDist = Float.MAX_VALUE
        for (c in controls) {
            val b = c.box
            val inside = tip.x in (b.left - touchMargin)..(b.right + touchMargin) &&
                tip.y in (b.top - touchMargin)..(b.bottom + touchMargin)
            if (!inside) continue
            val d = hypot((tip.x - b.centerX).toDouble(), (tip.y - b.centerY).toDouble()).toFloat()
            if (d < bestDist) {
                bestDist = d
                best = c
            }
        }
        return best
    }

    private fun findNearestControl(controls: List<PanelControl>, tip: Point2D): PanelControl? {
        var best: PanelControl? = null
        var bestDist = Float.MAX_VALUE
        for (c in controls) {
            val d = hypot((tip.x - c.box.centerX).toDouble(), (tip.y - c.box.centerY).toDouble()).toFloat()
            if (d < bestDist) {
                bestDist = d
                best = c
            }
        }
        return best
    }

    private fun directionPhrase(dx: Float, dy: Float): String {
        val deadzone = 0.055f
        val horiz = when {
            dx > deadzone -> "to the right"
            dx < -deadzone -> "to the left"
            else -> ""
        }
        val vert = when {
            dy < -deadzone -> "up"
            dy > deadzone -> "down"
            else -> ""
        }
        return when {
            vert.isNotEmpty() && horiz.isNotEmpty() -> "$vert and $horiz"
            horiz.isNotEmpty() -> horiz
            vert.isNotEmpty() -> vert
            else -> "right here"
        }
    }
}
