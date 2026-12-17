package org.eyephone.core.telemetry

enum class MotionState {
    STATIONARY,
    WALKING,
    FAST_MOVING,
}

enum class ThermalLevel {
    NOMINAL,
    LIGHT,
    MODERATE,
    SEVERE,
    CRITICAL,
}

enum class AcceleratorTier {
    CPU_XNNPACK,
    GPU,
    NPU,
}

/**
 * Runtime configuration chosen by [AdaptiveFpsGovernor] to protect latency, thermals, and battery.
 */
data class PipelineConfig(
    val targetFps: Int,
    val inputSizePx: Int,
    val enableMlDepth: Boolean,
    val speechEnabled: Boolean,
)

/**
 * Pure state machine selecting target FPS and detector resolution from motion, thermals,
 * and active hardware delegate (DEC-008: CPU-first worst-case baseline).
 */
object AdaptiveFpsGovernor {
    fun select(
        motion: MotionState,
        thermal: ThermalLevel,
        accelerator: AcceleratorTier,
    ): PipelineConfig {
        if (thermal == ThermalLevel.CRITICAL) {
            return PipelineConfig(
                targetFps = 4,
                inputSizePx = 320,
                enableMlDepth = false,
                speechEnabled = true,
            )
        }

        val isAccelerated = accelerator != AcceleratorTier.CPU_XNNPACK
        val isHot = thermal >= ThermalLevel.MODERATE

        val inputSizePx = if (isAccelerated && !isHot) 640 else 320
        val enableMlDepth = isAccelerated && !isHot

        var targetFps = when (accelerator) {
            AcceleratorTier.CPU_XNNPACK -> when (motion) {
                MotionState.STATIONARY -> 4
                MotionState.WALKING -> 12
                MotionState.FAST_MOVING -> 15
            }
            AcceleratorTier.GPU, AcceleratorTier.NPU -> when (motion) {
                MotionState.STATIONARY -> 5
                MotionState.WALKING -> 24
                MotionState.FAST_MOVING -> 30
            }
        }

        if (thermal == ThermalLevel.MODERATE) {
            targetFps = (targetFps * 2) / 3
        } else if (thermal == ThermalLevel.SEVERE) {
            targetFps = minOf(targetFps, 8)
        }

        return PipelineConfig(
            targetFps = targetFps.coerceAtLeast(4),
            inputSizePx = inputSizePx,
            enableMlDepth = enableMlDepth,
            speechEnabled = true,
        )
    }
}
