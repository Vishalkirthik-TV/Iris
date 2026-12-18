package org.eyephone.app.ui

import android.os.SystemClock
import android.view.ViewGroup
import androidx.camera.core.Preview
import androidx.camera.view.PreviewView
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import org.eyephone.app.AudioAlertMode
import org.eyephone.app.ReflexUiState
import org.eyephone.app.routing.AccessibleRouteOption
import org.eyephone.app.routing.AccessibleRoutePlanner
import org.eyephone.app.routing.GeoPoint
import org.eyephone.app.routing.LiveNavUiState
import org.eyephone.app.touchscreen.TouchscreenMode
import org.eyephone.app.touchscreen.TouchscreenUiState
import org.eyephone.app.voice.VoiceAgentStatus
import org.eyephone.app.voice.VoiceAgentUiState
import org.eyephone.core.perception.DepthView
import org.eyephone.core.perception.DetectorStatus
import org.eyephone.core.perception.SurfaceView
import org.eyephone.core.tracker.DecisionSource
import org.eyephone.core.tracker.HazardSeverity
import org.eyephone.core.tracker.HorizontalSector
import org.eyephone.core.tracker.NavGuidanceMode
import org.eyephone.core.tracker.NavigationDecision
import org.eyephone.core.tracker.Point2D
import org.eyephone.core.tracker.TrackedHazard
import org.eyephone.core.tracker.TurnDirection
import org.eyephone.core.tracker.UserProfile

