package org.eyephone.app.routing

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.coroutines.resume
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

data class GeoPoint(val lat: Double, val lon: Double)

data class PlaceResult(
    val name: String,
    val subtitle: String,
    val location: GeoPoint,
    val distanceMeters: Int? = null,
)

enum class ObstacleRiskLevel(val label: String) {
    LOW("Low Obstacle Risk"),
    MODERATE("Moderate Risk"),
    HIGH("High Obstacle Risk"),
}

data class RouteStep(
    val instruction: String,
    val distanceMeters: Int,
    val cautionNote: String? = null,
)

data class AccessibleRouteOption(
    val id: String,
    val title: String,
    val subtitle: String,
    val distanceMeters: Int,
    val durationMinutes: Int,
    val riskScore: Int,
    val riskLevel: ObstacleRiskLevel,
    val crossingCount: Int,
    val turnCount: Int,
    val safetyHighlights: List<String>,
    val steps: List<RouteStep>,
    val isRecommended: Boolean = false,
    val isOfflineEstimate: Boolean = false,
)

/**
 * Pure O&M route scoring helpers (zero network or Android framework state).
 * Lower riskScore = calmer, lower-obstacle pedestrian corridor.
 */
object AccessibleRouteScorer {
    fun scoreRoute(
        distanceMeters: Int,
        steps: List<RouteStep>,
        streetNames: List<String>,
    ): Triple<Int, Int, List<String>> {
        var score = 15
        var crossings = 0
        var majorRoadSegments = 0
        var footwaySegments = 0

        for (i in streetNames.indices) {
            val lower = streetNames[i].lowercase()
            when {
                lower.contains("highway") || lower.contains("expressway") ||
                    lower.contains("nh ") || lower.contains("arterial") ||
                    lower.contains("bypass") || lower.contains("ring road") -> {
                    majorRoadSegments++
                    score += 22
                }
                lower.contains("main road") || lower.contains("avenue") || lower.contains("boulevard") -> {
                    majorRoadSegments++
                    score += 10
                }
                lower.contains("footway") || lower.contains("walk") || lower.contains("path") ||
                    lower.contains("lane") || lower.contains("park") || lower.contains("plaza") -> {
                    footwaySegments++
                    score -= 4
                }
            }
        }

        for (step in steps) {
            val lower = step.instruction.lowercase()
            if (lower.contains("cross") || lower.contains("roundabout") || lower.contains("fork")) {
                crossings++
                score += 12
            }
            if (lower.contains("sharp") || lower.contains("u-turn")) {
                score += 8
            }
        }

        val turnPenalty = (steps.size - 3).coerceAtLeast(0) * 3
        score = (score + turnPenalty).coerceIn(8, 96)

        val highlights = ArrayList<String>(4)
        if (majorRoadSegments == 0) {
            highlights.add("Avoids major high-traffic arterial roads")
        } else {
            highlights.add("Includes $majorRoadSegments busier road segment(s) — stay on sidewalk")
        }
        if (crossings <= 1) {
            highlights.add("Minimal road crossings ($crossings)")
        } else {
            highlights.add("$crossings road crossings — listen carefully for traffic")
        }
        if (footwaySegments > 0) {
            highlights.add("Uses calmer lanes / pedestrian walkways")
        }
        if (steps.size <= 5) {
            highlights.add("Simple turn geometry (${steps.size} steps)")
        }
        if (distanceMeters > 0) {
            highlights.add("Pair with white cane and live Iris reflex detection")
        }
        return Triple(score, crossings, highlights)
    }

    fun riskLevelFor(score: Int): ObstacleRiskLevel = when {
        score <= 34 -> ObstacleRiskLevel.LOW
        score <= 62 -> ObstacleRiskLevel.MODERATE
        else -> ObstacleRiskLevel.HIGH
    }

    fun rankAndMarkRecommended(options: List<AccessibleRouteOption>): List<AccessibleRouteOption> {
        if (options.isEmpty()) return emptyList()
        val sorted = options.sortedWith(
            compareBy<AccessibleRouteOption> { it.riskScore }
                .thenBy { it.crossingCount }
                .thenBy { it.distanceMeters },
        )
        return sorted.mapIndexed { idx, opt ->
            opt.copy(
                isRecommended = idx == 0,
                title = if (idx == 0) "Low-Obstacle Path (Recommended)" else "Alternative Path ${idx + 1}",
            )
        }
    }

