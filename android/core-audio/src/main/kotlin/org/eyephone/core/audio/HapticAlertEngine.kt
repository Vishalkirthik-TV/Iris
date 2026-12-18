package org.eyephone.core.audio

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import org.eyephone.core.tracker.HazardSeverity
import org.eyephone.core.tracker.TurnDirection

/**
 * Tactile fallback & reinforcement alerts (DEC-005). Safely no-ops if hardware vibrator
 * is missing.
 */
class HapticAlertEngine(context: Context) {
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    fun pulse(severity: HazardSeverity) {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return

        val effect = when (severity) {
            HazardSeverity.CRITICAL -> VibrationEffect.createWaveform(
                longArrayOf(0, 70, 45, 90),
                intArrayOf(0, 240, 0, 255),
                -1,
            )
            HazardSeverity.URGENT -> VibrationEffect.createOneShot(65L, 180)
            HazardSeverity.CAUTION -> VibrationEffect.createOneShot(35L, 110)
            HazardSeverity.INFO -> return
        }
        try {
            vib.vibrate(effect)
        } catch (_: Throwable) {
        }
    }

    /**
     * Distinct directional tactile patterns for eyes-free walking navigation:
     * - LEFT / SLIGHT_LEFT: 2 crisp short taps ("da-da")
     * - RIGHT / SLIGHT_RIGHT: 1 long pulse + 1 short tap ("daaa-dit")
     * - STRAIGHT: 1 gentle soft tick
     * - TURN_AROUND: 3 sharp warning pulses
     * - ARRIVED: rising celebratory triple pulse
     */
    fun pulseDirection(direction: TurnDirection) {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return

        val effect = when (direction) {
            TurnDirection.LEFT, TurnDirection.SLIGHT_LEFT -> VibrationEffect.createWaveform(
                longArrayOf(0, 55, 65, 55),
                intArrayOf(0, 220, 0, 220),
                -1,
            )
            TurnDirection.RIGHT, TurnDirection.SLIGHT_RIGHT -> VibrationEffect.createWaveform(
                longArrayOf(0, 150, 75, 45),
                intArrayOf(0, 230, 0, 190),
                -1,
            )
            TurnDirection.STRAIGHT -> VibrationEffect.createOneShot(32L, 95)
            TurnDirection.TURN_AROUND -> VibrationEffect.createWaveform(
                longArrayOf(0, 70, 55, 70, 55, 70),
                intArrayOf(0, 255, 0, 255, 0, 255),
                -1,
            )
            TurnDirection.ARRIVED -> VibrationEffect.createWaveform(
                longArrayOf(0, 60, 60, 95, 60, 170),
                intArrayOf(0, 150, 0, 200, 0, 255),
                -1,
            )
        }
        try {
            vib.vibrate(effect)
        } catch (_: Throwable) {
        }
    }
}
