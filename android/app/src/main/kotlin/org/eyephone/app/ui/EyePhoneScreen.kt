package org.eyephone.app.ui

import android.os.SystemClock
import android.view.ViewGroup
import androidx.camera.core.Preview
import androidx.camera.view.PreviewView
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import org.eyephone.app.routing.AccessibleRoutePlanner
import org.eyephone.app.touchscreen.TouchscreenMode
import org.eyephone.app.touchscreen.TouchscreenUiState
import org.eyephone.core.perception.DepthView
import org.eyephone.core.perception.DetectorStatus
import org.eyephone.core.perception.SurfaceView
import org.eyephone.core.tracker.DecisionSource
import org.eyephone.core.tracker.HazardSeverity
import org.eyephone.core.tracker.HorizontalSector
import org.eyephone.core.tracker.NavigationDecision
import org.eyephone.core.tracker.Point2D
import org.eyephone.core.tracker.TrackedHazard

@Composable
fun EyePhoneScreen(
    depthViews: StateFlow<DepthView?>,
    surfaceViews: StateFlow<SurfaceView?>,
    state: ReflexUiState,
    touchState: TouchscreenUiState,
    touchFingertip: StateFlow<Point2D?>,
    routePlanner: AccessibleRoutePlanner,
    hasLocationPermission: Boolean,
    onRequestPermission: () -> Unit,
    onRequestLocationPermission: () -> Unit,
    onToggleReflex: (Preview.SurfaceProvider?) -> Unit,
    onStartReflexIfNeeded: (Preview.SurfaceProvider?) -> Unit,
    onCycleAudioMode: () -> Unit,
    onToggleDecisionAudio: () -> Unit,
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
    var showSightedHud by remember { mutableStateOf(false) }
    var surfaceProvider by remember { mutableStateOf<Preview.SurfaceProvider?>(null) }
    var activeDestinationName by remember { mutableStateOf<String?>(null) }

    val ambientAccent = when {
        !state.isRunning -> IrisPalette.Cyan
        state.navigationDecision?.severity == HazardSeverity.CRITICAL -> IrisPalette.Crimson
        state.navigationDecision?.severity == HazardSeverity.URGENT -> IrisPalette.Amber
        else -> IrisPalette.Mint
    }

    LiquidGlassBackdrop(
        isRunning = state.isRunning,
        accentColor = ambientAccent,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            when (currentTab) {
                AppDestination.HOME -> HomeTab(
                    state = state,
                    ambientAccent = ambientAccent,
                    activeDestinationName = activeDestinationName,
                    onOpenIris = { currentTab = AppDestination.IRIS },
                    onOpenRoutes = { currentTab = AppDestination.ROUTES },
                    onOpenSettings = { currentTab = AppDestination.SETTINGS },
                    onQuickStartIris = {
                        currentTab = AppDestination.IRIS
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
                    onToggleSightedHud = { showSightedHud = !showSightedHud },
                    onSurfaceReady = { surfaceProvider = it },
                    onRequestPermission = onRequestPermission,
                    onToggleReflex = { onToggleReflex(if (showSightedHud) surfaceProvider else null) },
                    onClearDestination = { activeDestinationName = null },
                )

                AppDestination.ROUTES -> RoutePlannerScreen(
                    planner = routePlanner,
                    hasLocationPermission = hasLocationPermission,
                    onRequestLocationPermission = onRequestLocationPermission,
                    onWalkWithIris = { destName ->
                        activeDestinationName = destName
                        currentTab = AppDestination.IRIS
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
                    onToggleSightedHud = { showSightedHud = !showSightedHud },
                    onCycleAudioMode = onCycleAudioMode,
                    onToggleDecisionAudio = onToggleDecisionAudio,
                    onPlayCalibrationPing = onPlayCalibrationPing,
                )
            }

            IrisBottomNavBar(
                current = currentTab,
                isIrisRunning = state.isRunning,
                onSelect = { currentTab = it },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun HomeTab(
    state: ReflexUiState,
    ambientAccent: Color,
    activeDestinationName: String?,
    onOpenIris: () -> Unit,
    onOpenRoutes: () -> Unit,
    onOpenSettings: () -> Unit,
    onQuickStartIris: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "home_header") {
            HeaderBar(title = "Iris", subtitle = "Offline O&M Companion", isRunning = state.isRunning, accent = ambientAccent)
        }

        item(key = "home_safety") {
            SafetyCompanionPill()
        }

        item(key = "home_iris_card") {
            TactileGlassButton(
                onClick = if (state.isRunning) onOpenIris else onQuickStartIris,
                contentDescriptionText = if (state.isRunning) {
                    "Open live Iris camera and obstacle detection"
                } else {
                    "Start Iris live offline obstacle guidance"
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp),
                cornerRadius = 28.dp,
                tint = if (state.isRunning) Color(0xCC0E251F) else Color(0xCC0D1B2A),
                glowAccent = if (state.isRunning) IrisPalette.Mint else IrisPalette.Cyan,
                contentPadding = 18.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background((if (state.isRunning) IrisPalette.Mint else IrisPalette.Cyan).copy(alpha = 0.22f))
                            .border(
                                1.dp,
                                (if (state.isRunning) IrisPalette.Mint else IrisPalette.Cyan).copy(alpha = 0.7f),
                                CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        PulsingStatusDot(
                            color = if (state.isRunning) IrisPalette.Mint else IrisPalette.Cyan,
                            isPulsing = state.isRunning,
                            size = 16.dp,
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = if (state.isRunning) "Iris Vision Active" else "Launch Iris Vision",
                            color = IrisPalette.TextPrimary,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.4).sp,
                        )
                        Text(
                            text = if (state.isRunning) {
                                state.navigationDecision?.message ?: "Monitoring live obstacles & surfaces"
                            } else {
                                "3-model offline detection · objects, depth & stairs"
                            },
                            color = IrisPalette.TextSecondary,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        item(key = "home_routes_card") {
            TactileGlassButton(
                onClick = onOpenRoutes,
                contentDescriptionText = "Search places and find low-obstacle walking paths",
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 24.dp,
                tint = IrisPalette.GlassElevated,
                glowAccent = IrisPalette.Indigo,
                contentPadding = 18.dp,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlassBadge(text = "SAFE ROUTES", color = IrisPalette.Indigo)
                        activeDestinationName?.let {
                            Text("Active: $it", color = IrisPalette.Mint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Text(
                        text = "Search Places & Low-Obstacle Paths",
                        color = IrisPalette.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Compare pedestrian routes by road crossings, sidewalks, and obstacle risk before you walk.",
                        color = IrisPalette.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                    )
                }
            }
        }

        item(key = "home_quick_status") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LiquidGlassCard(
                    modifier = Modifier.weight(1f),
                    cornerRadius = 20.dp,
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
                            color = if (state.experimentalDecisionAudioEnabled) IrisPalette.Mint else IrisPalette.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                TactileGlassButton(
                    onClick = onOpenSettings,
                    contentDescriptionText = "Open audio and accessibility settings",
                    modifier = Modifier.weight(1f),
                    cornerRadius = 20.dp,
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
                            fontWeight = FontWeight.SemiBold,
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
 * Live Iris Vision & Reflex screen.
 * Uses a LazyColumn with stable item keys and fixed-height header slots so scrolling
 * to inspect camera, surface, or depth feeds NEVER jumps upward when detections fire.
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
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "iris_header") {
            HeaderBar(title = "Iris Vision", subtitle = "On-Device Reflex & Fusion", isRunning = state.isRunning, accent = ambientAccent)
        }

        if (activeDestinationName != null) {
            item(key = "iris_active_dest") {
                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp,
                    tint = Color(0xCC0D231D),
                    accentBorder = IrisPalette.Mint.copy(alpha = 0.6f),
                    contentPadding = 12.dp,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "WALKING COMPANION",
                                color = IrisPalette.Mint,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                            )
                            Text(
                                text = "Heading toward $activeDestinationName",
                                color = IrisPalette.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        TactileGlassButton(
                            onClick = onClearDestination,
                            contentDescriptionText = "Clear active destination banner",
                            cornerRadius = 12.dp,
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
                TactileGlassButton(
                    onClick = onRequestPermission,
                    contentDescriptionText = "Grant camera permission to start obstacle detection",
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 26.dp,
                    tint = Color(0xCC231B0E),
                    glowAccent = IrisPalette.Amber,
                    contentPadding = 20.dp,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Grant Camera Access",
                            color = IrisPalette.TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Required for offline on-device obstacle detection",
                            color = IrisPalette.TextSecondary,
                            fontSize = 13.sp,
                        )
                    }
                }
            } else {
                HeroReflexControl(
                    isRunning = state.isRunning,
                    onClick = onToggleReflex,
                )
            }
        }

        // Fixed-height Decision Hero Card so height never shifts above the camera feeds.
        if (state.isRunning) {
            item(key = "iris_decision_card") {
                DecisionHeroCard(
                    decision = state.navigationDecision,
                    focus = state.focus,
                    audioEnabled = state.experimentalDecisionAudioEnabled,
                )
            }
        }

        item(key = "iris_hud_toggle") {
            TactileGlassButton(
                onClick = onToggleSightedHud,
                contentDescriptionText = if (showSightedHud) "Hide camera preview and telemetry" else "Show camera preview and telemetry",
                stateDescriptionText = if (showSightedHud) "Visible" else "Hidden",
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 18.dp,
                glowAccent = if (showSightedHud) IrisPalette.Indigo else null,
                contentPadding = 13.dp,
            ) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (showSightedHud) "Hide Camera Preview & Telemetry" else "Show Camera Preview & Telemetry",
                        color = if (showSightedHud) IrisPalette.TextPrimary else IrisPalette.TextSecondary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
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

        // Placed BELOW the feeds so adding/updating recent objects never shifts the camera/feed scroll offset.
        if (state.recent.isNotEmpty()) {
            item(key = "iris_recent_objects") {
                RecentObjectsStrip(state.recent)
            }
        }

        state.lastError?.let { err ->
            item(key = "iris_error") {
                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp,
                    tint = Color(0xCC261116),
                    accentBorder = IrisPalette.Crimson,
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
    onPlayCalibrationPing: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "settings_header") {
            Column(
                modifier = Modifier.semantics { heading() },
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Settings",
                    color = IrisPalette.TextPrimary,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.8).sp,
                )
                Text(
                    text = "Audio, fusion cues, and device telemetry",
                    color = IrisPalette.TextSecondary,
                    fontSize = 13.sp,
                )
            }
        }

        item(key = "settings_audio_deck") {
            ControlDeck(
                audioMode = state.audioMode,
                fusedAudioEnabled = state.experimentalDecisionAudioEnabled,
                onCycleAudioMode = onCycleAudioMode,
                onToggleDecisionAudio = onToggleDecisionAudio,
            )
        }

        item(key = "settings_calibration") {
            TactileGlassButton(
                onClick = onPlayCalibrationPing,
                contentDescriptionText = "Test 3D stereo spatial ping left, center, and right",
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 20.dp,
                glowAccent = IrisPalette.Cyan,
                contentPadding = 16.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Test 3D Spatial Ping",
                            color = IrisPalette.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Verify left, center, and right stereo audio",
                            color = IrisPalette.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                    GlassBadge(text = "L · C · R", color = IrisPalette.Cyan)
                }
            }
        }

        item(key = "settings_hud") {
            TactileGlassButton(
                onClick = onToggleSightedHud,
                contentDescriptionText = if (showSightedHud) "Disable camera preview HUD on Iris tab" else "Enable camera preview HUD on Iris tab",
                stateDescriptionText = if (showSightedHud) "Enabled" else "Disabled",
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 20.dp,
                glowAccent = if (showSightedHud) IrisPalette.Indigo else null,
                contentPadding = 16.dp,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Sighted Camera Preview & HUD",
                            color = IrisPalette.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (showSightedHud) "Shown on Iris tab" else "Hidden to save battery & screen clutter",
                            color = IrisPalette.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                    GlassBadge(
                        text = if (showSightedHud) "ON" else "OFF",
                        color = if (showSightedHud) IrisPalette.Mint else IrisPalette.TextSecondary,
                    )
                }
            }
        }

        item(key = "settings_hardware") {
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                contentPadding = 16.dp,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "ON-DEVICE MODELS & HARDWARE",
                        color = IrisPalette.TextTertiary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                    )
                    val accelLabel = when (val s = state.detectorStatus) {
                        is DetectorStatus.Ready -> "${s.tier} · ${s.inputSizePx}px YOLO11n"
                        is DetectorStatus.ModelMissing -> "Model Missing (CPU baseline ready)"
                        is DetectorStatus.Error -> "Error: ${s.message}"
                    }
                    Text("Detector: $accelLabel", color = IrisPalette.TextPrimary, fontSize = 13.sp)
                    Text("Depth Tier: ${state.depthTier}", color = IrisPalette.TextSecondary, fontSize = 13.sp)
                    Text("Motion: ${state.motionState} · Thermal: ${state.thermalLevel}", color = IrisPalette.TextSecondary, fontSize = 12.sp)
                }
            }
        }

        item(key = "settings_safety") {
            SafetyCompanionPill()
        }
    }
}

private fun shortAudioModeLabel(mode: AudioAlertMode): String = when (mode) {
    AudioAlertMode.EARCONS_HAPTICS_SPEECH -> "Earcons + Speech"
    AudioAlertMode.EARCONS_AND_HAPTICS -> "Earcons + Haptics"
    AudioAlertMode.HAPTICS_ONLY -> "Haptics Only"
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
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.8).sp,
            )
            Text(
                text = subtitle,
                color = IrisPalette.TextSecondary,
                fontSize = 13.sp,
                letterSpacing = 0.2.sp,
            )
        }

        LiquidGlassCard(
            cornerRadius = 999.dp,
            tint = IrisPalette.GlassElevated,
            accentBorder = if (isRunning) accent else null,
            contentPadding = 10.dp,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 4.dp),
            ) {
                PulsingStatusDot(
                    color = if (isRunning) accent else IrisPalette.TextTertiary,
                    isPulsing = isRunning,
                )
                Text(
                    text = if (isRunning) "LIVE" else "STANDBY",
                    color = if (isRunning) IrisPalette.TextPrimary else IrisPalette.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.9.sp,
                )
            }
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
        cornerRadius = 18.dp,
        tint = Color(0x991C1810),
        accentBorder = IrisPalette.Amber.copy(alpha = 0.55f),
        contentPadding = 12.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(IrisPalette.Amber),
            )
            Text(
                text = "O&M companion — always use with your white cane or guide dog.",
                color = IrisPalette.TextPrimary.copy(alpha = 0.92f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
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
        cornerRadius = 18.dp,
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
    val subText = if (isRunning) "Camera & offline reflex active · tap to pause" else "Tap to begin offline walking guidance"
    val accent by animateColorAsState(
        targetValue = if (isRunning) IrisPalette.Coral else IrisPalette.Mint,
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "heroAccent",
    )
    val tint by animateColorAsState(
        targetValue = if (isRunning) Color(0xCC241118) else Color(0xCC0D231D),
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "heroTint",
    )

    TactileGlassButton(
        onClick = onClick,
        contentDescriptionText = if (isRunning) "Pause Reflex Detection" else "Start Reflex Detection",
        stateDescriptionText = if (isRunning) "Running" else "Paused",
        modifier = Modifier
            .fillMaxWidth()
            .height(88.dp),
        cornerRadius = 26.dp,
        tint = tint,
        glowAccent = accent,
        contentPadding = 16.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.22f))
                    .border(1.dp, accent.copy(alpha = 0.65f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.size(18.dp)) {
                    if (isRunning) {
                        val barW = size.width * 0.28f
                        val barH = size.height * 0.78f
                        val top = (size.height - barH) / 2f
                        drawRoundRect(
                            color = accent,
                            topLeft = Offset(size.width * 0.16f, top),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(4f, 4f),
                        )
                        drawRoundRect(
                            color = accent,
                            topLeft = Offset(size.width * 0.56f, top),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(4f, 4f),
                        )
                    } else {
                        val path = Path().apply {
                            moveTo(size.width * 0.24f, size.height * 0.14f)
                            lineTo(size.width * 0.86f, size.height * 0.50f)
                            lineTo(size.width * 0.24f, size.height * 0.86f)
                            close()
                        }
                        drawPath(path = path, color = accent)
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = activeText,
                    color = IrisPalette.TextPrimary,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                )
                Text(
                    text = subText,
                    color = IrisPalette.TextSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun DecisionHeroCard(
    decision: NavigationDecision?,
    focus: TrackedHazard?,
    audioEnabled: Boolean,
) {
    val headline = decision?.message ?: "Evaluating scene…"
    val reason = decision?.reason ?: "Waiting for camera frame"
    val sourceTag = when (decision?.source) {
        DecisionSource.OBJECT_TRACKER -> "OBJECT"
        DecisionSource.STRUCTURAL_HAZARD -> "STAIRS"
        DecisionSource.UNKNOWN_OBSTACLE -> "OBSTACLE"
        DecisionSource.LANDMARK -> "LANDMARK"
        else -> "CLEAR"
    }
    val targetAccent = when (decision?.source) {
        DecisionSource.OBJECT_TRACKER -> if (decision.severity == HazardSeverity.CRITICAL) IrisPalette.Crimson else IrisPalette.Coral
        DecisionSource.STRUCTURAL_HAZARD -> IrisPalette.Amber
        DecisionSource.UNKNOWN_OBSTACLE -> IrisPalette.Amber
        DecisionSource.LANDMARK -> IrisPalette.Cyan
        else -> IrisPalette.Mint
    }
    val accent by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = tween(220),
        label = "decisionAccent",
    )
    val activeSector = if (decision != null && decision.source != DecisionSource.NONE) decision.sector else null
    val focusSummary = if (focus != null) {
        val dist = (focus.distanceMeters * 10f).roundToInt() / 10f
        "Primary track: ${focus.label} · ${dist}m · ${focus.severity.name.lowercase()}"
    } else {
        "Primary track: none"
    }

    LiquidGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                val modeDesc = if (audioEnabled) "Experimental audio active" else "Shadow mode silent"
                contentDescription = "Decision layer, $modeDesc. $headline. $reason"
            },
        cornerRadius = 26.dp,
        tint = IrisPalette.GlassElevated,
        accentBorder = accent.copy(alpha = 0.70f),
        contentPadding = 18.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassBadge(text = sourceTag, color = accent)
                GlassBadge(
                    text = if (audioEnabled) "AUDIO ON" else "SHADOW MODE",
                    color = if (audioEnabled) IrisPalette.Mint else IrisPalette.TextSecondary,
                )
            }

            Text(
                text = headline,
                color = IrisPalette.TextPrimary,
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SectorSegment("Left", activeSector == HorizontalSector.LEFT, accent, Modifier.weight(1f))
                SectorSegment("Ahead", activeSector == HorizontalSector.CENTER, accent, Modifier.weight(1f))
                SectorSegment("Right", activeSector == HorizontalSector.RIGHT, accent, Modifier.weight(1f))
            }

            // Fixed 2-line footer so card height stays completely stable on every frame.
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = reason,
                    color = IrisPalette.TextSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = focusSummary,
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
private fun SectorSegment(
    label: String,
    active: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    val bg by animateColorAsState(
        targetValue = if (active) accent.copy(alpha = 0.26f) else Color.White.copy(alpha = 0.05f),
        animationSpec = tween(180),
        label = "sectorBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (active) accent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.12f),
        animationSpec = tween(180),
        label = "sectorBorder",
    )
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (active) IrisPalette.TextPrimary else IrisPalette.TextTertiary,
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
        )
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
                .height(92.dp),
            cornerRadius = 22.dp,
            contentPadding = 14.dp,
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "AUDIO OUTPUT",
                    color = IrisPalette.TextTertiary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp,
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = shortAudioModeLabel(audioMode),
                        color = IrisPalette.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Tap to cycle",
                        color = IrisPalette.Cyan,
                        fontSize = 12.sp,
                    )
                }
            }
        }

        TactileGlassButton(
            onClick = onToggleDecisionAudio,
            contentDescriptionText = if (fusedAudioEnabled) {
                "Disable fused scene guidance audio"
            } else {
                "Enable experimental fused scene guidance audio"
            },
            stateDescriptionText = if (fusedAudioEnabled) "Active" else "Shadow mode, silent",
            modifier = Modifier
                .weight(1f)
                .height(92.dp),
            cornerRadius = 22.dp,
            glowAccent = if (fusedAudioEnabled) IrisPalette.Mint else null,
            contentPadding = 14.dp,
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "FUSED AUDIO",
                        color = IrisPalette.TextTertiary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp,
                    )
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (fusedAudioEnabled) IrisPalette.Mint else IrisPalette.TextTertiary),
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (fusedAudioEnabled) "Active" else "Shadow Mode",
                        color = IrisPalette.TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (fusedAudioEnabled) "Experimental cues on" else "Silent diagnostic",
                        color = if (fusedAudioEnabled) IrisPalette.Mint else IrisPalette.TextSecondary,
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
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp,
            modifier = Modifier.padding(start = 4.dp),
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
                    tint = IrisPalette.GlassBase,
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
            .border(0.8.dp, color.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 11.sp,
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
        cornerRadius = 24.dp,
        tint = IrisPalette.GlassBase,
        accentBorder = IrisPalette.Indigo.copy(alpha = 0.5f),
        contentPadding = 16.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val accelLabel = when (val s = state.detectorStatus) {
                is DetectorStatus.Ready -> "${s.tier} · ${s.inputSizePx}px"
                is DetectorStatus.ModelMissing -> "Model Missing (CPU ready)"
                is DetectorStatus.Error -> "Error: ${s.message}"
            }
            Text(
                text = "CAMERA & TELEMETRY",
                color = IrisPalette.TextTertiary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp,
            )
            Text(accelLabel, color = IrisPalette.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricChip("p50", "${state.latency.p50Ms.roundToInt()}ms", Modifier.weight(1f))
                MetricChip("p95", "${state.latency.p95Ms.roundToInt()}ms", Modifier.weight(1f))
                MetricChip(
                    "FPS",
                    "${state.latency.fps.roundToInt()}/${state.pipelineConfig.targetFps}",
                    Modifier.weight(1f),
                )
            }

            Text(
                text = "Motion: ${state.motionState}  ·  Thermal: ${state.thermalLevel}",
                color = IrisPalette.TextSecondary,
                fontSize = 12.sp,
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black)
                    .border(0.8.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp)),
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

            // Fixed-height obstacle list container so detections never cause scroll jumps.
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
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(0.75.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, color = IrisPalette.TextTertiary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        Text(value, color = IrisPalette.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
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
        cornerRadius = 24.dp,
        contentPadding = 16.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Relative Depth",
                    color = IrisPalette.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (!stale && (view?.runtimeMs ?: 0L) > 0L) "${view?.runtimeMs} ms" else "",
                    color = IrisPalette.TextTertiary,
                    fontSize = 12.sp,
                )
            }
            Text(
                text = when {
                    stale -> "Depth delayed · no current estimate"
                    view == null -> "Waiting for depth…"
                    else -> view?.message.orEmpty()
                },
                color = IrisPalette.Amber,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // Fixed-height frame prevents scroll jumping when depth toggles between valid and uncertain.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .clip(RoundedCornerShape(16.dp))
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
            Text(
                text = "Orange is nearer · blue is farther. Cannot confirm a clear path.",
                color = IrisPalette.TextTertiary,
                fontSize = 12.sp,
            )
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
        cornerRadius = 24.dp,
        contentPadding = 16.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Scene Features",
                    color = IrisPalette.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (!stale && (view?.runtimeMs ?: 0L) > 0L) "${view?.runtimeMs} ms" else "",
                    color = IrisPalette.TextTertiary,
                    fontSize = 12.sp,
                )
            }
            // Fixed height prevents scroll jumps when features appear/disappear.
            Box(Modifier.fillMaxWidth().height(172.dp)) {
                SurfaceResult(view, stale)
            }
            Text(
                text = "May miss steps. Door opening and stair direction unknown.",
                color = IrisPalette.TextTertiary,
                fontSize = 12.sp,
            )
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
                                .clip(RoundedCornerShape(14.dp))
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