@Composable
fun EyePhoneScreen(
    depthViews: StateFlow<DepthView?>,
    surfaceViews: StateFlow<SurfaceView?>,
    state: ReflexUiState,
    touchState: TouchscreenUiState,
    navState: LiveNavUiState,
    voiceState: VoiceAgentUiState,
    userProfile: UserProfile,
    showProfileScreen: Boolean,
    showSightedHud: Boolean,
    onToggleSightedHud: () -> Unit,
    onActiveTabChanged: (AppDestination) -> Unit,
    externalRouteSearchQuery: String?,
    onConsumeExternalRouteSearch: () -> Unit,
    pendingRouteVoiceAction: Pair<Int, RouteVoiceAction>?,
    onConsumeRouteVoiceAction: () -> Unit,
    onSpeakRouteFeedback: (String) -> Unit,
    routeLocationRefreshNonce: Int,
    hasMicPermission: Boolean,
    requestedTab: AppDestination?,
    onConsumeRequestedTab: () -> Unit,
    onOpenProfile: () -> Unit,
    onCloseProfile: () -> Unit,
    onSaveProfile: (UserProfile) -> Unit,
    onReadProfileAloud: () -> Unit,
    onToggleHeyIris: () -> Unit,
    onRunVoiceTestCommand: (String) -> Unit,
    touchFingertip: StateFlow<Point2D?>,
    routePlanner: AccessibleRoutePlanner,
    hasLocationPermission: Boolean,
    onRequestPermission: () -> Unit,
    onRequestLocationPermission: () -> Unit,
    onLaunchVoiceDestination: () -> Unit,
    onStartRouteNavigation: (String, AccessibleRouteOption, GeoPoint?) -> Unit,
    onStopRouteNavigation: () -> Unit,
    onSetNavGuidanceMode: (NavGuidanceMode) -> Unit,
    onTestNavDirectionHaptic: (TurnDirection) -> Unit,
    onToggleReflex: (Preview.SurfaceProvider?) -> Unit,
    onStartReflexIfNeeded: (Preview.SurfaceProvider?) -> Unit,
    onCycleAudioMode: () -> Unit,
    onToggleDecisionAudio: () -> Unit,
    onToggleAutoTorch: () -> Unit,
    onPlayCalibrationPing: () -> Unit,
    onStartTouchCamera: (Preview.SurfaceProvider?) -> Unit,
    onStopTouchCamera: () -> Unit,
    onSetTouchMode: (TouchscreenMode) -> Unit,
    onSelectTouchPanel: (String) -> Unit,
    onSelectTouchTarget: (String?) -> Unit,
    onRegisterTouchPanel: (String) -> Unit,
    onAddSampleTouchPanel: () -> Unit,
    onDeleteTouchPanel: (String) -> Unit,
    onToggleTouchSpeech: () -> Unit,
    onSimulateTouchFingertip: (Point2D) -> Unit,
) {
    var currentTab by remember { mutableStateOf(AppDestination.HOME) }
    var showSplash by remember { mutableStateOf(true) }
    var surfaceProvider by remember { mutableStateOf<Preview.SurfaceProvider?>(null) }
    var activeDestinationName by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(requestedTab) {
        if (requestedTab != null) {
            currentTab = requestedTab
            onActiveTabChanged(requestedTab)
            onConsumeRequestedTab()
        }
    }

    val ambientAccent = when {
        !state.isRunning -> IrisPalette.Cyan
        state.navigationDecision?.severity == HazardSeverity.CRITICAL -> IrisPalette.Coral
        state.navigationDecision?.severity == HazardSeverity.URGENT -> IrisPalette.Amber
        else -> IrisPalette.Mint
    }

    LiquidGlassBackdrop(
        isRunning = state.isRunning,
        accentColor = ambientAccent,
    ) {
        // Root flex Column guarantees ZERO overlapping between scrolling content and bottom tab bar.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                if (showProfileScreen) {
                    ProfileScreen(
                        profile = userProfile,
                        voiceState = voiceState,
                        hasMicPermission = hasMicPermission,
                        onBack = onCloseProfile,
                        onSaveProfile = onSaveProfile,
                        onReadProfileAloud = onReadProfileAloud,
                        onToggleHeyIris = onToggleHeyIris,
                        onRunVoiceTestCommand = onRunVoiceTestCommand,
                    )
                } else when (currentTab) {
                    AppDestination.HOME -> HomeTab(
                        state = state,
                        voiceState = voiceState,
                        userProfile = userProfile,
                        ambientAccent = ambientAccent,
                        activeDestinationName = activeDestinationName,
                        onOpenIris = { currentTab = AppDestination.IRIS; onActiveTabChanged(AppDestination.IRIS) },
                        onOpenRoutes = { currentTab = AppDestination.ROUTES; onActiveTabChanged(AppDestination.ROUTES) },
                        onOpenSettings = { currentTab = AppDestination.SETTINGS; onActiveTabChanged(AppDestination.SETTINGS) },
                        onOpenProfile = onOpenProfile,
                        onToggleHeyIris = onToggleHeyIris,
                        onQuickStartIris = {
                            currentTab = AppDestination.IRIS
                            onActiveTabChanged(AppDestination.IRIS)
                            onStartReflexIfNeeded(if (showSightedHud) surfaceProvider else null)
                        },
                    )

                    AppDestination.IRIS -> IrisLiveTab(
                        state = state,
                        depthViews = depthViews,
                        surfaceViews = surfaceViews,
                        ambientAccent = ambientAccent,
                        activeDestinationName = activeDestinationName,
                        showSightedHud = showSightedHud,
                        onToggleSightedHud = onToggleSightedHud,
                        onSurfaceReady = { surfaceProvider = it },
                        onRequestPermission = onRequestPermission,
                        onToggleReflex = { onToggleReflex(if (showSightedHud) surfaceProvider else null) },
                        onClearDestination = { activeDestinationName = null },
                    )

                    AppDestination.ROUTES -> RoutePlannerScreen(
                        planner = routePlanner,
                        navState = navState,
                        hasLocationPermission = hasLocationPermission,
                        externalSearchQuery = externalRouteSearchQuery,
                        onConsumeExternalSearch = onConsumeExternalRouteSearch,
                        pendingVoiceAction = pendingRouteVoiceAction,
                        onConsumeVoiceAction = onConsumeRouteVoiceAction,
                        onSpeakFeedback = onSpeakRouteFeedback,
                        isVisionReflexActive = state.isRunning,
                        visionObstacleMessage = state.navigationDecision?.message ?: "Scanning path ahead…",
                        locationRefreshNonce = routeLocationRefreshNonce,
                        onRequestLocationPermission = onRequestLocationPermission,
                        onLaunchVoiceDestination = onLaunchVoiceDestination,
                        onStartRouteNavigation = { destName, option, origin ->
                            activeDestinationName = destName
                            onStartRouteNavigation(destName, option, origin)
                        },
                        onStopRouteNavigation = onStopRouteNavigation,
                        onSetNavGuidanceMode = onSetNavGuidanceMode,
                        onTestDirectionHaptic = onTestNavDirectionHaptic,
                        onWalkWithIris = { destName ->
                            activeDestinationName = destName
                            currentTab = AppDestination.IRIS
                            onActiveTabChanged(AppDestination.IRIS)
                            onStartReflexIfNeeded(if (showSightedHud) surfaceProvider else null)
                        },
                    )

                    AppDestination.TOUCH -> InvisibleTouchscreenScreen(
                        state = touchState,
                        liveFingertip = touchFingertip,
                        hasCameraPermission = state.hasCameraPermission,
                        onRequestCameraPermission = onRequestPermission,
                        onStartCamera = onStartTouchCamera,
                        onStopCamera = onStopTouchCamera,
                        onSetMode = onSetTouchMode,
                        onSelectPanel = onSelectTouchPanel,
                        onSelectTargetControl = onSelectTouchTarget,
                        onRegisterPanel = onRegisterTouchPanel,
                        onAddSamplePanel = onAddSampleTouchPanel,
                        onDeletePanel = onDeleteTouchPanel,
                        onToggleSpeech = onToggleTouchSpeech,
                        onSimulateFingertip = onSimulateTouchFingertip,
                    )

                    AppDestination.SETTINGS -> SettingsTab(
                        state = state,
                        showSightedHud = showSightedHud,
                        onToggleSightedHud = onToggleSightedHud,
                        onCycleAudioMode = onCycleAudioMode,
                        onToggleDecisionAudio = onToggleDecisionAudio,
                        onToggleAutoTorch = onToggleAutoTorch,
                        onPlayCalibrationPing = onPlayCalibrationPing,
                    )
                }

                // Floating "Hey Iris" command-listening pill across all screens
                if (voiceState.status == VoiceAgentStatus.LISTENING_COMMAND) {
                    LiquidGlassCard(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp, start = 20.dp, end = 20.dp),
                        cornerRadius = 999.dp,
                        tint = Color(0xF00B1F26),
                        accentBorder = IrisPalette.Mint,
                        contentPadding = 10.dp,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(horizontal = 6.dp),
                        ) {
                            PulsingStatusDot(color = IrisPalette.Mint, isPulsing = true, size = 8.dp)
                            Text(
                                text = if (voiceState.liveTranscript.isNotBlank()) {
                                    "Hey Iris · \"${voiceState.liveTranscript}\""
                                } else {
                                    "Hey Iris · Listening…"
                                },
                                color = IrisPalette.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            IrisBottomNavBar(
                current = currentTab,
                isIrisRunning = state.isRunning,
                onSelect = { dest ->
                    onCloseProfile()
                    currentTab = dest
                    onActiveTabChanged(dest)
                },
            )
        }

        if (showSplash) {
            IrisLoadingScreen(onFinished = { showSplash = false })
        }
    }
}

