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
import org.eyephone.core.tracker.NavWaypoint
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
    val waypoints: List<NavWaypoint> = emptyList(),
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
            val effectiveOrigin = origin ?: getLastKnownLocation()
            val explicitCityQuery = trimmed.contains(",") || trimmed.lowercase().contains(" in ")
            val maxNearbyMeters = if (explicitCityQuery) 120_000 else 35_000
            try {
                val encoded = URLEncoder.encode(trimmed, "UTF-8")
                val combined = ArrayList<PlaceResult>(12)

                // 1. Primary: Photon (OpenStreetMap's native lat/lon-biased geocoder) for accurate nearby POIs.
                if (effectiveOrigin != null) {
                    try {
                        val photonUrl =
                            "https://photon.komoot.io/api/?q=$encoded&lat=${effectiveOrigin.lat}&lon=${effectiveOrigin.lon}&limit=10"
                        val root = JSONObject(httpGet(photonUrl))
                        val features = root.optJSONArray("features")
                        if (features != null) {
                            for (i in 0 until features.length()) {
                                val f = features.getJSONObject(i)
                                val coords = f.optJSONObject("geometry")?.optJSONArray("coordinates") ?: continue
                                if (coords.length() < 2) continue
                                val pt = GeoPoint(coords.getDouble(1), coords.getDouble(0))
                                val props = f.optJSONObject("properties")
                                val name = props?.optString("name")?.takeIf { it.isNotBlank() }
                                    ?: props?.optString("street")?.takeIf { it.isNotBlank() }
                                    ?: trimmed
                                val sub = listOfNotNull(
                                    props?.optString("street")?.takeIf { it.isNotBlank() && it != name },
                                    props?.optString("district")?.takeIf { it.isNotBlank() },
                                    props?.optString("city")?.takeIf { it.isNotBlank() },
                                    props?.optString("state")?.takeIf { it.isNotBlank() },
                                ).take(2).joinToString(", ")
                                val dist = AccessibleRouteScorer.haversineMeters(effectiveOrigin, pt)
                                if (dist <= maxNearbyMeters) {
                                    combined.add(PlaceResult(name, sub, pt, dist))
                                }
                            }
                        }
                    } catch (_: Throwable) {
                        // Fall through cleanly to bounded Nominatim.
                    }
                }

                // 2. Secondary: Strictly bounded Nominatim (6 km -> 25 km) around current location.
                if (combined.size < 3 && effectiveOrigin != null) {
                    for (delta in listOf(0.055, 0.22)) {
                        val viewbox =
                            "${effectiveOrigin.lon - delta},${effectiveOrigin.lat + delta},${effectiveOrigin.lon + delta},${effectiveOrigin.lat - delta}"
                        val url =
                            "https://nominatim.openstreetmap.org/search?q=$encoded&format=json&limit=8&viewbox=$viewbox&bounded=1"
                        val arr = JSONArray(httpGet(url))
                        parseNominatimArray(arr, trimmed, effectiveOrigin, maxNearbyMeters, combined)
                        if (combined.isNotEmpty()) break
                    }
                }

                // 3. Only use unbounded Nominatim when no GPS origin is available OR the user named a specific city.
                if (combined.isEmpty() && (effectiveOrigin == null || explicitCityQuery)) {
                    val url = "https://nominatim.openstreetmap.org/search?q=$encoded&format=json&limit=6"
                    val arr = JSONArray(httpGet(url))
                    parseNominatimArray(arr, trimmed, effectiveOrigin, Int.MAX_VALUE, combined)
                }

                // Deduplicate very close duplicates (~50m) and sort strictly closest-first.
                val deduped = ArrayList<PlaceResult>(combined.size)
                val sorted = if (effectiveOrigin != null) {
                    combined.sortedBy { it.distanceMeters ?: Int.MAX_VALUE }
                } else {
                    combined
                }
                for (item in sorted) {
                    val duplicate = deduped.any { existing ->
                        existing.name.equals(item.name, ignoreCase = true) &&
                            AccessibleRouteScorer.haversineMeters(existing.location, item.location) < 60
                    }
                    if (!duplicate) deduped.add(item)
                    if (deduped.size >= 6) break
                }
                deduped to false
            } catch (_: Throwable) {
                // Offline fallback so search remains useful without internet.
                val fallbackOrigin = effectiveOrigin ?: GeoPoint(12.9716, 77.5946)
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

    private fun parseNominatimArray(
        arr: JSONArray,
        fallbackName: String,
        origin: GeoPoint?,
        maxDistanceMeters: Int,
        out: MutableList<PlaceResult>,
    ) {
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val displayName = obj.optString("display_name", fallbackName)
            val parts = displayName.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            val shortName = parts.firstOrNull() ?: fallbackName
            val subtitle = parts.drop(1).take(2).joinToString(", ")
            val point = GeoPoint(obj.getDouble("lat"), obj.getDouble("lon"))
            val dist = origin?.let { AccessibleRouteScorer.haversineMeters(it, point) }
            if (dist == null || dist <= maxDistanceMeters) {
                out.add(PlaceResult(shortName, subtitle, point, dist))
            }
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
                val waypoints = ArrayList<NavWaypoint>()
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
                            val locArr = maneuver?.optJSONArray("location")
                            if (locArr != null && locArr.length() >= 2) {
                                val wpLon = locArr.optDouble(0, destination.location.lon)
                                val wpLat = locArr.optDouble(1, destination.location.lat)
                                // Skip the very first "depart" point at user's feet so navigation targets the next turn.
                                if (sIdx > 0 || rawSteps.length() == 1) {
                                    waypoints.add(NavWaypoint(wpLat, wpLon, instruction, stepDist, caution))
                                }
                            }
                        }
                    }
                }
                if (waypoints.isEmpty()) {
                    waypoints.add(
                        NavWaypoint(
                            lat = destination.location.lat,
                            lon = destination.location.lon,
                            instruction = "Arrive at ${destination.name}",
                            distanceMeters = distM,
                        ),
                    )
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
                        waypoints = waypoints,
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
                waypoints = listOf(
                    NavWaypoint(
                        lat = (start.lat + destination.location.lat) * 0.5,
                        lon = (start.lon + destination.location.lon) * 0.5,
                        instruction = "Continue along calmer sidewalk toward ${destination.name}",
                        distanceMeters = safeM / 2,
                    ),
                    NavWaypoint(
                        lat = destination.location.lat,
                        lon = destination.location.lon,
                        instruction = "Arrive at ${destination.name}",
                        distanceMeters = safeM / 2,
                    ),
                ),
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
                waypoints = listOf(
                    NavWaypoint(
                        lat = destination.location.lat,
                        lon = destination.location.lon,
                        instruction = "Arrive at ${destination.name}",
                        distanceMeters = straightM,
                    ),
                ),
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