    fun haversineMeters(a: GeoPoint, b: GeoPoint): Int {
        val r = 6_371_000.0
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val sinLat = sin(dLat / 2.0)
        val sinLon = sin(dLon / 2.0)
        val h = sinLat * sinLat + cos(lat1) * cos(lat2) * sinLon * sinLon
        return (2.0 * r * atan2(sqrt(h), sqrt(1.0 - h))).roundToInt()
    }
}

/**
 * Decoupled, user-initiated place search & accessible pedestrian route planner.
 * Never called from Brain 1's offline reflex loop.
 */
class AccessibleRoutePlanner(context: Context) {
    private val appContext = context.applicationContext

    @SuppressLint("MissingPermission")
    fun getLastKnownLocation(): GeoPoint? {
        return try {
            val mgr = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
            val providers = buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
                add(LocationManager.GPS_PROVIDER)
                add(LocationManager.NETWORK_PROVIDER)
                add(LocationManager.PASSIVE_PROVIDER)
            }
            var best: Location? = null
            for (p in providers) {
                val loc = try {
                    mgr.getLastKnownLocation(p)
                } catch (_: Throwable) {
                    null
                } ?: continue
                if (best == null || loc.time > best.time) best = loc
            }
            best?.let { GeoPoint(it.latitude, it.longitude) }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Actively requests a fresh current location fix (Fused -> Network -> GPS) with a 4.5s timeout,
     * falling back to last known location if needed.
     */
    @SuppressLint("MissingPermission")
    suspend fun fetchCurrentLocation(): GeoPoint? = withContext(Dispatchers.IO) {
        val mgr = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return@withContext null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val providers = buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && mgr.allProviders.contains(LocationManager.FUSED_PROVIDER)) {
                    add(LocationManager.FUSED_PROVIDER)
                }
                if (mgr.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) add(LocationManager.NETWORK_PROVIDER)
                if (mgr.isProviderEnabled(LocationManager.GPS_PROVIDER)) add(LocationManager.GPS_PROVIDER)
            }
            for (provider in providers) {
                val loc = withTimeoutOrNull(4_500L) {
                    suspendCancellableCoroutine<Location?> { cont ->
                        val signal = CancellationSignal()
                        cont.invokeOnCancellation { signal.cancel() }
                        try {
                            mgr.getCurrentLocation(provider, signal, appContext.mainExecutor) { result ->
                                if (cont.isActive) cont.resume(result)
                            }
                        } catch (_: Throwable) {
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                }
                if (loc != null) {
                    return@withContext GeoPoint(loc.latitude, loc.longitude)
                }
            }
        }
        getLastKnownLocation()
    }