@Composable
private fun HomeTab(
    state: ReflexUiState,
    voiceState: VoiceAgentUiState,
    userProfile: UserProfile,
    ambientAccent: Color,
    activeDestinationName: String?,
    onOpenIris: () -> Unit,
    onOpenRoutes: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenProfile: () -> Unit,
    onToggleHeyIris: () -> Unit,
    onQuickStartIris: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "home_header") {
            BrandHeaderBar(isRunning = state.isRunning, accent = ambientAccent)
        }

        item(key = "home_safety") {
            SafetyCompanionPill()
        }

        // Hey Iris · Voice Agent Card matching mockup
        item(key = "home_voice_profile_card") {
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 16.dp,
                contentPadding = 16.dp,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PulsingStatusDot(
                                color = if (voiceState.status == VoiceAgentStatus.LISTENING_COMMAND) IrisPalette.Mint else IrisPalette.Indigo,
                                isPulsing = voiceState.isListeningEnabled,
                                size = 8.dp,
                            )
                            Text(
                                text = "Hey Iris · Voice Agent",
                                color = IrisPalette.TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        GlassBadge(
                            text = if (voiceState.isListeningEnabled) "LISTENING" else "PAUSED",
                            color = if (voiceState.isListeningEnabled) IrisPalette.Indigo else IrisPalette.TextTertiary,
                        )
                    }

                    Text(
                        text = if (voiceState.liveTranscript.isNotBlank()) {
                            "Heard: \"${voiceState.liveTranscript}\""
                        } else {
                            "Say \"Hey Iris, open my profile\" or \"Hey Iris, read my profile\""
                        },
                        color = IrisPalette.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TactileGlassButton(
                            onClick = onToggleHeyIris,
                            contentDescriptionText = if (voiceState.isListeningEnabled) "Pause Hey Iris listening" else "Start Hey Iris offline listening",
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            cornerRadius = 12.dp,
                            contentPadding = 10.dp,
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (voiceState.isListeningEnabled) "Pause Hey Iris" else "Start Hey Iris",
                                    color = IrisPalette.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        TactileGlassButton(
                            onClick = onOpenProfile,
                            contentDescriptionText = "Open my profile screen",
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            cornerRadius = 12.dp,
                            glowAccent = IrisPalette.Indigo,
                            contentPadding = 10.dp,
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (userProfile.name.isNotBlank()) "Profile · ${userProfile.name}" else "My Profile",
                                    color = IrisPalette.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Solid Tactile Emerald Gradient Hero Card: Launch Iris Vision
        item(key = "home_iris_card") {
            TactileGradientButton(
                onClick = if (state.isRunning) onOpenIris else onQuickStartIris,
                contentDescriptionText = if (state.isRunning) {
                    "Open live Iris camera and obstacle detection"
                } else {
                    "Launch Iris Vision 3-model offline detection and alerts"
                },
                topColor = IrisPalette.MintTop,
                bottomColor = IrisPalette.MintBottom,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(92.dp),
                cornerRadius = 16.dp,
                contentPadding = 18.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = if (state.isRunning) "Iris Vision Active" else "Launch Iris Vision",
                            color = IrisPalette.TextOnBrand,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.4).sp,
                        )
                        Text(
                            text = if (state.isRunning) {
                                state.navigationDecision?.message ?: "Monitoring live obstacles & surfaces"
                            } else {
                                "3-model offline detection & alerts"
                            },
                            color = IrisPalette.TextOnBrand.copy(alpha = 0.78f),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0A241A)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(modifier = Modifier.size(16.dp)) {
                            val path = Path().apply {
                                moveTo(size.width * 0.22f, size.height * 0.14f)
                                lineTo(size.width * 0.86f, size.height * 0.50f)
                                lineTo(size.width * 0.22f, size.height * 0.86f)
                                close()
                            }
                            drawPath(path = path, color = IrisPalette.Mint)
                        }
                    }
                }
            }
        }

        // Safe Routes Shortcut Card with right chevron
        item(key = "home_routes_card") {
            TactileGlassButton(
                onClick = onOpenRoutes,
                contentDescriptionText = "Open Safe Routes to compare crossings, sidewalks, and low-obstacle walking paths",
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 16.dp,
                tint = IrisPalette.GlassBase,
                contentPadding = 16.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlassBadge(text = "SAFE ROUTES", color = IrisPalette.Indigo)
                            activeDestinationName?.let {
                                Text("Active: $it", color = IrisPalette.Mint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Text(
                            text = "Low-Obstacle Walking Paths",
                            color = IrisPalette.TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Compare crossings, sidewalks & turns",
                            color = IrisPalette.TextSecondary,
                            fontSize = 13.sp,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(IrisPalette.TertiaryFill),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("›", color = IrisPalette.Indigo, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Compact 2-Column Bento Status Row
        item(key = "home_quick_status") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LiquidGlassCard(
                    modifier = Modifier.weight(1f),
                    cornerRadius = 14.dp,
                    contentPadding = 14.dp,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "FUSED AUDIO",
                            color = IrisPalette.TextTertiary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                        )
                        Text(
                            text = if (state.experimentalDecisionAudioEnabled) "Active" else "Shadow Mode",
                            color = if (state.experimentalDecisionAudioEnabled) IrisPalette.Mint else IrisPalette.Cyan,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                TactileGlassButton(
                    onClick = onOpenSettings,
                    contentDescriptionText = "Open Settings to change audio mode",
                    modifier = Modifier.weight(1f),
                    cornerRadius = 14.dp,
                    tint = IrisPalette.GlassBase,
                    contentPadding = 14.dp,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "AUDIO MODE",
                            color = IrisPalette.TextTertiary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                        )
                        Text(
                            text = shortAudioModeLabel(state.audioMode),
                            color = IrisPalette.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (state.recent.isNotEmpty()) {
            item(key = "home_recent") {
                RecentObjectsStrip(state.recent)
            }
        }
    }
}

/**
 * Redesigned Iris Vision Screen matching mockup:
 * Solid emerald Start Iris hero, collapsible preview toggle, always-clear 3-Sector Spatial Indicator,
 * live inset-grouped model telemetry, and scroll-stable camera/surface/depth feeds.
 */
@Composable
private fun IrisLiveTab(
    state: ReflexUiState,
    depthViews: StateFlow<DepthView?>,
    surfaceViews: StateFlow<SurfaceView?>,
    ambientAccent: Color,
    activeDestinationName: String?,
    showSightedHud: Boolean,
    onToggleSightedHud: () -> Unit,
    onSurfaceReady: (Preview.SurfaceProvider) -> Unit,
    onRequestPermission: () -> Unit,
    onToggleReflex: () -> Unit,
    onClearDestination: () -> Unit,
) {
    val listState = rememberLazyListState()

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "iris_header") {
            HeaderBar(
                title = "Iris Vision",
                subtitle = if (state.isTorchOn) "Auto-Torch Active · Low Light" else "On-Device Reflex & Fusion",
                isRunning = state.isRunning,
                accent = if (state.isTorchOn) IrisPalette.Amber else ambientAccent,
            )
        }

        if (activeDestinationName != null) {
            item(key = "iris_active_dest") {
                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 14.dp,
                    accentBorder = IrisPalette.Mint,
                    contentPadding = 12.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("WALKING COMPANION", color = IrisPalette.Mint, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                            Text("Heading toward $activeDestinationName", color = IrisPalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                        TactileGlassButton(
                            onClick = onClearDestination,
                            contentDescriptionText = "Clear active destination banner",
                            cornerRadius = 10.dp,
                            contentPadding = 8.dp,
                        ) {
                            Text("Clear", color = IrisPalette.TextSecondary, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        if (state.detectorStatus is DetectorStatus.ModelMissing) {
            item(key = "iris_model_missing") {
                ModelMissingNotice(state.detectorStatus.expectedAssetPath)
            }
        }

        item(key = "iris_hero_control") {
            if (!state.hasCameraPermission) {
                TactileGradientButton(
                    onClick = onRequestPermission,
                    contentDescriptionText = "Grant camera permission to start obstacle detection",
                    topColor = IrisPalette.Amber,
                    bottomColor = Color(0xFFD97706),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(84.dp),
                    cornerRadius = 16.dp,
                    contentPadding = 16.dp,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Grant Camera Access", color = IrisPalette.TextOnBrand, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("Required for offline on-device obstacle detection", color = IrisPalette.TextOnBrand.copy(alpha = 0.8f), fontSize = 13.sp)
                    }
                }
            } else {
                HeroReflexControl(
                    isRunning = state.isRunning,
                    onClick = onToggleReflex,
                )
            }
        }

        // Collapsible Preview Toggle matching mockup
        item(key = "iris_hud_toggle") {
            TactileGlassButton(
                onClick = onToggleSightedHud,
                contentDescriptionText = if (showSightedHud) "Hide camera preview and telemetry" else "Show camera preview and telemetry",
                stateDescriptionText = if (showSightedHud) "Visible" else "Hidden",
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                cornerRadius = 12.dp,
                tint = IrisPalette.GlassBase,
                contentPadding = 14.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (showSightedHud) "Hide Camera Preview & Telemetry" else "Show Camera Preview & Telemetry",
                        color = IrisPalette.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (showSightedHud) "▲" else "▼",
                        color = IrisPalette.Cyan,
                        fontSize = 12.sp,
                    )
                }
            }
        }

        // Always-visible 3-Sector Spatial Indicator Card matching mockup
        item(key = "iris_spatial_indicator") {
            DecisionHeroCard(
                decision = state.navigationDecision,
                focus = state.focus,
                isRunning = state.isRunning,
                autoTorchEnabled = state.autoTorchEnabled,
                isTorchOn = state.isTorchOn,
                audioEnabled = state.experimentalDecisionAudioEnabled,
            )
        }

        // Live Inset-Grouped Model Telemetry Card matching mockup
        item(key = "iris_model_telemetry") {
            val accelLabel = when (val s = state.detectorStatus) {
                is DetectorStatus.Ready -> "${state.latency.fps.roundToInt()} FPS · ${s.tier.name.substringBefore('_')}"
                is DetectorStatus.ModelMissing -> "Model Missing"
                is DetectorStatus.Error -> "Error"
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(IrisPalette.GlassBase)
                    .border(1.dp, IrisPalette.HairlineBorder, RoundedCornerShape(16.dp)),
            ) {
                TelemetryRow("YOLO11n Objects", accelLabel, IrisPalette.Mint)
                HairlineDivider(Modifier.padding(horizontal = 16.dp))
                TelemetryRow("MiDaS Depth", state.depthTier.name, IrisPalette.Cyan)
                HairlineDivider(Modifier.padding(horizontal = 16.dp))
                TelemetryRow(
                    "DeepLabV3 Surface",
                    if (state.isRunning) state.navigationDecision?.source?.name ?: "Scanning" else "Standby",
                    IrisPalette.Indigo,
                )
            }
        }

        if (showSightedHud) {
            item(key = "iris_sighted_hud") {
                SightedDebugHud(
                    state = state,
                    onSurfaceReady = onSurfaceReady,
                )
            }
        }

        if (state.isRunning) {
            item(key = "iris_surface_monitor") {
                SurfaceMonitor(surfaceViews)
            }
            item(key = "iris_depth_monitor") {
                DepthMonitor(depthViews)
            }
        }

        if (state.recent.isNotEmpty()) {
            item(key = "iris_recent_objects") {
                RecentObjectsStrip(state.recent)
            }
        }

        state.lastError?.let { err ->
            item(key = "iris_error") {
                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 14.dp,
                    tint = Color(0xCC261116),
                    accentBorder = IrisPalette.Coral,
                    contentPadding = 12.dp,
                ) {
                    Text("Notice: $err", color = IrisPalette.Coral, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun SettingsTab(
    state: ReflexUiState,
    showSightedHud: Boolean,
    onToggleSightedHud: () -> Unit,
    onCycleAudioMode: () -> Unit,
    onToggleDecisionAudio: () -> Unit,
    onToggleAutoTorch: () -> Unit,
    onPlayCalibrationPing: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "settings_header") {
            Column(
                modifier = Modifier.semantics { heading() },
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = "Settings",
                    color = IrisPalette.TextPrimary,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.7).sp,
                )
                Text(
                    text = "Audio, fusion cues, and device telemetry",
                    color = IrisPalette.TextSecondary,
                    fontSize = 13.sp,
                )
            }
        }

        // 2-Column Audio Bento Row
        item(key = "settings_audio_deck") {
            ControlDeck(
                audioMode = state.audioMode,
                fusedAudioEnabled = state.experimentalDecisionAudioEnabled,
                onCycleAudioMode = onCycleAudioMode,
                onToggleDecisionAudio = onToggleDecisionAudio,
            )
        }

        // Inset-Grouped Settings Card with iOS Switches & L · C · R Ping Row
        item(key = "settings_grouped_toggles") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(IrisPalette.GlassBase)
                    .border(1.dp, IrisPalette.HairlineBorder, RoundedCornerShape(16.dp)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Auto-Torch in Dark", color = IrisPalette.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text("Flashlight on in low light", color = IrisPalette.TextSecondary, fontSize = 12.sp)
                    }
                    IosToggleSwitch(
                        checked = state.autoTorchEnabled,
                        onCheckedChange = onToggleAutoTorch,
                        activeColor = IrisPalette.Mint,
                        contentDescriptionText = "Toggle automatic flashlight in dark environments",
                    )
                }

                HairlineDivider(Modifier.padding(horizontal = 16.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Sighted Camera Preview HUD", color = IrisPalette.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text("Hidden to save battery & clutter", color = IrisPalette.TextSecondary, fontSize = 12.sp)
                    }
                    IosToggleSwitch(
                        checked = showSightedHud,
                        onCheckedChange = onToggleSightedHud,
                        activeColor = IrisPalette.Cyan,
                        contentDescriptionText = "Toggle sighted camera preview HUD",
                    )
                }

                HairlineDivider(Modifier.padding(horizontal = 16.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Test 3D Spatial Ping", color = IrisPalette.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text("Verify left, center, and right stereo audio", color = IrisPalette.TextSecondary, fontSize = 12.sp)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TactileGlassButton(
                            onClick = onPlayCalibrationPing,
                            contentDescriptionText = "Test 3D stereo spatial ping left",
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp),
                            cornerRadius = 10.dp,
                            contentPadding = 8.dp,
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("L", color = IrisPalette.Cyan, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        TactileGlassButton(
                            onClick = onPlayCalibrationPing,
                            contentDescriptionText = "Test 3D stereo spatial ping center",
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp),
                            cornerRadius = 10.dp,
                            contentPadding = 8.dp,
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("C", color = IrisPalette.Mint, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        TactileGlassButton(
                            onClick = onPlayCalibrationPing,
                            contentDescriptionText = "Test 3D stereo spatial ping right",
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp),
                            cornerRadius = 10.dp,
                            contentPadding = 8.dp,
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("R", color = IrisPalette.Indigo, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        // Inset-Grouped On-Device Models & Hardware Card with tabular-nums
        item(key = "settings_hardware") {
            val accelLabel = when (val s = state.detectorStatus) {
                is DetectorStatus.Ready -> "${s.tier.name.substringBefore('_')} · ${s.inputSizePx}px YOLO11n"
                is DetectorStatus.ModelMissing -> "Model Missing"
                is DetectorStatus.Error -> "Error"
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(IrisPalette.GlassBase)
                    .border(1.dp, IrisPalette.HairlineBorder, RoundedCornerShape(16.dp)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(IrisPalette.TertiaryFill)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "ON-DEVICE MODELS & HARDWARE",
                        color = IrisPalette.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                    )
                }
                HairlineDivider()
                TelemetryRow("Detector", accelLabel, IrisPalette.TextPrimary)
                HairlineDivider(Modifier.padding(horizontal = 16.dp))
                TelemetryRow("Depth Tier", state.depthTier.name, IrisPalette.Cyan)
                HairlineDivider(Modifier.padding(horizontal = 16.dp))
                TelemetryRow("Motion", state.motionState.name, IrisPalette.Indigo)
                HairlineDivider(Modifier.padding(horizontal = 16.dp))
                TelemetryRow("Thermal", state.thermalLevel.name, IrisPalette.Mint)
            }
        }

        item(key = "settings_safety") {
            SafetyCompanionPill()
        }
    }
}

@Composable
private fun TelemetryRow(label: String, value: String, valueColor: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = IrisPalette.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Text(
            text = value,
            color = valueColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
        )
    }
}

private fun shortAudioModeLabel(mode: AudioAlertMode): String = when (mode) {
    AudioAlertMode.EARCONS_HAPTICS_SPEECH -> "Earcons + Speech"
    AudioAlertMode.EARCONS_AND_HAPTICS -> "Earcons + Haptics"
    AudioAlertMode.HAPTICS_ONLY -> "Haptics Only"
}

@Composable
private fun BrandHeaderBar(isRunning: Boolean, accent: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IrisLogoLockup(
            iconSize = 42.dp,
            titleSize = 26.sp,
            subtitle = "Offline O&M Companion",
        )
        StatusCapsule(isRunning = isRunning, accent = accent)
    }
}

@Composable
private fun HeaderBar(title: String, subtitle: String, isRunning: Boolean, accent: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.semantics { heading() }) {
            Text(
                text = title,
                color = IrisPalette.TextPrimary,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.7).sp,
            )
            Text(
                text = subtitle,
                color = IrisPalette.TextSecondary,
                fontSize = 13.sp,
            )
        }
        StatusCapsule(isRunning = isRunning, accent = accent)
    }
}

@Composable
private fun StatusCapsule(isRunning: Boolean, accent: Color) {
    LiquidGlassCard(
        cornerRadius = 999.dp,
        tint = IrisPalette.GlassBase,
        accentBorder = if (isRunning) accent else null,
        contentPadding = 8.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            modifier = Modifier.padding(horizontal = 6.dp),
        ) {
            PulsingStatusDot(
                color = if (isRunning) accent else IrisPalette.TextTertiary,
                isPulsing = isRunning,
                size = 7.dp,
            )
            Text(
                text = if (isRunning) "LIVE" else "STANDBY",
                color = if (isRunning) IrisPalette.TextPrimary else IrisPalette.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
            )
        }
    }
}

@Composable
private fun SafetyCompanionPill() {
    LiquidGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                contentDescription =
                    "Safety notice: Orientation and Mobility companion only. Always use alongside your white cane or guide dog."
            },
        cornerRadius = 14.dp,
        tint = Color(0xB31E180C),
        accentBorder = IrisPalette.Amber.copy(alpha = 0.65f),
        contentPadding = 12.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(IrisPalette.Amber),
            )
            Text(
                text = "O&M companion — always use with your white cane or guide dog.",
                color = IrisPalette.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 18.sp,
            )
        }
    }
}

