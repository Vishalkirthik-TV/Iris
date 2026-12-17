package org.eyephone.core.telemetry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveFpsGovernorTest {
    @Test
    fun `cpu baseline defaults to 320px and drops fps when stationary`() {
        val walking = AdaptiveFpsGovernor.select(
            motion = MotionState.WALKING,
            thermal = ThermalLevel.NOMINAL,
            accelerator = AcceleratorTier.CPU_XNNPACK,
        )
        val stationary = AdaptiveFpsGovernor.select(
            motion = MotionState.STATIONARY,
            thermal = ThermalLevel.NOMINAL,
            accelerator = AcceleratorTier.CPU_XNNPACK,
        )

        assertEquals(320, walking.inputSizePx)
        assertFalse(walking.enableMlDepth)
        assertEquals(12, walking.targetFps)
        assertEquals(4, stationary.targetFps)
    }

    @Test
    fun `gpu tier unlocks 640px and throttles safely under critical thermal pressure`() {
        val nominal = AdaptiveFpsGovernor.select(
            motion = MotionState.WALKING,
            thermal = ThermalLevel.NOMINAL,
            accelerator = AcceleratorTier.GPU,
        )
        assertEquals(640, nominal.inputSizePx)
        assertTrue(nominal.enableMlDepth)
        assertEquals(24, nominal.targetFps)

        val critical = AdaptiveFpsGovernor.select(
            motion = MotionState.FAST_MOVING,
            thermal = ThermalLevel.CRITICAL,
            accelerator = AcceleratorTier.GPU,
        )
        assertEquals(320, critical.inputSizePx)
        assertFalse(critical.enableMlDepth)
        assertEquals(4, critical.targetFps)
    }
}
