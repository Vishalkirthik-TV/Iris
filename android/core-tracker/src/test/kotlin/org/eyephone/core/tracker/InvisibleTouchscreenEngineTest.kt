package org.eyephone.core.tracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InvisibleTouchscreenEngineTest {
    private val samplePanel = RegisteredPanel(
        id = "microwave",
        name = "Kitchen Microwave",
        controls = listOf(
            PanelControl("temp", "Temperature", NormalizedBox(0.10f, 0.20f, 0.35f, 0.35f)),
            PanelControl("start", "Start", NormalizedBox(0.60f, 0.20f, 0.85f, 0.35f)),
            PanelControl("defrost", "Defrost", NormalizedBox(0.10f, 0.60f, 0.35f, 0.75f)),
            PanelControl("stop", "Stop", NormalizedBox(0.60f, 0.60f, 0.85f, 0.75f)),
        ),
    )

    @Test
    fun `solves 4-anchor planar perspective alignment and guides finger to target`() {
        // Simulate a tilted/shifted live camera view of the 4 registered buttons.
        val liveOcr = listOf(
            OcrObservation("TEMPERATURE", NormalizedBox(0.16f, 0.24f, 0.38f, 0.36f)),
            OcrObservation("START", NormalizedBox(0.62f, 0.22f, 0.84f, 0.34f)),
            OcrObservation("DEFROST", NormalizedBox(0.14f, 0.62f, 0.36f, 0.74f)),
            OcrObservation("STOP", NormalizedBox(0.64f, 0.64f, 0.86f, 0.76f)),
        )

        val transform = PanelPerspectiveSolver.alignPanel(samplePanel, liveOcr)
        assertNotNull(transform)
        assertEquals(4, transform!!.matchedAnchors)
        assertTrue(transform.mode.startsWith("Perspective"))

        val engine = TouchscreenGuidanceEngine()
        // Finger placed over live "TEMPERATURE" box center (0.27, 0.30) while targeting "Start".
        val g1 = engine.evaluate(
            nowMs = 1_000L,
            panel = samplePanel,
            transform = transform,
            rawFingertip = Point2D(0.27f, 0.30f),
            targetControlId = "start",
        )
        assertEquals("Temperature", g1.hoveredControl?.label)
        assertEquals("Your finger is over Temperature. Start is to the right.", g1.message)
        assertFalse(g1.isOnTarget)
        assertTrue(g1.shouldSpeak)
        assertTrue(g1.shouldPulseHaptic)

        // Finger moves onto live "START" box center (0.73, 0.28).
        val g2 = engine.evaluate(
            nowMs = 1_800L,
            panel = samplePanel,
            transform = transform,
            rawFingertip = Point2D(0.73f, 0.28f),
            targetControlId = "start",
        )
        assertEquals("Start", g2.hoveredControl?.label)
        assertEquals("Your finger is on Start. Press now.", g2.message)
        assertTrue(g2.isOnTarget)
        assertTrue(g2.shouldSpeak)
        assertTrue(g2.shouldPulseHaptic)
    }

    @Test
    fun `falls back cleanly to similarity transform with two matched anchors`() {
        val liveOcr = listOf(
            OcrObservation("Temperature", NormalizedBox(0.20f, 0.25f, 0.45f, 0.40f)),
            OcrObservation("Start", NormalizedBox(0.70f, 0.25f, 0.95f, 0.40f)),
        )
        val transform = PanelPerspectiveSolver.alignPanel(samplePanel, liveOcr)
        assertNotNull(transform)
        assertEquals(2, transform!!.matchedAnchors)
        assertTrue(transform.mode.startsWith("Similarity"))

        val mappedStart = transform.map(Point2D(0.825f, 0.325f))
        assertEquals(0.725f, mappedStart.x, 0.02f)
        assertEquals(0.275f, mappedStart.y, 0.02f)
    }
}
