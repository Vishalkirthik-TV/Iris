package org.eyephone.app.routing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibleRouteScorerTest {
    @Test
    fun `ranks calmer footway route ahead of highway route with crossings`() {
        val calmSteps = listOf(
            RouteStep("Head north onto Park Footway", 180),
            RouteStep("Turn right onto Quiet Lane", 140),
            RouteStep("Arrive at destination", 0),
        )
        val busySteps = listOf(
            RouteStep("Head east onto Main Highway", 150),
            RouteStep("Cross roundabout onto Ring Road", 60),
            RouteStep("Cross major fork onto Bypass Avenue", 100),
            RouteStep("Arrive at destination", 0),
        )

        val (calmScore, calmCrossings, calmTips) = AccessibleRouteScorer.scoreRoute(
            distanceMeters = 320,
            steps = calmSteps,
            streetNames = listOf("Park Footway", "Quiet Lane"),
        )
        val (busyScore, busyCrossings, busyTips) = AccessibleRouteScorer.scoreRoute(
            distanceMeters = 310,
            steps = busySteps,
            streetNames = listOf("Main Highway", "Ring Road", "Bypass Avenue"),
        )

        assertTrue("Calm score ($calmScore) should be lower than busy score ($busyScore)", calmScore < busyScore)
        assertEquals(0, calmCrossings)
        assertTrue(busyCrossings >= 2)
        assertEquals(ObstacleRiskLevel.LOW, AccessibleRouteScorer.riskLevelFor(calmScore))

        val ranked = AccessibleRouteScorer.rankAndMarkRecommended(
            listOf(
                AccessibleRouteOption("busy", "Busy", "", 310, 4, busyScore, AccessibleRouteScorer.riskLevelFor(busyScore), busyCrossings, busySteps.size, busyTips, busySteps),
                AccessibleRouteOption("calm", "Calm", "", 320, 4, calmScore, AccessibleRouteScorer.riskLevelFor(calmScore), calmCrossings, calmSteps.size, calmTips, calmSteps),
            ),
        )
        assertEquals("calm", ranked.first().id)
        assertTrue(ranked.first().isRecommended)
    }
}
