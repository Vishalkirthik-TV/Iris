package org.eyephone.core.tracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LowLightAndPostureTest {
    @Test
    fun `torch activates after sustained darkness while moving and resists strobing`() {
        val controller = LowLightTorchController()

        // Stationary in dark should not turn torch on.
        assertFalse(controller.evaluate(avgLuma = 20f, nowMs = 1_000L, isMoving = false, autoEnabled = true))
        assertFalse(controller.evaluate(avgLuma = 20f, nowMs = 2_500L, isMoving = false, autoEnabled = true))

        // Moving in dark for 1.5s turns torch on.
        assertFalse(controller.evaluate(avgLuma = 25f, nowMs = 3_000L, isMoving = true, autoEnabled = true, ambientLux = 3f))
        assertFalse(controller.evaluate(avgLuma = 25f, nowMs = 4_000L, isMoving = true, autoEnabled = true, ambientLux = 3f))
        assertTrue(controller.evaluate(avgLuma = 25f, nowMs = 4_600L, isMoving = true, autoEnabled = true, ambientLux = 3f))

        // Torch reflection raising luma to 88 must NOT turn torch off when lux is still dark.
        assertTrue(controller.evaluate(avgLuma = 88f, nowMs = 6_000L, isMoving = true, autoEnabled = true, ambientLux = 6f))
        assertTrue(controller.evaluate(avgLuma = 92f, nowMs = 9_000L, isMoving = true, autoEnabled = true, ambientLux = 8f))

        // Returning to a normal lit room (45 lux, even if AE keeps camera luma at 88) turns torch off in ~1.5s.
        assertTrue(controller.evaluate(avgLuma = 88f, nowMs = 10_000L, isMoving = true, autoEnabled = true, ambientLux = 45f))
        assertFalse(controller.evaluate(avgLuma = 88f, nowMs = 11_600L, isMoving = true, autoEnabled = true, ambientLux = 45f))
    }

    @Test
    fun `torch does not false-trigger in good light when only one sensor reads dark`() {
        val controller = LowLightTorchController()

        // Shaded front light sensor in a bright camera scene must NOT turn torch on.
        assertFalse(controller.evaluate(avgLuma = 120f, nowMs = 1_000L, isMoving = true, autoEnabled = true, ambientLux = 2f))
        assertFalse(controller.evaluate(avgLuma = 120f, nowMs = 3_500L, isMoving = true, autoEnabled = true, ambientLux = 2f))

        // Dark object in camera frame inside a bright room must NOT turn torch on.
        assertFalse(controller.evaluate(avgLuma = 20f, nowMs = 5_000L, isMoving = true, autoEnabled = true, ambientLux = 180f))
        assertFalse(controller.evaluate(avgLuma = 20f, nowMs = 7_500L, isMoving = true, autoEnabled = true, ambientLux = 180f))
    }

    @Test
    fun `estimates standing, sitting, and approaching person postures accurately`() {
        val standingBox = NormalizedBox(0.35f, 0.15f, 0.55f, 0.80f) // aspect = 3.25
        val sittingBox = NormalizedBox(0.30f, 0.35f, 0.62f, 0.70f) // aspect = 1.09

        assertEquals(PersonPosture.STANDING, PersonPostureEstimator.estimate(standingBox, closingSpeedMps = 0.05f))
        assertEquals(PersonPosture.SITTING, PersonPostureEstimator.estimate(sittingBox, closingSpeedMps = 0.05f))
        assertEquals(PersonPosture.APPROACHING, PersonPostureEstimator.estimate(standingBox, closingSpeedMps = 0.65f))

        assertEquals(
            "Person standing ahead",
            PersonPostureEstimator.formatMessage(PersonPosture.STANDING, HorizontalSector.CENTER),
        )
        assertEquals(
            "Person sitting right",
            PersonPostureEstimator.formatMessage(PersonPosture.SITTING, HorizontalSector.RIGHT),
        )
    }
}
