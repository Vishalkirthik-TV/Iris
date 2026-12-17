package org.eyephone.core.audio

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import org.eyephone.core.tracker.HazardSeverity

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
}
