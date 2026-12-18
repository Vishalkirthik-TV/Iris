package org.eyephone.core.tracker

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** User-preferred sensory feedback channel for live walking navigation. */
enum class NavGuidanceMode(val label: String, val shortLabel: String) {
    VOICE_AND_HAPTICS("Voice + Vibrations", "Voice + Vib"),
    HAPTICS_ONLY("Vibrations Only", "Vib Only"),
    VOICE_ONLY("Voice Only", "Voice Only");

    fun next(): NavGuidanceMode {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

/** Distinct directional states mapped to unmistakable haptic waveforms and spoken cues. */
enum class TurnDirection(val label: String) {
    STRAIGHT("Straight"),
    SLIGHT_LEFT("Slight Left"),
    LEFT("Turn Left"),
    SLIGHT_RIGHT("Slight Right"),
    RIGHT("Turn Right"),
    TURN_AROUND("Turn Around"),
    ARRIVED("Arrived"),
}

/** A single geographic route step / maneuver waypoint. */
data class NavWaypoint(
    val lat: Double,
    val lon: Double,
    val instruction: String,
    val distanceMeters: Int,
    val cautionNote: String? = null,
)

/** Evaluated live turn-by-turn cue for a single GPS + compass tick. */
data class ActiveNavCue(
    val turnDirection: TurnDirection,
    val distanceToWaypointMeters: Int,
    val totalRemainingMeters: Int,
    val stepIndex: Int,
    val totalSteps: Int,
    val displayHeadline: String,
    val spokenMessage: String,
    val bearingErrorDeg: Float,
    val shouldSpeak: Boolean,
    val shouldVibrate: Boolean,
    val arrived: Boolean,
)

/**
 * Extracts a clean destination query from natural spoken phrases like
 * "I want to go to Friends Colony in Nagpur" -> "Friends Colony, Nagpur".
 */
object VoiceDestinationParser {
    private val leadingPatterns = listOf(
        Regex("^\\s*(please\\s+)?(i\\s+want\\s+to\\s+go\\s+to|i\\s+wanna\\s+go\\s+to|take\\s+me\\s+to|navigate\\s+to|directions\\s+to|walk\\s+to|go\\s+to|find\\s+route\\s+to|route\\s+to|search\\s+for|search)\\s+", RegexOption.IGNORE_CASE),
    )
    private val inConnector = Regex("\\s+in\\s+", RegexOption.IGNORE_CASE)

    fun extractDestination(rawSpeech: String): String {
        var cleaned = rawSpeech.trim()
        for (regex in leadingPatterns) {
            cleaned = cleaned.replace(regex, "")
        }
        cleaned = cleaned.trim().trimEnd('.', '?', '!')
        // Convert "Friends Colony in Nagpur" -> "Friends Colony, Nagpur" for sharper geocoding.
        cleaned = inConnector.replace(cleaned, ", ")
        return cleaned.trim()
    }
}

/**
 * Pure-Kotlin live turn-by-turn GPS + compass walking navigation engine.
 * Zero android.* imports — fully testable in sub-second JUnit tests.
 */
class ActiveNavigationEngine(
    private val waypointArrivalRadiusM: Int = 14,
    private val finalArrivalRadiusM: Int = 18,
    private val repeatCueIntervalMs: Long = 5_500L,
    private val changeCueIntervalMs: Long = 1_600L,
) {
    private var destinationName: String = ""
    private var waypoints: List<NavWaypoint> = emptyList()
    private var currentIndex: Int = 0
    private var arrived: Boolean = false
    private var lastCueMs: Long = Long.MIN_VALUE / 4
    private var lastDirection: TurnDirection? = null
    private var lastStepAnnounced: Int = -1

    val isActive: Boolean get() = waypoints.isNotEmpty() && !arrived

    fun start(destination: String, routeWaypoints: List<NavWaypoint>) {
        destinationName = destination
        waypoints = routeWaypoints
        currentIndex = 0
        arrived = false
        lastCueMs = Long.MIN_VALUE / 4
        lastDirection = null
        lastStepAnnounced = -1
    }

    fun stop() {
        waypoints = emptyList()
        currentIndex = 0
        arrived = false
        lastDirection = null
        lastStepAnnounced = -1
    }

    fun evaluate(
        userLat: Double,
        userLon: Double,
        headingDeg: Float,
        nowMs: Long,
        guidanceMode: NavGuidanceMode,
    ): ActiveNavCue? {
        if (waypoints.isEmpty()) return null

        // Advance past waypoints already reached (except final destination until within finalArrivalRadiusM).
        while (currentIndex < waypoints.lastIndex) {
            val wp = waypoints[currentIndex]
            val dist = haversineMeters(userLat, userLon, wp.lat, wp.lon)
            if (dist <= waypointArrivalRadiusM) {
                currentIndex++
            } else {
                break
            }
        }

        val target = waypoints[currentIndex]
        val distToTarget = haversineMeters(userLat, userLon, target.lat, target.lon)
        val isFinal = currentIndex == waypoints.lastIndex

        if (isFinal && distToTarget <= finalArrivalRadiusM) {
            val newlyArrived = !arrived
            arrived = true
            val msg = "You have arrived at $destinationName."
            return ActiveNavCue(
                turnDirection = TurnDirection.ARRIVED,
                distanceToWaypointMeters = distToTarget,
                totalRemainingMeters = 0,
                stepIndex = currentIndex,
                totalSteps = waypoints.size,
                displayHeadline = "Arrived at $destinationName",
                spokenMessage = msg,
                bearingErrorDeg = 0f,
                shouldSpeak = newlyArrived && guidanceMode != NavGuidanceMode.HAPTICS_ONLY,
                shouldVibrate = newlyArrived && guidanceMode != NavGuidanceMode.VOICE_ONLY,
                arrived = true,
            )
        }

        // Compute remaining total distance along remaining waypoints.
        var totalRemaining = distToTarget
        for (i in currentIndex until waypoints.lastIndex) {
            val a = waypoints[i]
            val b = waypoints[i + 1]
            totalRemaining += haversineMeters(a.lat, a.lon, b.lat, b.lon)
        }

        val targetBearing = bearingDegrees(userLat, userLon, target.lat, target.lon)
        val delta = normalizeAngleDelta(targetBearing, headingDeg)
        val direction = classifyTurnDirection(delta)

        val headline = when (direction) {
            TurnDirection.STRAIGHT -> "Go straight · ${distToTarget}m"
            TurnDirection.SLIGHT_LEFT -> "Bear slightly left · ${distToTarget}m"
            TurnDirection.LEFT -> "Turn left · ${distToTarget}m"
            TurnDirection.SLIGHT_RIGHT -> "Bear slightly right · ${distToTarget}m"
            TurnDirection.RIGHT -> "Turn right · ${distToTarget}m"
            TurnDirection.TURN_AROUND -> "Turn around · ${distToTarget}m"
            TurnDirection.ARRIVED -> "Arrived"
        }

        val spoken = buildSpokenInstruction(direction, distToTarget, target)

        val dirChanged = direction != lastDirection
        val stepChanged = currentIndex != lastStepAnnounced
        val elapsed = nowMs - lastCueMs
        val shouldTrigger = when {
            lastDirection == null -> true
            stepChanged -> true
            dirChanged && elapsed >= changeCueIntervalMs -> true
            elapsed >= repeatCueIntervalMs -> true
            else -> false
        }

        if (shouldTrigger) {
            lastCueMs = nowMs
            lastDirection = direction
            lastStepAnnounced = currentIndex
        }

        return ActiveNavCue(
            turnDirection = direction,
            distanceToWaypointMeters = distToTarget,
            totalRemainingMeters = totalRemaining,
            stepIndex = currentIndex,
            totalSteps = waypoints.size,
            displayHeadline = headline,
            spokenMessage = spoken,
            bearingErrorDeg = delta,
            shouldSpeak = shouldTrigger && guidanceMode != NavGuidanceMode.HAPTICS_ONLY,
            shouldVibrate = shouldTrigger && guidanceMode != NavGuidanceMode.VOICE_ONLY,
            arrived = false,
        )
    }

    private fun buildSpokenInstruction(
        direction: TurnDirection,
        distM: Int,
        target: NavWaypoint,
    ): String {
        val base = when (direction) {
            TurnDirection.STRAIGHT -> "Keep straight for $distM meters."
            TurnDirection.SLIGHT_LEFT -> "Bear slightly left, $distM meters."
            TurnDirection.LEFT -> "Turn left, $distM meters."
            TurnDirection.SLIGHT_RIGHT -> "Bear slightly right, $distM meters."
            TurnDirection.RIGHT -> "Turn right, $distM meters."
            TurnDirection.TURN_AROUND -> "Turn around to face the route."
            TurnDirection.ARRIVED -> "You have arrived."
        }
        val extra = if (distM <= 30 && target.instruction.isNotBlank() && direction == TurnDirection.STRAIGHT) {
            " Next: ${target.instruction}."
        } else {
            ""
        }
        return base + extra
    }

    companion object {
        fun classifyTurnDirection(deltaDeg: Float): TurnDirection {
            val absDelta = abs(deltaDeg)
            return when {
                absDelta <= 22f -> TurnDirection.STRAIGHT
                absDelta >= 135f -> TurnDirection.TURN_AROUND
                deltaDeg < -65f -> TurnDirection.LEFT
                deltaDeg < -22f -> TurnDirection.SLIGHT_LEFT
                deltaDeg > 65f -> TurnDirection.RIGHT
                else -> TurnDirection.SLIGHT_RIGHT
            }
        }

        fun normalizeAngleDelta(targetDeg: Float, headingDeg: Float): Float {
            var d = (targetDeg - headingDeg) % 360f
            if (d > 180f) d -= 360f
            if (d < -180f) d += 360f
            return d
        }

        fun bearingDegrees(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
            val phi1 = Math.toRadians(lat1)
            val phi2 = Math.toRadians(lat2)
            val dLon = Math.toRadians(lon2 - lon1)
            val y = sin(dLon) * cos(phi2)
            val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLon)
            val deg = Math.toDegrees(atan2(y, x)).toFloat()
            return (deg + 360f) % 360f
        }

        fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Int {
            val r = 6_371_000.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val p1 = Math.toRadians(lat1)
            val p2 = Math.toRadians(lat2)
            val a = sin(dLat / 2.0) * sin(dLat / 2.0) +
                cos(p1) * cos(p2) * sin(dLon / 2.0) * sin(dLon / 2.0)
            return (2.0 * r * atan2(sqrt(a), sqrt(1.0 - a))).roundToInt()
        }
    }
}