@Composable
private fun ModelMissingNotice(expectedAssetPath: String) {
    LiquidGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        cornerRadius = 14.dp,
        tint = Color(0xB31E180F),
        accentBorder = IrisPalette.Amber,
        contentPadding = 12.dp,
    ) {
        Text(
            text = "Model weights missing ($expectedAssetPath). Spatial audio & telemetry remain testable below.",
            color = IrisPalette.TextPrimary,
            fontSize = 13.sp,
            lineHeight = 18.sp,
        )
    }
}

@Composable
private fun HeroReflexControl(
    isRunning: Boolean,
    onClick: () -> Unit,
) {
    val activeText = if (isRunning) "Pause Iris" else "Start Iris"
    val subText = if (isRunning) "Offline reflex active · tap to pause" else "Tap to begin offline walking guidance"

    TactileGradientButton(
        onClick = onClick,
        contentDescriptionText = if (isRunning) "Pause Reflex Detection" else "Start Reflex Detection",
        stateDescriptionText = if (isRunning) "Running" else "Paused",
        topColor = if (isRunning) IrisPalette.CoralTop else IrisPalette.MintTop,
        bottomColor = if (isRunning) IrisPalette.CoralBottom else IrisPalette.MintBottom,
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp),
        cornerRadius = 16.dp,
        contentPadding = 18.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = activeText,
                    color = IrisPalette.TextOnBrand,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.4).sp,
                )
                Text(
                    text = subText,
                    color = IrisPalette.TextOnBrand.copy(alpha = 0.78f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x33051A12)),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.size(16.dp)) {
                    if (isRunning) {
                        val barW = size.width * 0.28f
                        val barH = size.height * 0.78f
                        val top = (size.height - barH) / 2f
                        drawRoundRect(
                            color = IrisPalette.TextOnBrand,
                            topLeft = Offset(size.width * 0.16f, top),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(3f, 3f),
                        )
                        drawRoundRect(
                            color = IrisPalette.TextOnBrand,
                            topLeft = Offset(size.width * 0.56f, top),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(3f, 3f),
                        )
                    } else {
                        val path = Path().apply {
                            moveTo(size.width * 0.22f, size.height * 0.14f)
                            lineTo(size.width * 0.86f, size.height * 0.50f)
                            lineTo(size.width * 0.22f, size.height * 0.86f)
                            close()
                        }
                        drawPath(path = path, color = IrisPalette.TextOnBrand)
                    }
                }
            }
        }
    }
}

