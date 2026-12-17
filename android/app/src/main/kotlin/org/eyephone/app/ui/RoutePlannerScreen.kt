package org.eyephone.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.eyephone.app.routing.AccessibleRouteOption
import org.eyephone.app.routing.AccessibleRoutePlanner
import org.eyephone.app.routing.GeoPoint
import org.eyephone.app.routing.ObstacleRiskLevel
import org.eyephone.app.routing.PlaceResult

@Composable
internal fun RoutePlannerScreen(
    planner: AccessibleRoutePlanner,
    hasLocationPermission: Boolean,
    onRequestLocationPermission: () -> Unit,
    onWalkWithIris: (destinationName: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var planning by remember { mutableStateOf(false) }
    var offlineMode by remember { mutableStateOf(false) }
    var places by remember { mutableStateOf<List<PlaceResult>>(emptyList()) }
    var selectedPlace by remember { mutableStateOf<PlaceResult?>(null) }
    var routeOptions by remember { mutableStateOf<List<AccessibleRouteOption>>(emptyList()) }
    var expandedRouteId by remember { mutableStateOf<String?>(null) }

    var origin by remember { mutableStateOf<GeoPoint?>(null) }
    var locationLabel by remember { mutableStateOf<String?>(null) }
    var locating by remember { mutableStateOf(false) }

    fun refreshLocation() {
        if (!hasLocationPermission) return
        locating = true
        scope.launch {
            val point = planner.fetchCurrentLocation()
            origin = point
            locationLabel = if (point != null) {
                planner.describeLocation(point) ?: "${"%.4f".format(point.lat)}, ${"%.4f".format(point.lon)}"
            } else {
                null
            }
            locating = false
        }
    }

    LaunchedEffect(hasLocationPermission) {
        if (hasLocationPermission) {
            refreshLocation()
        } else {
            origin = null
            locationLabel = null
        }
    }

    fun runSearch(searchText: String) {
        val trimmed = searchText.trim()
        if (trimmed.isEmpty()) return
        query = trimmed
        selectedPlace = null
        routeOptions = emptyList()
        searching = true
        scope.launch {
            val activeOrigin = origin ?: if (hasLocationPermission) {
                planner.fetchCurrentLocation()?.also { pt ->
                    origin = pt
                    locationLabel = planner.describeLocation(pt) ?: "${"%.4f".format(pt.lat)}, ${"%.4f".format(pt.lon)}"
                }
            } else {
                null
            }
            val (found, isOffline) = planner.searchPlaces(trimmed, activeOrigin)
            places = found
            offlineMode = isOffline
            searching = false
            if (found.size == 1) {
                selectedPlace = found.first()
                planning = true
                val options = planner.planLowObstaclePaths(activeOrigin, found.first())
                routeOptions = options
                expandedRouteId = options.firstOrNull()?.id
                planning = false
            }
        }
    }

    fun selectPlace(place: PlaceResult) {
        selectedPlace = place
        planning = true
        scope.launch {
            val options = planner.planLowObstaclePaths(origin, place)
            routeOptions = options
            expandedRouteId = options.firstOrNull()?.id
            planning = false
        }
    }

    val quickQueries = remember { listOf("Pharmacy", "Bus Stop", "Grocery Store", "Park", "Hospital") }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "routes_header") {
            Column(
                modifier = Modifier.semantics { heading() },
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Safe Routes",
                    color = IrisPalette.TextPrimary,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.8).sp,
                )
                Text(
                    text = "Find calmer, lower-obstacle walking corridors",
                    color = IrisPalette.TextSecondary,
                    fontSize = 13.sp,
                )
            }
        }

        item(key = "location_status") {
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp,
                tint = IrisPalette.GlassBase,
                accentBorder = if (origin != null) IrisPalette.Mint.copy(alpha = 0.45f) else IrisPalette.Amber.copy(alpha = 0.45f),
                contentPadding = 12.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = when {
                                locating -> "Locating your position…"
                                locationLabel != null -> "Near $locationLabel"
                                hasLocationPermission -> "GPS Signal Pending"
                                else -> "Location Permission Off"
                            },
                            color = IrisPalette.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = when {
                                origin != null -> "Searching nearby places around your live GPS location"
                                hasLocationPermission -> "Turn on phone Location/GPS and tap Refresh"
                                else -> "Enable GPS to search places near where you are right now"
                            },
                            color = IrisPalette.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                    if (!hasLocationPermission) {
                        TactileGlassButton(
                            onClick = onRequestLocationPermission,
                            contentDescriptionText = "Grant location permission for nearby place search",
                            cornerRadius = 14.dp,
                            glowAccent = IrisPalette.Cyan,
                            contentPadding = 10.dp,
                        ) {
                            Text("Enable", color = IrisPalette.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        TactileGlassButton(
                            onClick = { refreshLocation() },
                            contentDescriptionText = "Refresh current GPS location",
                            cornerRadius = 14.dp,
                            glowAccent = if (origin != null) IrisPalette.Mint else IrisPalette.Cyan,
                            contentPadding = 10.dp,
                        ) {
                            Text(if (locating) "…" else "Refresh", color = IrisPalette.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        item(key = "search_bar") {
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                tint = IrisPalette.GlassElevated,
                accentBorder = IrisPalette.Cyan.copy(alpha = 0.45f),
                contentPadding = 12.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                    ) {
                        if (query.isEmpty()) {
                            Text(
                                text = "Search destination (e.g., Metro, Pharmacy)",
                                color = IrisPalette.TextTertiary,
                                fontSize = 15.sp,
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = IrisPalette.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            cursorBrush = SolidColor(IrisPalette.Cyan),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { runSearch(query) }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics {
                                    contentDescription = "Destination search input"
                                },
                        )
                    }

                    TactileGlassButton(
                        onClick = { runSearch(query) },
                        contentDescriptionText = "Search destination for low obstacle walking routes",
                        cornerRadius = 16.dp,
                        glowAccent = IrisPalette.Cyan,
                        contentPadding = 10.dp,
                    ) {
                        Text(
                            text = if (searching) "…" else "Search",
                            color = IrisPalette.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        item(key = "quick_chips") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                quickQueries.forEach { preset ->
                    TactileGlassButton(
                        onClick = { runSearch(preset) },
                        contentDescriptionText = "Search nearby $preset",
                        cornerRadius = 999.dp,
                        tint = IrisPalette.GlassBase,
                        contentPadding = 10.dp,
                    ) {
                        Text(
                            text = preset,
                            color = IrisPalette.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
            }
        }

        if (searching || planning) {
            item(key = "loading_state") {
                LiquidGlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp) {
                    Text(
                        text = if (searching) "Searching places…" else "Scoring pedestrian paths for obstacle avoidance…",
                        color = IrisPalette.Cyan,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }

        if (places.isNotEmpty() && selectedPlace == null) {
            item(key = "places_heading") {
                Text(
                    text = "SELECT DESTINATION",
                    color = IrisPalette.TextTertiary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp,
                )
            }
            items(places, key = { "${it.name}_${it.location.lat}_${it.location.lon}" }) { place ->
                TactileGlassButton(
                    onClick = { selectPlace(place) },
                    contentDescriptionText = "Select destination ${place.name}. ${place.subtitle}",
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 20.dp,
                    tint = IrisPalette.GlassBase,
                    contentPadding = 14.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = place.name,
                                color = IrisPalette.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (place.subtitle.isNotEmpty()) {
                                Text(
                                    text = place.subtitle,
                                    color = IrisPalette.TextSecondary,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                        place.distanceMeters?.let { d ->
                            val label = if (d >= 1000) "${"%.1f".format(d / 1000f)} km" else "${d} m"
                            Text(label, color = IrisPalette.Cyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        selectedPlace?.let { dest ->
            item(key = "selected_dest_banner") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "PATHS TO ${dest.name.uppercase()}",
                            color = IrisPalette.TextTertiary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.8.sp,
                        )
                        if (offlineMode) {
                            Text(
                                text = "Offline O&M corridor estimate",
                                color = IrisPalette.Amber,
                                fontSize = 12.sp,
                            )
                        }
                    }
                    TactileGlassButton(
                        onClick = {
                            selectedPlace = null
                            routeOptions = emptyList()
                        },
                        contentDescriptionText = "Change destination",
                        cornerRadius = 12.dp,
                        contentPadding = 8.dp,
                    ) {
                        Text("Change", color = IrisPalette.TextSecondary, fontSize = 12.sp)
                    }
                }
            }
        }

        items(routeOptions, key = { it.id }) { option ->
            val riskAccent = when (option.riskLevel) {
                ObstacleRiskLevel.LOW -> IrisPalette.Mint
                ObstacleRiskLevel.MODERATE -> IrisPalette.Amber
                ObstacleRiskLevel.HIGH -> IrisPalette.Coral
            }
            val expanded = expandedRouteId == option.id
            val distLabel = if (option.distanceMeters >= 1000) {
                "${"%.1f".format(option.distanceMeters / 1000f)} km"
            } else {
                "${option.distanceMeters} m"
            }

            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 24.dp,
                tint = if (option.isRecommended) IrisPalette.GlassElevated else IrisPalette.GlassBase,
                accentBorder = if (option.isRecommended) riskAccent.copy(alpha = 0.7f) else null,
                contentPadding = 16.dp,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlassBadge(text = option.riskLevel.label.uppercase(), color = riskAccent)
                        Text(
                            text = "$distLabel · ${option.durationMinutes} min",
                            color = IrisPalette.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    Text(
                        text = option.title,
                        color = IrisPalette.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = option.subtitle,
                        color = IrisPalette.TextSecondary,
                        fontSize = 13.sp,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MetricChip("Risk Score", "${option.riskScore}/100", Modifier.weight(1f))
                        MetricChip("Crossings", "${option.crossingCount}", Modifier.weight(1f))
                        MetricChip("Steps", "${option.turnCount}", Modifier.weight(1f))
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        option.safetyHighlights.forEach { tip ->
                            Text(
                                text = "• $tip",
                                color = IrisPalette.TextSecondary,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                            )
                        }
                    }

                    if (expanded && option.steps.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color.White.copy(alpha = 0.05f))
                                .border(0.75.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "ACCESSIBLE WALKING STEPS",
                                color = IrisPalette.TextTertiary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                            )
                            option.steps.forEachIndexed { idx, step ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "${idx + 1}. ${step.instruction} (${step.distanceMeters} m)",
                                        color = IrisPalette.TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    step.cautionNote?.let { note ->
                                        Text(
                                            text = "Caution: $note",
                                            color = IrisPalette.Amber,
                                            fontSize = 12.sp,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TactileGlassButton(
                            onClick = { expandedRouteId = if (expanded) null else option.id },
                            contentDescriptionText = if (expanded) "Hide walking steps" else "Show walking steps",
                            modifier = Modifier.weight(1f),
                            cornerRadius = 16.dp,
                            contentPadding = 12.dp,
                        ) {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (expanded) "Hide Steps" else "View Steps",
                                    color = IrisPalette.TextSecondary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }

                        TactileGlassButton(
                            onClick = { onWalkWithIris(selectedPlace?.name ?: "Destination") },
                            contentDescriptionText = "Walk this path with Iris live obstacle detection",
                            modifier = Modifier.weight(1.3f),
                            cornerRadius = 16.dp,
                            tint = Color(0xCC0D231D),
                            glowAccent = IrisPalette.Mint,
                            contentPadding = 12.dp,
                        ) {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Walk with Iris",
                                    color = IrisPalette.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (places.isEmpty() && selectedPlace == null && !searching) {
            item(key = "empty_helper") {
                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 22.dp,
                    contentPadding = 16.dp,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "How Low-Obstacle Routing Works",
                            color = IrisPalette.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Search any place above. Iris compares pedestrian routes and recommends the corridor with fewer major road crossings, simpler turns, and calmer walkways. Always pair with your white cane and live Iris reflex detection.",
                            color = IrisPalette.TextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                        )
                    }
                }
            }
        }
    }
}