    /** Reverse-geocodes the user's current coordinates into a human-readable neighborhood/city label. */
    suspend fun describeLocation(point: GeoPoint): String? = withContext(Dispatchers.IO) {
        try {
            val url = "https://nominatim.openstreetmap.org/reverse?lat=${point.lat}&lon=${point.lon}&format=json&zoom=16"
            val obj = JSONObject(httpGet(url))
            val addr = obj.optJSONObject("address")
            if (addr != null) {
                val area = addr.optString("suburb").ifEmpty {
                    addr.optString("neighbourhood").ifEmpty {
                        addr.optString("road")
                    }
                }
                val city = addr.optString("city").ifEmpty {
                    addr.optString("town").ifEmpty {
                        addr.optString("state_district")
                    }
                }
                val combined = listOf(area, city).filter { it.isNotBlank() }.joinToString(", ")
                if (combined.isNotBlank()) return@withContext combined
            }
            obj.optString("display_name", "").split(",").take(2).joinToString(",").trim().ifEmpty { null }
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun searchPlaces(query: String, origin: GeoPoint?): Pair<List<PlaceResult>, Boolean> =
        withContext(Dispatchers.IO) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return@withContext emptyList<PlaceResult>() to false
            try {
                val encoded = URLEncoder.encode(trimmed, "UTF-8")
                var arr = JSONArray()
                if (origin != null) {
                    // Try tight local 6km bounding box first, then 25km, so results are genuinely nearby.
                    for (delta in listOf(0.055, 0.22)) {
                        val viewbox = "${origin.lon - delta},${origin.lat + delta},${origin.lon + delta},${origin.lat - delta}"
                        val url = "https://nominatim.openstreetmap.org/search?q=$encoded&format=json&limit=6&viewbox=$viewbox&bounded=1"
                        arr = JSONArray(httpGet(url))
                        if (arr.length() > 0) break
                    }
                }
                if (arr.length() == 0) {
                    val bias = if (origin != null) {
                        val d = 0.25
                        "&viewbox=${origin.lon - d},${origin.lat + d},${origin.lon + d},${origin.lat - d}"
                    } else {
                        ""
                    }
                    val url = "https://nominatim.openstreetmap.org/search?q=$encoded&format=json&limit=6$bias"
                    arr = JSONArray(httpGet(url))
                }
                val results = ArrayList<PlaceResult>(arr.length())
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val displayName = obj.optString("display_name", trimmed)
                    val parts = displayName.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    val shortName = parts.firstOrNull() ?: trimmed
                    val subtitle = parts.drop(1).take(2).joinToString(", ")
                    val point = GeoPoint(obj.getDouble("lat"), obj.getDouble("lon"))
                    val dist = origin?.let { AccessibleRouteScorer.haversineMeters(it, point) }
                    results.add(PlaceResult(shortName, subtitle, point, dist))
                }
                if (origin != null) {
                    results.sortBy { it.distanceMeters ?: Int.MAX_VALUE }
                }
                results to false
            } catch (_: Throwable) {
                // Offline fallback so search remains useful without internet.
                val fallbackOrigin = origin ?: GeoPoint(12.9716, 77.5946)
                val offlineTarget = GeoPoint(fallbackOrigin.lat + 0.0042, fallbackOrigin.lon + 0.0028)
                val fallback = listOf(
                    PlaceResult(
                        name = trimmed,
                        subtitle = "Offline planning estimate · internet unavailable",
                        location = offlineTarget,
                        distanceMeters = AccessibleRouteScorer.haversineMeters(fallbackOrigin, offlineTarget),
                    ),
                )
                fallback to true
            }
        }

    suspend fun planLowObstaclePaths(
        origin: GeoPoint?,
        destination: PlaceResult,
    ): List<AccessibleRouteOption> = withContext(Dispatchers.IO) {
        val start = origin ?: GeoPoint(destination.location.lat - 0.004, destination.location.lon - 0.002)
        try {
            val url =
                "https://router.project-osrm.org/route/v1/foot/" +
                    "${start.lon},${start.lat};${destination.location.lon},${destination.location.lat}" +
                    "?alternatives=true&steps=true&overview=false"
            val root = JSONObject(httpGet(url))
            val routes = root.optJSONArray("routes") ?: return@withContext buildOfflineOptions(start, destination)
            if (routes.length() == 0) return@withContext buildOfflineOptions(start, destination)

            val parsed = ArrayList<AccessibleRouteOption>(routes.length())
            for (rIdx in 0 until routes.length()) {
                val route = routes.getJSONObject(rIdx)
                val distM = route.optDouble("distance", 0.0).roundToInt().coerceAtLeast(10)
                val durMin = (route.optDouble("duration", 60.0) / 60.0).roundToInt().coerceAtLeast(1)
                val legs = route.optJSONArray("legs")
                val steps = ArrayList<RouteStep>()
                val streets = ArrayList<String>()

                if (legs != null && legs.length() > 0) {
                    val rawSteps = legs.getJSONObject(0).optJSONArray("steps")
                    if (rawSteps != null) {
                        for (sIdx in 0 until rawSteps.length()) {
                            val st = rawSteps.getJSONObject(sIdx)
                            val name = st.optString("name", "").trim()
                            if (name.isNotEmpty()) streets.add(name)
                            val stepDist = st.optDouble("distance", 0.0).roundToInt()
                            val maneuver = st.optJSONObject("maneuver")
                            val type = maneuver?.optString("type", "continue") ?: "continue"
                            val modifier = maneuver?.optString("modifier", "") ?: ""
                            val instruction = formatStepInstruction(type, modifier, name)
                            val caution = if (type == "roundabout" || name.lowercase().contains("main")) {
                                "Busier intersection — pause and listen before crossing"
                            } else {
                                null
                            }
                            steps.add(RouteStep(instruction, stepDist, caution))
                        }
                    }
                }

                val (score, crossings, highlights) = AccessibleRouteScorer.scoreRoute(distM, steps, streets)
                parsed.add(
                    AccessibleRouteOption(
                        id = "osrm-$rIdx",
                        title = "Walking Route ${rIdx + 1}",
                        subtitle = if (streets.isNotEmpty()) {
                            "Via ${streets.distinct().take(2).joinToString(" → ")}"
                        } else {
                            "Pedestrian corridor to ${destination.name}"
                        },
                        distanceMeters = distM,
                        durationMinutes = durMin,
                        riskScore = score,
                        riskLevel = AccessibleRouteScorer.riskLevelFor(score),
                        crossingCount = crossings,
                        turnCount = steps.size,
                        safetyHighlights = highlights,
                        steps = steps.take(12),
                        isOfflineEstimate = false,
                    ),
                )
            }
            AccessibleRouteScorer.rankAndMarkRecommended(parsed)
        } catch (_: Throwable) {
            buildOfflineOptions(start, destination)
        }
    }