@Composable
private fun DecisionHeroCard(
    decision: NavigationDecision?,
    focus: TrackedHazard?,
    isRunning: Boolean,
    autoTorchEnabled: Boolean,
    isTorchOn: Boolean,
    audioEnabled: Boolean,
) {
    val activeSector = if (isRunning && decision != null && decision.source != DecisionSource.NONE) decision.sector else null
    val accent = when (decision?.source) {
        DecisionSource.OBJECT_TRACKER -> if (decision.severity == HazardSeverity.CRITICAL) IrisPalette.Coral else IrisPalette.Amber
        DecisionSource.STRUCTURAL_HAZARD -> IrisPalette.Amber
        DecisionSource.UNKNOWN_OBSTACLE -> IrisPalette.Amber
        DecisionSource.LANDMARK -> IrisPalette.Cyan
        else -> IrisPalette.Mint
    }
    val headline = if (!isRunning) "Standby" else decision?.message ?: "No active hazard"

    LiquidGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                val modeDesc = if (audioEnabled) "Experimental audio active" else "Shadow mode silent"
                contentDescription = "3-Sector Spatial Indicator, $modeDesc. $headline"
            },
        cornerRadius = 16.dp,
        contentPadding = 16.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "3-SECTOR SPATIAL INDICATOR",
                    color = IrisPalette.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                )
                Text(
                    text = when {
                        isTorchOn -> "Torch Active"
                        autoTorchEnabled -> "Auto-Torch ON"
                        else -> "Auto-Torch OFF"
                    },
                    color = if (isTorchOn) IrisPalette.Amber else IrisPalette.Mint,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SectorBentoTile(
                    label = "LEFT",
                    value = if (activeSector == HorizontalSector.LEFT) decision?.distanceMeters?.let { "${"%.1f".format(it)}m" } ?: "Near" else "—",
                    status = if (activeSector == HorizontalSector.LEFT) decision?.source?.name?.lowercase() ?: "Active" else if (isRunning) "Clear" else "Idle",
                    active = activeSector == HorizontalSector.LEFT,
                    accent = if (activeSector == HorizontalSector.LEFT) accent else IrisPalette.Mint,
                    modifier = Modifier.weight(1f),
                )
                SectorBentoTile(
                    label = "CENTER",
                    value = if (activeSector == HorizontalSector.CENTER) decision?.distanceMeters?.let { "${"%.1f".format(it)}m" } ?: "Near" else "—",
                    status = if (activeSector == HorizontalSector.CENTER) decision?.source?.name?.lowercase() ?: "Active" else if (isRunning) "Clear" else "Idle",
                    active = activeSector == HorizontalSector.CENTER,
                    accent = if (activeSector == HorizontalSector.CENTER) accent else IrisPalette.Cyan,
                    modifier = Modifier.weight(1f),
                )
                SectorBentoTile(
                    label = "RIGHT",
                    value = if (activeSector == HorizontalSector.RIGHT) decision?.distanceMeters?.let { "${"%.1f".format(it)}m" } ?: "Near" else "—",
                    status = if (activeSector == HorizontalSector.RIGHT) decision?.source?.name?.lowercase() ?: "Active" else if (isRunning) "Clear" else "Idle",
                    active = activeSector == HorizontalSector.RIGHT,
                    accent = if (activeSector == HorizontalSector.RIGHT) accent else IrisPalette.Mint,
                    modifier = Modifier.weight(1f),
                )
            }

            // Fixed 2-line footer so card height stays 100% stable while scrolling.
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = headline,
                    color = IrisPalette.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub = if (!isRunning) {
                    "Tap Start Iris above to begin offline obstacle detection"
                } else {
                    decision?.reason ?: focus?.let { "${it.label} · ${(it.distanceMeters * 10f).roundToInt() / 10f}m" } ?: "Monitoring scene"
                }
                Text(
                    text = sub,
                    color = IrisPalette.TextTertiary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SectorBentoTile(
    label: String,
    value: String,
    status: String,
    active: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val bg by animateColorAsState(
        targetValue = if (active) accent.copy(alpha = 0.22f) else IrisPalette.TertiaryFill,
        animationSpec = tween(180),
        label = "sectorBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (active) accent else IrisPalette.HairlineBorder,
        animationSpec = tween(180),
        label = "sectorBorder",
    )
    Column(
        modifier = modifier
            .height(84.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = IrisPalette.TextTertiary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
        Text(value, color = IrisPalette.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
        Text(status, color = accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ControlDeck(
    audioMode: AudioAlertMode,
    fusedAudioEnabled: Boolean,
    onCycleAudioMode: () -> Unit,
    onToggleDecisionAudio: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TactileGlassButton(
            onClick = onCycleAudioMode,
            contentDescriptionText = "Cycle audio alert mode. Current: ${audioMode.label}",
            modifier = Modifier
                .weight(1f)
                .height(90.dp),
            cornerRadius = 14.dp,
            tint = IrisPalette.GlassBase,
            contentPadding = 14.dp,
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("AUDIO OUTPUT", color = IrisPalette.TextTertiary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(shortAudioModeLabel(audioMode), color = IrisPalette.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Tap to cycle", color = IrisPalette.Cyan, fontSize = 12.sp)
                }
            }
        }

        TactileGlassButton(
            onClick = onToggleDecisionAudio,
            contentDescriptionText = if (fusedAudioEnabled) "Disable fused scene guidance audio" else "Enable experimental fused scene guidance audio",
            stateDescriptionText = if (fusedAudioEnabled) "Active" else "Shadow mode, silent",
            modifier = Modifier
                .weight(1f)
                .height(90.dp),
            cornerRadius = 14.dp,
            tint = IrisPalette.GlassBase,
            glowAccent = if (fusedAudioEnabled) IrisPalette.Mint else null,
            contentPadding = 14.dp,
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("FUSED AUDIO", color = IrisPalette.TextTertiary, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(if (fusedAudioEnabled) "Active" else "Shadow Mode", color = IrisPalette.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (fusedAudioEnabled) "Experimental cues on" else "Silent diagnostic",
                        color = if (fusedAudioEnabled) IrisPalette.Mint else IrisPalette.Indigo,
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun RecentObjectsStrip(recent: List<TrackedHazard>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "RECENT OBJECTS",
            color = IrisPalette.TextTertiary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.8.sp,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            recent.forEach { item ->
                LiquidGlassCard(
                    cornerRadius = 999.dp,
                    tint = IrisPalette.TertiaryFill,
                    contentPadding = 8.dp,
                ) {
                    Text(
                        text = item.label,
                        color = IrisPalette.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun GlassBadge(text: String, color: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(color.copy(alpha = 0.16f))
            .border(0.8.dp, color.copy(alpha = 0.48f), RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.7.sp,
        )
    }
}

@Composable
private fun SightedDebugHud(
    state: ReflexUiState,
    onSurfaceReady: (Preview.SurfaceProvider) -> Unit,
) {
    LiquidGlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        accentBorder = IrisPalette.Indigo.copy(alpha = 0.5f),
        contentPadding = 16.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricChip("p50", "${state.latency.p50Ms.roundToInt()}ms", Modifier.weight(1f))
                MetricChip("p95", "${state.latency.p95Ms.roundToInt()}ms", Modifier.weight(1f))
                MetricChip("FPS", "${state.latency.fps.roundToInt()}/${state.pipelineConfig.targetFps}", Modifier.weight(1f))
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black)
                    .border(1.dp, IrisPalette.HairlineBorder, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        PreviewView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            scaleType = PreviewView.ScaleType.FIT_CENTER
                            onSurfaceReady(surfaceProvider)
                        }
                    },
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (state.hazards.isEmpty()) {
                    Text("No active obstacles tracked.", color = IrisPalette.TextTertiary, fontSize = 12.sp)
                } else {
                    state.hazards.take(4).forEach { h ->
                        val dist = ((h.distanceMeters * 10f).roundToInt() / 10f)
                        Text(
                            text = "[${h.severity}] ${h.label} · ${dist}m · pan ${"%.2f".format(h.bearing)}",
                            color = IrisPalette.TextPrimary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun MetricChip(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(IrisPalette.TertiaryFill)
            .border(1.dp, IrisPalette.HairlineBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, color = IrisPalette.TextTertiary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        Text(value, color = IrisPalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun DepthMonitor(views: StateFlow<DepthView?>) {
    val view by views.collectAsStateWithLifecycle()
    val captured = view?.capturedMs ?: 0L
    val expires = captured + 1_500L
    var stale by remember(captured) { mutableStateOf(captured > 0 && SystemClock.elapsedRealtime() >= expires) }
    LaunchedEffect(captured) {
        if (captured > 0) {
            delay((expires - SystemClock.elapsedRealtime()).coerceAtLeast(0))
            stale = true
        }
    }
    LiquidGlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        contentPadding = 16.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Relative Depth", color = IrisPalette.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = if (!stale && (view?.runtimeMs ?: 0L) > 0L) "${view?.runtimeMs} ms" else "",
                    color = IrisPalette.TextTertiary,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Text(
                text = when {
                    stale -> "Depth delayed · no current estimate"
                    view == null -> "Waiting for depth…"
                    else -> view?.message.orEmpty()
                },
                color = IrisPalette.Amber,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                val bitmap = view?.bitmap
                if (!stale && bitmap != null) {
                    Image(
                        bitmap = remember(bitmap) { bitmap.asImageBitmap() },
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        text = if (stale) "Waiting for next depth frame" else "Low surface contrast",
                        color = IrisPalette.TextTertiary,
                        fontSize = 12.sp,
                    )
                }
            }
            Text("Orange is nearer · blue is farther. Cannot confirm a clear path.", color = IrisPalette.TextTertiary, fontSize = 12.sp)
        }
    }
}

@Composable
private fun SurfaceMonitor(views: StateFlow<SurfaceView?>) {
    val current by views.collectAsStateWithLifecycle()
    val view = current
    val captured = view?.captured ?: 0L
    val expires = captured + 1_500L
    var stale by remember(captured) { mutableStateOf(captured > 0 && SystemClock.elapsedRealtime() >= expires) }
    LaunchedEffect(captured) {
        if (captured > 0) {
            delay((expires - SystemClock.elapsedRealtime()).coerceAtLeast(0))
            stale = true
        }
    }
    LiquidGlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        contentPadding = 16.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Scene Features", color = IrisPalette.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = if (!stale && (view?.runtimeMs ?: 0L) > 0L) "${view?.runtimeMs} ms" else "",
                    color = IrisPalette.TextTertiary,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
            Box(Modifier.fillMaxWidth().height(172.dp)) {
                SurfaceResult(view, stale)
            }
            Text("May miss steps. Door opening and stair direction unknown.", color = IrisPalette.TextTertiary, fontSize = 12.sp)
        }
    }
}

@Composable
private fun SurfaceResult(view: SurfaceView?, stale: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        when {
            stale -> Text("Waiting for a fresh scan", color = IrisPalette.Amber, fontSize = 14.sp)
            view == null -> Text("Scanning scene…", color = IrisPalette.TextSecondary, fontSize = 14.sp)
            else -> {
                Text(view.status, color = IrisPalette.Amber, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                view.mask?.let { mask ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(
                            bitmap = remember(mask) { mask.asImageBitmap() },
                            contentDescription = null,
                            modifier = Modifier
                                .weight(1f)
                                .height(136.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Black),
                        )
                        Column(
                            modifier = Modifier.weight(1.25f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            view.regions.take(5).forEach { (feature, position) ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(Color(feature.color)),
                                    )
                                    Text(
                                        text = "${feature.title} · $position",
                                        color = IrisPalette.TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
