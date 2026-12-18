package org.eyephone.core.tracker

/**
 * Pure-Kotlin hysteresis controller for automatic low-light flashlight activation.
 *
 * Uses a wide bright-turn-off gap and dwell timers so turning the torch ON never causes
 * its own reflection to immediately strobe the flashlight back OFF.
 */
class LowLightTorchController(
    private val darkLumaThreshold: Float = 45f,
    private val brightLumaThreshold: Float = 105f,
    private val darkLuxThreshold: Float = 6f,
    private val brightLuxThreshold: Float = 25f,
    private val darkDwellMs: Long = 1_500L,
    private val brightDwellMs: Long = 1_500L,
) {
    private var torchOn: Boolean = false
    private var darkSinceMs: Long = Long.MIN_VALUE
    private var brightSinceMs: Long = Long.MIN_VALUE

    val isTorchOn: Boolean get() = torchOn

    fun reset() {
        torchOn = false
        darkSinceMs = Long.MIN_VALUE
        brightSinceMs = Long.MIN_VALUE
    }

    /**
     * Evaluates ambient light (requiring agreement between hardware [ambientLux] and camera
     * [avgLuma] to turn ON so shaded front sensors or dark objects in lit rooms never false-trigger)
     * at monotonic [nowMs].
     * Turns torch ON only when [autoEnabled] and [isMoving] in sustained darkness;
     * turns OFF reliably when returning to a lit room or bright spot.
     */
    fun evaluate(
        avgLuma: Float,
        nowMs: Long,
        isMoving: Boolean,
        autoEnabled: Boolean,
        ambientLux: Float? = null,
    ): Boolean {
        if (!autoEnabled) {
            reset()
            return false
        }

        val isDark = if (ambientLux != null) {
            ambientLux <= darkLuxThreshold && avgLuma <= darkLumaThreshold
        } else {
            avgLuma <= darkLumaThreshold
        }
        val isBright = if (ambientLux != null) {
            ambientLux >= brightLuxThreshold || avgLuma >= brightLumaThreshold
        } else {
            avgLuma >= brightLumaThreshold
        }

        if (!torchOn) {
            brightSinceMs = Long.MIN_VALUE
            if (isMoving && isDark) {
                if (darkSinceMs == Long.MIN_VALUE) {
                    darkSinceMs = nowMs
                } else if (nowMs - darkSinceMs >= darkDwellMs) {
                    torchOn = true
                    darkSinceMs = Long.MIN_VALUE
                }
            } else {
                darkSinceMs = Long.MIN_VALUE
            }
        } else {
            darkSinceMs = Long.MIN_VALUE
            if (isBright) {
                if (brightSinceMs == Long.MIN_VALUE) {
                    brightSinceMs = nowMs
                } else if (nowMs - brightSinceMs >= brightDwellMs) {
                    torchOn = false
                    brightSinceMs = Long.MIN_VALUE
                }
            } else {
                brightSinceMs = Long.MIN_VALUE
            }
        }

        return torchOn
    }
}

/** Coarse, reliable posture categories derived from tracked person box geometry and motion. */
enum class PersonPosture(val phrase: String) {
    APPROACHING("approaching"),
    STANDING("standing"),
    SITTING("sitting"),
    UNKNOWN(""),
}

/**
 * Pure-Kotlin geometry-based posture estimator for tracked `person` detections.
 * Does not guess demographic attributes (such as gender) from camera silhouettes.
 */
object PersonPostureEstimator {
    fun estimate(box: NormalizedBox, closingSpeedMps: Float): PersonPosture {
        if (box.height < 0.14f || box.width < 0.04f) return PersonPosture.UNKNOWN
        if (closingSpeedMps >= 0.40f) return PersonPosture.APPROACHING
        val aspect = box.height / box.width.coerceAtLeast(1e-3f)
        return when {
            aspect >= 1.50f -> PersonPosture.STANDING
            aspect in 0.72f..1.35f -> PersonPosture.SITTING
            else -> PersonPosture.UNKNOWN
        }
    }

    fun formatMessage(posture: PersonPosture, sector: HorizontalSector): String {
        return when (posture) {
            PersonPosture.APPROACHING -> "Person approaching ${sector.spokenLabel}"
            PersonPosture.STANDING -> "Person standing ${sector.spokenLabel}"
            PersonPosture.SITTING -> "Person sitting ${sector.spokenLabel}"
            PersonPosture.UNKNOWN -> "Person ${sector.spokenLabel}"
        }
    }
}
