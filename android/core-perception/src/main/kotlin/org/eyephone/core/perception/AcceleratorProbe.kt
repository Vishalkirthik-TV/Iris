package org.eyephone.core.perception

import org.eyephone.core.telemetry.AcceleratorTier
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.gpu.CompatibilityList
import org.tensorflow.lite.gpu.GpuDelegate

/**
 * Safely probes hardware acceleration support without risking native crashes on budget
 * devices (DEC-008: CPU-first worst-case baseline with progressive GPU unlock).
 */
object AcceleratorProbe {
    data class ProbeResult(
        val tier: AcceleratorTier,
        val options: Interpreter.Options,
        val gpuDelegate: GpuDelegate?,
        val description: String,
    )

    fun createInterpreterOptions(preferGpu: Boolean = true): ProbeResult {
        val cpuThreads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)

        if (preferGpu) {
            try {
                val compatList = CompatibilityList()
                if (compatList.isDelegateSupportedOnThisDevice) {
                    val gpuDelegate = GpuDelegate(compatList.bestOptionsForThisDevice)
                    val options = Interpreter.Options().apply {
                        addDelegate(gpuDelegate)
                        setNumThreads(cpuThreads)
                    }
                    return ProbeResult(
                        tier = AcceleratorTier.GPU,
                        options = options,
                        gpuDelegate = gpuDelegate,
                        description = "LiteRT GPU Delegate ($cpuThreads CPU fallback threads)",
                    )
                }
            } catch (_: Throwable) {
                // Budget/emulated GPU drivers can throw native/link errors; fall back silently.
            }
        }

        val options = Interpreter.Options().apply {
            setNumThreads(cpuThreads)
            setUseXNNPACK(true)
        }
        return ProbeResult(
            tier = AcceleratorTier.CPU_XNNPACK,
            options = options,
            gpuDelegate = null,
            description = "LiteRT CPU XNNPACK ($cpuThreads threads)",
        )
    }
}
