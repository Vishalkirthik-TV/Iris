package org.eyephone.app.ui

import android.os.SystemClock
import android.view.ViewGroup
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import org.eyephone.core.perception.DepthView
import org.eyephone.core.perception.SurfaceView
import androidx.camera.core.Preview
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.roundToInt
import org.eyephone.app.ReflexUiState
import org.eyephone.core.perception.DetectorStatus

private val BgDark = Color(0xFF0A0D12)
private val SurfaceDark = Color(0xFF151B24)
private val AccentGreen = Color(0xFF22C55E)
private val AccentAmber = Color(0xFFF59E0B)
private val AccentRed = Color(0xFFEF4444)
private val TextPrimary = Color(0xFFF8FAFC)
private val TextMuted = Color(0xFF94A3B8)

@Composable
fun EyePhoneScreen(
    depthViews: StateFlow<DepthView?>,
    surfaceViews: StateFlow<SurfaceView?>,
    state: ReflexUiState,
    onRequestPermission: () -> Unit,
    onToggleReflex: (Preview.SurfaceProvider?) -> Unit,
    onCycleAudioMode: () -> Unit,
    onPlayCalibrationPing: () -> Unit,
) {
    var showSightedHud by remember { mutableStateOf(false) }
    var surfaceProvider by remember { mutableStateOf<Preview.SurfaceProvider?>(null) }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .safeDrawingPadding(),
        color = BgDark,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "eyePhone — Fast Reflex",
                color = TextPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() },
            )

            // Safety companion banner (DEC-007)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, AccentAmber, RoundedCornerShape(12.dp))
                    .background(SurfaceDark, RoundedCornerShape(12.dp))
                    .padding(12.dp)
                    .semantics {
                        contentDescription =
                            "Safety notice: Orientation and Mobility companion only. Always use alongside your white cane or guide dog."
                    },
            ) {
                Text(
                    text = "O&M Companion Only — Always use alongside your white cane or guide dog.",
                    color = AccentAmber,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            // Detector status notice when .tflite weights are not yet bundled
            if (state.detectorStatus is DetectorStatus.ModelMissing) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, AccentAmber, RoundedCornerShape(12.dp))
                        .background(SurfaceDark, RoundedCornerShape(12.dp))
                        .padding(12.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                ) {
                    Text(
                        text = "Model weights not bundled (${state.detectorStatus.expectedAssetPath}). Run ml/export_yolo11n.py to enable live YOLO11n detection. Spatial audio & telemetry can still be tested below.",
                        color = TextPrimary,
                        fontSize = 13.sp,
                    )
                }
            }

            if (!state.hasCameraPermission) {
                Button(
                    onClick = onRequestPermission,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(96.dp)
                        .semantics {
                            contentDescription = "Grant camera permission to start obstacle detection"
                        },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentAmber, contentColor = BgDark),
                ) {
                    Text("Grant Camera Permission", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                val activeText = if (state.isRunning) "Pause Reflex Detection" else "Start Reflex Detection"
                val statusDesc = if (state.isRunning) "Running" else "Paused"
                Button(
                    onClick = { onToggleReflex(if (showSightedHud) surfaceProvider else null) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .semantics {
                            contentDescription = activeText
                            stateDescription = statusDesc
                        },
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (state.isRunning) AccentRed else AccentGreen,
                        contentColor = BgDark,
                    ),
                ) {
                    Text(activeText, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                }
            }

            Button(
                onClick = onCycleAudioMode,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .semantics {
                        contentDescription = "Cycle audio alert mode. Current: ${state.audioMode.label}"
                    },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SurfaceDark, contentColor = TextPrimary),
            ) {
                Text("Audio: ${state.audioMode.label}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }

            OutlinedButton(
                onClick = onPlayCalibrationPing,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .semantics {
                        contentDescription = "Test 3D stereo spatial ping left, center, and right"
                    },
                shape = RoundedCornerShape(14.dp),
            ) {
                Text("Test Spatial Ping (L → C → R)", color = TextPrimary, fontSize = 16.sp)
            }

            OutlinedButton(
                onClick = { showSightedHud = !showSightedHud },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .semantics {
                        contentDescription = if (showSightedHud) "Hide sighted telemetry HUD" else "Show sighted telemetry HUD"
                    },
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(
                    if (showSightedHud) "Hide Sighted Debug HUD" else "Show Sighted Debug HUD",
                    color = TextMuted,
                    fontSize = 14.sp,
                )
            }

            if (state.isRunning) {
                SurfaceMonitor(surfaceViews)
                DepthMonitor(depthViews)
                val focus = state.focus
                val message = if (focus == null) "No current detection" else {
                    val direction = when {
                        focus.bearing < -0.35f -> "left"
                        focus.bearing > 0.35f -> "right"
                        else -> "ahead"
                    }
                    "Focus: ${focus.label} $direction · ${focus.severity.name.lowercase()}"
                }
                Text(message, color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            if (state.recent.isNotEmpty()) {
                Text(
                    "Recent objects (newest first): " + state.recent.joinToString { it.label },
                    color = TextMuted, fontSize = 15.sp,
                )
            }

            if (showSightedHud) {
                SightedDebugHud(
                    state = state,
                    onSurfaceReady = { surfaceProvider = it },
                )
            }

            state.lastError?.let { err ->
                Text(
                    text = "Warning: $err",
                    color = AccentRed,
                    fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun SightedDebugHud(
    state: ReflexUiState,
    onSurfaceReady: (Preview.SurfaceProvider) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceDark, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val accelLabel = when (val s = state.detectorStatus) {
            is DetectorStatus.Ready -> "${s.tier} (${s.inputSizePx}px)"
            is DetectorStatus.ModelMissing -> "MODEL MISSING (CPU baseline ready)"
            is DetectorStatus.Error -> "ERROR: ${s.message}"
        }
        Text("Accelerator: $accelLabel", color = TextPrimary, fontSize = 13.sp)
        Text("Depth Tier: ${state.depthTier}", color = TextPrimary, fontSize = 13.sp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("p50: ${state.latency.p50Ms.roundToInt()}ms", color = TextMuted, fontSize = 13.sp)
            Text("p95: ${state.latency.p95Ms.roundToInt()}ms", color = TextMuted, fontSize = 13.sp)
            Text("FPS: ${state.latency.fps.roundToInt()}/${state.pipelineConfig.targetFps}", color = TextMuted, fontSize = 13.sp)
        }
        Text(
            "Motion: ${state.motionState} | Thermal: ${state.thermalLevel}",
            color = TextMuted,
            fontSize = 12.sp,
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
                .background(Color.Black, RoundedCornerShape(10.dp)),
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

        if (state.hazards.isEmpty()) {
            Text("No active obstacles tracked.", color = TextMuted, fontSize = 12.sp)
        } else {
            Spacer(modifier = Modifier.height(2.dp))
            state.hazards.take(5).forEach { h ->
                val dist = ((h.distanceMeters * 10f).roundToInt() / 10f)
                Text(
                    text = "[${h.severity}] ${h.label} • ${dist}m • pan ${"%.2f".format(h.bearing)}",
                    color = TextPrimary,
                    fontSize = 13.sp,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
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
    Column(Modifier.fillMaxWidth().background(SurfaceDark, RoundedCornerShape(14.dp)).padding(14.dp)) {
        Text("Relative depth · experimental", color = TextPrimary, fontWeight = FontWeight.Bold)
        Text(
            when {
                stale -> "Depth delayed · no current estimate"
                view == null -> "Waiting for depth"
                else -> view?.message.orEmpty()
            },
            color = AccentAmber, fontSize = 15.sp,
        )
        val bitmap = view?.bitmap
        if (!stale && bitmap != null) {
            Image(
                bitmap = remember(bitmap) { bitmap.asImageBitmap() },
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().height(200.dp).padding(vertical = 6.dp),
            )
            Text("Orange is nearer, blue is farther · ${view?.runtimeMs} ms", color = TextMuted, fontSize = 13.sp)
        }
        Text("Compares regions in this view only. Cannot confirm a clear path.", color = TextMuted, fontSize = 13.sp)
    }
}

@Composable
private fun SurfaceMonitor(views: StateFlow<SurfaceView?>) {
    val current by views.collectAsStateWithLifecycle()
    val view = current
    val captured = view?.captured ?: 0L
    val expires = captured + 1500L
    var stale by remember(captured) { mutableStateOf(captured > 0 && SystemClock.elapsedRealtime() >= expires) }
    LaunchedEffect(captured) {
        if (captured > 0) {
            delay((expires - SystemClock.elapsedRealtime()).coerceAtLeast(0))
            stale = true
        }
    }
    Column(Modifier.fillMaxWidth().background(SurfaceDark, RoundedCornerShape(14.dp)).padding(14.dp)) {
        Text("Scene features · experimental", color = TextPrimary, fontWeight = FontWeight.Bold)
        // Keep the depth panel in place when the mask disappears between scans.
        Column(Modifier.fillMaxWidth().heightIn(min = 202.dp)) {
            SurfaceResult(view, stale)
        }
        Text("May miss steps. Door opening and stair direction unknown.", color = TextMuted, fontSize = 13.sp)
    }
}

@Composable
private fun SurfaceResult(view: SurfaceView?, stale: Boolean) {
    when {
        stale -> Text("Waiting for a fresh scan", color = AccentAmber)
        view == null -> Text("Scanning scene…", color = TextMuted)
        else -> {
            Text(view.status, color = AccentAmber)
            view.mask?.let { mask ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Image(
                        bitmap = remember(mask) { mask.asImageBitmap() },
                        contentDescription = null,
                        modifier = Modifier.weight(1f).height(136.dp),
                    )
                    Column(Modifier.weight(1.3f).padding(start = 10.dp)) {
                        view.regions.forEach { (feature, position) ->
                            Text("${feature.title} · $position", color = Color(feature.color), fontSize = 15.sp)
                        }
                    }
                }
            }
            if (view.runtimeMs > 0) Text("Scan time ${view.runtimeMs} ms", color = TextMuted, fontSize = 13.sp)
        }
    }
}