    private fun formatStepInstruction(type: String, modifier: String, street: String): String {
        val onStreet = if (street.isNotEmpty()) " onto $street" else ""
        return when (type) {
            "depart" -> "Head ${modifier.ifEmpty { "forward" }}$onStreet"
            "arrive" -> "Arrive at destination${if (modifier.isNotEmpty()) " on your $modifier" else ""}"
            "turn" -> "Turn ${modifier.ifEmpty { "ahead" }}$onStreet"
            "roundabout" -> "Navigate roundabout carefully$onStreet"
            "fork" -> "Keep ${modifier.ifEmpty { "straight" }} at fork$onStreet"
            else -> "Continue ${modifier.ifEmpty { "straight" }}$onStreet"
        }
    }

    private fun buildOfflineOptions(
        start: GeoPoint,
        destination: PlaceResult,
    ): List<AccessibleRouteOption> {
        val straightM = AccessibleRouteScorer.haversineMeters(start, destination.location).coerceAtLeast(180)
        val safeM = (straightM * 1.15f).roundToInt()
        val safeMin = (safeM / 70f).roundToInt().coerceAtLeast(2)
        val directMin = (straightM / 75f).roundToInt().coerceAtLeast(2)

        val calmSteps = listOf(
            RouteStep("Follow inner sidewalk away from curb edge", (safeM * 0.45f).roundToInt()),
            RouteStep(
                "Cross at signalized intersection when traffic clears",
                (safeM * 0.15f).roundToInt(),
                cautionNote = "Use audible pedestrian signal & white cane",
            ),
            RouteStep("Continue along quieter side lane toward ${destination.name}", (safeM * 0.40f).roundToInt()),
        )
        val directSteps = listOf(
            RouteStep(
                "Follow direct main road corridor toward ${destination.name}",
                straightM,
                cautionNote = "Higher likelihood of parked vehicles, poles, and driveways",
            ),
        )

        return listOf(
            AccessibleRouteOption(
                id = "offline-calm",
                title = "Low-Obstacle Path (Recommended)",
                subtitle = "Sidewalk-first corridor · offline O&M estimate",
                distanceMeters = safeM,
                durationMinutes = safeMin,
                riskScore = 24,
                riskLevel = ObstacleRiskLevel.LOW,
                crossingCount = 1,
                turnCount = 2,
                safetyHighlights = listOf(
                    "Prioritizes inner sidewalks and quieter side lanes",
                    "Avoids dense main-road clutter and multi-lane crossings",
                    "Connect to internet for live street-level OSM routing",
                ),
                steps = calmSteps,
                isRecommended = true,
                isOfflineEstimate = true,
            ),
            AccessibleRouteOption(
                id = "offline-direct",
                title = "Direct Main-Road Path",
                subtitle = "Shorter distance · higher obstacle density",
                distanceMeters = straightM,
                durationMinutes = directMin,
                riskScore = 66,
                riskLevel = ObstacleRiskLevel.HIGH,
                crossingCount = 3,
                turnCount = 1,
                safetyHighlights = listOf(
                    "Shorter walk but higher pedestrian/pole/curb clutter",
                    "More driveway and main-road crossings",
                ),
                steps = directSteps,
                isRecommended = false,
                isOfflineEstimate = true,
            ),
        )
    }

    private fun httpGet(urlString: String): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5_000
            readTimeout = 5_000
            setRequestProperty("User-Agent", "eyePhone-Iris-Android/0.1.2 (accessibility-companion)")
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
