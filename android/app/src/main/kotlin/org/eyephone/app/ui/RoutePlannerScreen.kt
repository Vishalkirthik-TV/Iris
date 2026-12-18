package org.eyephone.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import org.eyephone.app.routing.AccessibleRouteOption
import org.eyephone.app.routing.AccessibleRoutePlanner
import org.eyephone.app.routing.GeoPoint
import org.eyephone.app.routing.LiveNavUiState
import org.eyephone.app.routing.ObstacleRiskLevel
import org.eyephone.app.routing.PlaceResult
import org.eyephone.core.tracker.ListTargetKind
import org.eyephone.core.tracker.NavGuidanceMode
import org.eyephone.core.tracker.TurnDirection

sealed interface RouteVoiceAction {
    data class SelectItem(
        val index: Int,
        val kind: ListTargetKind = ListTargetKind.AUTO,
        val startImmediately: Boolean = false,
    ) : RouteVoiceAction
    data object SelectSafest : RouteVoiceAction
    data object ReadOptions : RouteVoiceAction
    data object StartSelected : RouteVoiceAction
}

@Composable
internal fun RoutePlannerScreen(
    planner: AccessibleRoutePlanner,
    navState: LiveNavUiState,
    hasLocationPermission: Boolean,
    externalSearchQuery: String?,
    onConsumeExternalSearch: () -> Unit,
    pendingVoiceAction: Pair<Int, RouteVoiceAction>?,
    onConsumeVoiceAction: () -> Unit,
    onSpeakFeedback: (String) -> Unit,
    isVisionReflexActive: Boolean,
    visionObstacleMessage: String,
    locationRefreshNonce: Int,
    onRequestLocationPermission: () -> Unit,
    onLaunchVoiceDestination: () -> Unit,
    onStartRouteNavigation: (String, AccessibleRouteOption, GeoPoint?) -> Unit,
    onStopRouteNavigation: () -> Unit,
    onSetNavGuidanceMode: (NavGuidanceMode) -> Unit,
    onTestDirectionHaptic: (TurnDirection) -> Unit,
    onWalkWithIris: (destinationName: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var query by remember { mutableStateOf("") }
    var searchFocused by remember { mutableStateOf(false) }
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

    LaunchedEffect(hasLocationPermission, locationRefreshNonce) {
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

    LaunchedEffect(externalSearchQuery) {
        if (!externalSearchQuery.isNullOrBlank()) {
            val q = externalSearchQuery
            onConsumeExternalSearch()
            runSearch(q)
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

    LaunchedEffect(pendingVoiceAction) {
        val action = pendingVoiceAction?.second ?: return@LaunchedEffect
        onConsumeVoiceAction()
        when (action) {
            is RouteVoiceAction.SelectItem -> {
                val pickDestination = action.kind == ListTargetKind.DESTINATION ||
                    (action.kind == ListTargetKind.AUTO && selectedPlace == null && places.isNotEmpty())
                if (pickDestination) {
                    if (places.isEmpty()) {
                        onSpeakFeedback("No destinations found yet. Say search for a place first.")
                    } else {
                        val idx = if (action.index == -1) places.lastIndex else action.index - 1
                        if (idx in places.indices) {
                            val chosen = places[idx]
                            selectPlace(chosen)
                            onSpeakFeedback("Selected destination ${idx + 1}, ${chosen.name}. Planning low-obstacle routes.")
                        } else {
                            onSpeakFeedback("There are only ${places.size} destinations listed.")
                        }
                    }
                } else if (routeOptions.isNotEmpty()) {
                    val idx = if (action.index == -1) routeOptions.lastIndex else action.index - 1
                    if (idx in routeOptions.indices) {
                        val chosen = routeOptions[idx]
                        expandedRouteId = chosen.id
                        if (action.startImmediately) {
                            val destName = selectedPlace?.name ?: query.ifBlank { chosen.title }
                            onStartRouteNavigation(destName, chosen, origin)
                            onSpeakFeedback("Starting route ${idx + 1}, ${chosen.title}, to $destName.")
                        } else {
                            onSpeakFeedback("Selected route ${idx + 1}, ${chosen.title}, ${chosen.riskLevel.label}. Say start navigation to begin.")
                        }
                    } else {
                        onSpeakFeedback("There are only ${routeOptions.size} routes available.")
                    }
                } else {
                    onSpeakFeedback("No destinations or routes are listed yet. Say search for bus stop or pharmacy.")
                }
            }
            RouteVoiceAction.SelectSafest -> {
                val safest = routeOptions.minByOrNull { it.riskScore }
                if (safest != null) {
                    expandedRouteId = safest.id
                    onSpeakFeedback("Selected the safest route, ${safest.title}, ${safest.riskLevel.label}. Say start navigation to begin.")
                } else if (places.isNotEmpty() && selectedPlace == null) {
                    val first = places.first()
                    selectPlace(first)
                    onSpeakFeedback("Selected ${first.name} and finding the safest route.")
                } else {
                    onSpeakFeedback("No routes loaded yet. Search for a destination first.")
                }
            }
            RouteVoiceAction.ReadOptions -> {
                if (selectedPlace == null && places.isNotEmpty()) {
                    val summary = places.take(5).mapIndexed { i, p -> "${i + 1}. ${p.name}" }.joinToString(". ")
                    onSpeakFeedback("Found ${places.size} destinations. $summary. Say select the first, second, or third destination.")
                } else if (routeOptions.isNotEmpty()) {
                    val summary = routeOptions.take(5).mapIndexed { i, r ->
                        "${i + 1}. ${r.title}, ${r.riskLevel.label}"
                    }.joinToString(". ")
                    onSpeakFeedback("Found ${routeOptions.size} routes. $summary. Say select a route or pick the safest route.")
                } else {
                    onSpeakFeedback("No destinations or routes are loaded yet. Say search for bus stop, pharmacy, or any place.")
                }
            }
            RouteVoiceAction.StartSelected -> {
                val chosen = routeOptions.firstOrNull { it.id == expandedRouteId } ?: routeOptions.firstOrNull()
                if (chosen != null) {
                    val destName = selectedPlace?.name ?: query.ifBlank { chosen.title }
                    onStartRouteNavigation(destName, chosen, origin)
                    onSpeakFeedback("Starting turn-by-turn navigation to $destName.")
                } else {
                    onSpeakFeedback("Please select a destination first before starting navigation.")
                }
            }
        }
    }

    val quickQueries = remember { listOf("Pharmacy", "Bus Stop", "Grocery Store", "Park", "Hospital") }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "routes_header") {
            Column(
                modifier = Modifier.semantics { heading() },
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = "Safe Routes",
                    color = IrisPalette.TextPrimary,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.7).sp,
                )
                Text(
                    text = "Press Vol+ to speak · Voice & haptic turn-by-turn",
                    color = IrisPalette.TextSecondary,
                    fontSize = 13.sp,
                )
            }
        }

        // Primary Voice Search Card with Cyan border & solid Cyan VOL+ pill
        item(key = "voice_nav_hero") {
            TactileGlassButton(
                onClick = onLaunchVoiceDestination,
                contentDescriptionText = "Speak destination to start turn-by-turn walking navigation, or press Volume Up button",
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 16.dp,
                tint = IrisPalette.GlassBase,
                glowAccent = IrisPalette.Cyan,
                contentPadding = 16.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = if (navState.isSearchingVoice) "Finding Route…" else "Speak Where To Go",
                            color = IrisPalette.TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Press side Vol+ or tap here",
                            color = IrisPalette.TextSecondary,
                            fontSize = 13.sp,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                androidx.compose.ui.graphics.Brush.verticalGradient(
                                    listOf(IrisPalette.CyanTop, IrisPalette.CyanBottom),
                                ),
                            )
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = "VOL+",
                            color = IrisPalette.TextOnBrand,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.6.sp,
                        )
                    }
                }
            }
        }

        // iOS-style Sliding Segmented Control for Guidance Preference
        item(key = "nav_guidance_mode") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "GUIDANCE PREFERENCE",
                    color = IrisPalette.TextTertiary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(IrisPalette.GlassBase)
                        .border(1.dp, IrisPalette.HairlineBorder, RoundedCornerShape(12.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    NavGuidanceMode.entries.forEach { mode ->
                        val selected = navState.guidanceMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (selected) IrisPalette.TertiaryFill else Color.Transparent)
                                .border(
                                    width = if (selected) 1.dp else 0.dp,
                                    color = if (selected) IrisPalette.HairlineBorder else Color.Transparent,
                                    shape = RoundedCornerShape(9.dp),
                                )
                                .semantics {
                                    contentDescription = "Select navigation guidance mode: ${mode.label}"
                                    stateDescription = if (selected) "Selected" else "Not selected"
                                }
                                .clickable(role = Role.Tab) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSetNavGuidanceMode(mode)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = mode.shortLabel,
                                color = if (selected) IrisPalette.TextPrimary else IrisPalette.TextSecondary,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }

        // Active Turn-by-Turn Live Navigation Card
        if (navState.isNavigating || navState.isSearchingVoice || navState.currentCue != null) {
            item(key = "active_live_nav_card") {
                val cue = navState.currentCue
                val navAccent = when (cue?.turnDirection) {
                    TurnDirection.LEFT, TurnDirection.SLIGHT_LEFT -> IrisPalette.Cyan
                    TurnDirection.RIGHT, TurnDirection.SLIGHT_RIGHT -> IrisPalette.Indigo
                    TurnDirection.TURN_AROUND -> IrisPalette.Coral
                    TurnDirection.ARRIVED -> IrisPalette.Mint
                    else -> IrisPalette.Mint
                }
                LiquidGlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = cue?.spokenMessage ?: navState.statusMessage ?: "Live navigation active"
                        },
                    cornerRadius = 16.dp,
                    tint = IrisPalette.GlassElevated,
                    accentBorder = navAccent,
                    contentPadding = 16.dp,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlassBadge(
                                text = cue?.turnDirection?.label?.uppercase() ?: "ROUTING",
                                color = navAccent,
                            )
                            Text(
                                text = navState.destinationName ?: navState.spokenQuery.orEmpty(),
                                color = IrisPalette.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }

                        Text(
                            text = cue?.displayHeadline ?: navState.statusMessage ?: "Locking GPS & compass…",
                            color = IrisPalette.TextPrimary,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                        )

                        if (cue != null) {
                            Text(
                                text = cue.spokenMessage,
                                color = IrisPalette.TextSecondary,
                                fontSize = 13.sp,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                MetricChip("Remaining", "${cue.totalRemainingMeters} m", Modifier.weight(1f))
                                MetricChip("Step", "${cue.stepIndex + 1}/${cue.totalSteps}", Modifier.weight(1f))
                                MetricChip("Heading", "${navState.headingDeg.roundToInt()}°", Modifier.weight(1f))
                            }
                        }

                        // Live 3-Model Vision Shield (YOLO11n + MiDaS + DeepLabV3) running alongside turn-by-turn nav
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(IrisPalette.TertiaryFill)
                                .border(
                                    1.dp,
                                    if (isVisionReflexActive) IrisPalette.Mint.copy(alpha = 0.45f) else IrisPalette.HairlineBorder,
                                    RoundedCornerShape(12.dp),
                                )
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = if (isVisionReflexActive) {
                                        "3-MODEL OBSTACLE SHIELD · ACTIVE"
                                    } else {
                                        "3-MODEL OBSTACLE SHIELD · STANDBY"
                                    },
                                    color = if (isVisionReflexActive) IrisPalette.Mint else IrisPalette.TextTertiary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.6.sp,
                                )
                                Text(
                                    text = if (isVisionReflexActive) {
                                        visionObstacleMessage
                                    } else {
                                        "Grant camera permission or tap Open Iris Camera"
                                    },
                                    color = IrisPalette.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            TactileGradientButton(
                                onClick = onStopRouteNavigation,
                                contentDescriptionText = "Stop active turn-by-turn navigation",
                                topColor = IrisPalette.CoralTop,
                                bottomColor = IrisPalette.CoralBottom,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp),
                                cornerRadius = 12.dp,
                                contentPadding = 10.dp,
                            ) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text("Stop Nav", color = IrisPalette.TextOnBrand, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            TactileGradientButton(
                                onClick = { onWalkWithIris(navState.destinationName ?: "Destination") },
                                contentDescriptionText = "Open Iris obstacle camera while continuing turn-by-turn navigation",
                                topColor = IrisPalette.MintTop,
                                bottomColor = IrisPalette.MintBottom,
                                modifier = Modifier
                                    .weight(1.3f)
                                    .height(48.dp),
                                cornerRadius = 12.dp,
                                contentPadding = 10.dp,
                            ) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text("Open Iris Camera", color = IrisPalette.TextOnBrand, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3-Column Directional Vibrations Bento Tester
        item(key = "haptic_legend_test") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "DIRECTIONAL VIBRATIONS (TAP TO FEEL)",
                    color = IrisPalette.TextTertiary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TactileGlassButton(
                        onClick = { onTestDirectionHaptic(TurnDirection.LEFT) },
                        contentDescriptionText = "Feel left turn vibration: two quick taps",
                        modifier = Modifier
                            .weight(1f)
                            .height(74.dp),
                        cornerRadius = 14.dp,
                        tint = IrisPalette.GlassBase,
                        contentPadding = 10.dp,
                    ) {
                        Column(
                            Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text("Left", color = IrisPalette.Cyan, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text("2 quick taps", color = IrisPalette.TextSecondary, fontSize = 11.sp)
                        }
                    }
                    TactileGlassButton(
                        onClick = { onTestDirectionHaptic(TurnDirection.STRAIGHT) },
                        contentDescriptionText = "Feel straight vibration: one soft tap",
                        modifier = Modifier
                            .weight(1f)
                            .height(74.dp),
                        cornerRadius = 14.dp,
                        tint = IrisPalette.GlassBase,
                        contentPadding = 10.dp,
                    ) {
                        Column(
                            Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text("Straight", color = IrisPalette.Mint, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text("1 soft tap", color = IrisPalette.TextSecondary, fontSize = 11.sp)
                        }
                    }
                    TactileGlassButton(
                        onClick = { onTestDirectionHaptic(TurnDirection.RIGHT) },
                        contentDescriptionText = "Feel right turn vibration: one long then short tap",
                        modifier = Modifier
                            .weight(1f)
                            .height(74.dp),
                        cornerRadius = 14.dp,
                        tint = IrisPalette.GlassBase,
                        contentPadding = 10.dp,
                    ) {
                        Column(
                            Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text("Right", color = IrisPalette.Indigo, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Text("Long + short", color = IrisPalette.TextSecondary, fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        // Live GPS Status Row
        item(key = "location_status") {
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 14.dp,
                tint = IrisPalette.GlassBase,
                accentBorder = if (origin != null) IrisPalette.Mint.copy(alpha = 0.5f) else null,
                contentPadding = 12.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PulsingStatusDot(
                            color = if (origin != null) IrisPalette.Mint else IrisPalette.Indigo,
                            isPulsing = locating,
                            size = 8.dp,
                        )
                        Text(
                            text = when {
                                locating -> "Locating your position…"
                                locationLabel != null -> "Near $locationLabel"
                                hasLocationPermission -> "GPS signal pending"
                                else -> "Location permission off"
                            },
                            color = IrisPalette.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    if (!hasLocationPermission) {
                        TactileGlassButton(
                            onClick = onRequestLocationPermission,
                            contentDescriptionText = "Grant location permission for nearby place search",
                            cornerRadius = 10.dp,
                            contentPadding = 10.dp,
                        ) {
                            Text("Enable", color = IrisPalette.Cyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        TactileGlassButton(
                            onClick = { refreshLocation() },
                            contentDescriptionText = "Refresh current GPS location",
                            cornerRadius = 10.dp,
                            contentPadding = 10.dp,
                        ) {
                            Text(if (locating) "…" else "Refresh", color = IrisPalette.Cyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // Manual Search Row with Solid Cyan Gradient Search Button
        item(key = "search_bar") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(IrisPalette.TertiaryFill)
                        .border(
                            width = if (searchFocused) 1.5.dp else 1.dp,
                            color = if (searchFocused) IrisPalette.Cyan else IrisPalette.HairlineBorder,
                            shape = RoundedCornerShape(12.dp),
                        )
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Search destination (e.g., Metro)",
                            color = IrisPalette.TextTertiary,
                            fontSize = 14.sp,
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
                            .onFocusChanged { searchFocused = it.isFocused }
                            .semantics { contentDescription = "Destination search input" },
                    )
                }

                TactileGradientButton(
                    onClick = { runSearch(query) },
                    contentDescriptionText = "Search destination for low obstacle walking routes",
                    topColor = IrisPalette.CyanTop,
                    bottomColor = IrisPalette.CyanBottom,
                    modifier = Modifier.height(50.dp),
                    cornerRadius = 12.dp,
                    contentPadding = 14.dp,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = if (searching) "…" else "Search",
                            color = IrisPalette.TextOnBrand,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }

        // Quick Pill Chips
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
                        tint = IrisPalette.TertiaryFill,
                        contentPadding = 10.dp,
                    ) {
                        Text(
                            text = preset,
                            color = IrisPalette.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 6.dp),
                        )
                    }
                }
            }
        }

        if (searching || planning) {
            item(key = "loading_state") {
                LiquidGlassCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 14.dp) {
                    Text(
                        text = if (searching) "Searching nearby places…" else "Scoring pedestrian paths for obstacle avoidance…",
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
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                )
            }
            items(places, key = { "${it.name}_${it.location.lat}_${it.location.lon}" }) { place ->
                TactileGlassButton(
                    onClick = { selectPlace(place) },
                    contentDescriptionText = "Select destination ${place.name}. ${place.subtitle}",
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 14.dp,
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
                            Text(
                                text = label,
                                color = IrisPalette.Cyan,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                            )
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
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                        )
                        if (offlineMode) {
                            Text("Offline O&M corridor estimate", color = IrisPalette.Amber, fontSize = 12.sp)
                        }
                    }
                    TactileGlassButton(
                        onClick = {
                            selectedPlace = null
                            routeOptions = emptyList()
                        },
                        contentDescriptionText = "Change destination",
                        cornerRadius = 10.dp,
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
                cornerRadius = 16.dp,
                tint = if (option.isRecommended) IrisPalette.GlassElevated else IrisPalette.GlassBase,
                accentBorder = if (option.isRecommended) riskAccent else null,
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
                            fontFamily = FontFamily.Monospace,
                        )
                    }

                    Text(
                        text = option.title,
                        color = IrisPalette.TextPrimary,
                        fontSize = 17.sp,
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
                            Text("• $tip", color = IrisPalette.TextSecondary, fontSize = 12.sp, lineHeight = 17.sp)
                        }
                    }

                    if (expanded && option.steps.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(IrisPalette.TertiaryFill)
                                .border(1.dp, IrisPalette.HairlineBorder, RoundedCornerShape(12.dp))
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
                                        Text("Caution: $note", color = IrisPalette.Amber, fontSize = 12.sp)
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
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            cornerRadius = 12.dp,
                            contentPadding = 10.dp,
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (expanded) "Hide Steps" else "View Steps",
                                    color = IrisPalette.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }

                        TactileGradientButton(
                            onClick = {
                                onStartRouteNavigation(selectedPlace?.name ?: "Destination", option, origin)
                            },
                            contentDescriptionText = "Start live voice and vibration turn-by-turn navigation for this path",
                            topColor = IrisPalette.MintTop,
                            bottomColor = IrisPalette.MintBottom,
                            modifier = Modifier
                                .weight(1.4f)
                                .height(48.dp),
                            cornerRadius = 12.dp,
                            contentPadding = 10.dp,
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Start Turn-by-Turn",
                                    color = IrisPalette.TextOnBrand,
                                    fontSize = 14.sp,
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
                    cornerRadius = 16.dp,
                    contentPadding = 16.dp,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "How Low-Obstacle Routing Works",
                            color = IrisPalette.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Compare pedestrian corridors by crossings, sidewalks, and turn simplicity. Always pair with your white cane and live Iris reflex detection.",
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
