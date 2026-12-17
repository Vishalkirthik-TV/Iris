package org.eyephone.app.ui

import android.view.ViewGroup
import androidx.camera.core.Preview
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import org.eyephone.app.touchscreen.InvisibleTouchscreenCoordinator
import org.eyephone.app.touchscreen.TouchscreenMode
import org.eyephone.app.touchscreen.TouchscreenUiState
import org.eyephone.core.tracker.Point2D

@Composable
internal fun InvisibleTouchscreenScreen(
    state: TouchscreenUiState,
    liveFingertip: StateFlow<Point2D?>,
    hasCameraPermission: Boolean,
    onRequestCameraPermission: () -> Unit,
    onStartCamera: (Preview.SurfaceProvider?) -> Unit,
    onStopCamera: () -> Unit,
    onSetMode: (TouchscreenMode) -> Unit,
    onSelectPanel: (String) -> Unit,
    onSelectTargetControl: (String?) -> Unit,
    onRegisterPanel: (String) -> Unit,
    onAddSamplePanel: () -> Unit,
    onDeletePanel: (String) -> Unit,
    onToggleSpeech: () -> Unit,
    onSimulateFingertip: (Point2D) -> Unit,
    modifier: Modifier = Modifier,
) {
    var surfaceProvider by remember { mutableStateOf<Preview.SurfaceProvider?>(null) }
    var panelNameInput by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        onDispose {
            onStopCamera()
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "touch_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.semantics { heading() }) {
                    Text(
                        text = "Invisible Touch",
                        color = IrisPalette.TextPrimary,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.7).sp,
                    )
                    Text(
                        text = "Appliance panels · OCR + Hands + Perspective",
                        color = IrisPalette.TextSecondary,
                        fontSize = 12.sp,
                    )
                }
                GlassBadge(
                    text = if (state.handTrackerReady) "HANDS ON" else "OCR ONLY",
                    color = if (state.handTrackerReady) IrisPalette.Mint else IrisPalette.Amber,
                )
            }
        }

        // Mode segmented glass control
        item(key = "touch_mode_switch") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TactileGlassButton(
                    onClick = { onSetMode(TouchscreenMode.GUIDE) },
                    contentDescriptionText = "Switch to Guide Mode to locate controls with your finger",
                    stateDescriptionText = if (state.mode == TouchscreenMode.GUIDE) "Selected" else "Not selected",
                    modifier = Modifier.weight(1f),
                    cornerRadius = 18.dp,
                    glowAccent = if (state.mode == TouchscreenMode.GUIDE) IrisPalette.Cyan else null,
                    contentPadding = 12.dp,
                ) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "Guide Finger",
                            color = if (state.mode == TouchscreenMode.GUIDE) IrisPalette.TextPrimary else IrisPalette.TextSecondary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                TactileGlassButton(
                    onClick = { onSetMode(TouchscreenMode.REGISTER) },
                    contentDescriptionText = "Switch to Register Panel mode to scan a new appliance control panel",
                    stateDescriptionText = if (state.mode == TouchscreenMode.REGISTER) "Selected" else "Not selected",
                    modifier = Modifier.weight(1f),
                    cornerRadius = 18.dp,
                    glowAccent = if (state.mode == TouchscreenMode.REGISTER) IrisPalette.Indigo else null,
                    contentPadding = 12.dp,
                ) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "Register Panel",
                            color = if (state.mode == TouchscreenMode.REGISTER) IrisPalette.TextPrimary else IrisPalette.TextSecondary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        // Camera start/stop + speech toggle
        item(key = "touch_camera_controls") {
            if (!hasCameraPermission) {
                TactileGlassButton(
                    onClick = onRequestCameraPermission,
                    contentDescriptionText = "Grant camera permission for Invisible Touchscreen",
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 22.dp,
                    glowAccent = IrisPalette.Amber,
                    contentPadding = 16.dp,
                ) {
                    Text("Grant Camera Permission", color = IrisPalette.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TactileGlassButton(
                        onClick = {
                            if (state.isActive) onStopCamera() else onStartCamera(surfaceProvider)
                        },
                        contentDescriptionText = if (state.isActive) "Stop panel camera" else "Start panel camera",
                        stateDescriptionText = if (state.isActive) "Running" else "Stopped",
                        modifier = Modifier.weight(1.4f),
                        cornerRadius = 20.dp,
                        tint = if (state.isActive) Color(0xCC241118) else Color(0xCC0D231D),
                        glowAccent = if (state.isActive) IrisPalette.Coral else IrisPalette.Mint,
                        contentPadding = 14.dp,
                    ) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(
                                text = if (state.isActive) "Stop Panel Camera" else "Start Panel Camera",
                                color = IrisPalette.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    TactileGlassButton(
                        onClick = onToggleSpeech,
                        contentDescriptionText = if (state.speechEnabled) "Mute touchscreen voice guidance" else "Enable touchscreen voice guidance",
                        stateDescriptionText = if (state.speechEnabled) "Voice on" else "Voice muted",
                        modifier = Modifier.weight(0.8f),
                        cornerRadius = 20.dp,
                        glowAccent = if (state.speechEnabled) IrisPalette.Cyan else null,
                        contentPadding = 14.dp,
                    ) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(
                                text = if (state.speechEnabled) "Voice ON" else "Muted",
                                color = if (state.speechEnabled) IrisPalette.Cyan else IrisPalette.TextSecondary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }

        // Live Guidance Hero Card (Guide Mode)
        if (state.mode == TouchscreenMode.GUIDE) {
            item(key = "touch_guidance_card") {
                val guidance = state.guidance
                val accent = when {
                    guidance?.isOnTarget == true -> IrisPalette.Mint
                    guidance?.hoveredControl != null -> IrisPalette.Cyan
                    else -> IrisPalette.Indigo
                }
                LiquidGlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = guidance?.message ?: "Select or register a panel to start finger guidance"
                        },
                    cornerRadius = 24.dp,
                    tint = IrisPalette.GlassElevated,
                    accentBorder = accent.copy(alpha = 0.7f),
                    contentPadding = 16.dp,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlassBadge(
                                text = guidance?.alignmentMode?.uppercase() ?: "READY",
                                color = accent,
                            )
                            Text(
                                text = state.selectedPanel?.name ?: "No panel selected",
                                color = IrisPalette.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Text(
                            text = guidance?.message ?: if (state.selectedPanel == null) {
                                "Register an appliance panel or load the sample microwave below."
                            } else {
                                "Start camera and point your index finger at ${state.selectedPanel?.name}."
                            },
                            color = IrisPalette.TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 26.sp,
                        )
                    }
                }
            }
        }

        // Live Camera + Pixel-Aligned AR Overlay Card (matches exact camera frame aspect ratio)
        item(key = "touch_camera_preview") {
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 24.dp,
                contentPadding = 12.dp,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(state.frameAspectRatio.coerceIn(0.60f, 1.35f))
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black)
                            .pointerInput(state.selectedPanel?.id, state.targetControlId) {
                                detectTapGestures { offset ->
                                    if (!state.isActive && state.selectedPanel != null) {
                                        onSimulateFingertip(
                                            Point2D(
                                                x = (offset.x / size.width).coerceIn(0f, 1f),
                                                y = (offset.y / size.height).coerceIn(0f, 1f),
                                            ),
                                        )
                                    }
                                }
                            }
                            .pointerInput(state.selectedPanel?.id, state.targetControlId) {
                                detectDragGestures { change, _ ->
                                    if (!state.isActive && state.selectedPanel != null) {
                                        change.consume()
                                        onSimulateFingertip(
                                            Point2D(
                                                x = (change.position.x / size.width).coerceIn(0f, 1f),
                                                y = (change.position.y / size.height).coerceIn(0f, 1f),
                                            ),
                                        )
                                    }
                                }
                            },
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
                                    surfaceProvider = this.surfaceProvider
                                }
                            },
                        )

                        // Static / low-frequency overlay: ROI boundary + OCR boxes / Panel controls
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height
                            val roi = InvisibleTouchscreenCoordinator.ROI_BOX
                            val roiL = roi.left * w
                            val roiT = roi.top * h
                            val roiR = roi.right * w
                            val roiB = roi.bottom * h

                            // Dim area outside the OCR scan boundary so the user knows only inside is read.
                            val dim = Color(0x7A05070B)
                            drawRect(dim, Offset(0f, 0f), Size(w, roiT))
                            drawRect(dim, Offset(0f, roiB), Size(w, h - roiB))
                            drawRect(dim, Offset(0f, roiT), Size(roiL, roiB - roiT))
                            drawRect(dim, Offset(roiR, roiT), Size(w - roiR, roiB - roiT))

                            // Crisp ROI viewfinder border
                            drawRoundRect(
                                color = IrisPalette.Cyan.copy(alpha = 0.80f),
                                topLeft = Offset(roiL, roiT),
                                size = Size(roiR - roiL, roiB - roiT),
                                cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                                style = Stroke(width = 1.6.dp.toPx()),
                            )

                            if (state.mode == TouchscreenMode.REGISTER) {
                                state.liveOcr.forEach { obs ->
                                    val b = obs.box
                                    drawRoundRect(
                                        color = IrisPalette.Cyan.copy(alpha = 0.16f),
                                        topLeft = Offset(b.left * w, b.top * h),
                                        size = Size(b.width * w, b.height * h),
                                        cornerRadius = CornerRadius(8f, 8f),
                                    )
                                    drawRoundRect(
                                        color = IrisPalette.Cyan,
                                        topLeft = Offset(b.left * w, b.top * h),
                                        size = Size(b.width * w, b.height * h),
                                        cornerRadius = CornerRadius(8f, 8f),
                                        style = Stroke(width = 1.8.dp.toPx()),
                                    )
                                }
                            } else {
                                val panel = state.selectedPanel
                                panel?.controls?.forEach { ctrl ->
                                    val b = ctrl.box
                                    val isHovered = state.guidance?.hoveredControl?.id == ctrl.id
                                    val isTarget = state.targetControlId == ctrl.id
                                    val boxColor = when {
                                        isHovered && isTarget -> IrisPalette.Mint
                                        isHovered -> IrisPalette.Cyan
                                        isTarget -> IrisPalette.Amber
                                        else -> Color.White.copy(alpha = 0.45f)
                                    }
                                    drawRoundRect(
                                        color = boxColor.copy(alpha = if (isHovered) 0.28f else 0.10f),
                                        topLeft = Offset(b.left * w, b.top * h),
                                        size = Size(b.width * w, b.height * h),
                                        cornerRadius = CornerRadius(10f, 10f),
                                    )
                                    drawRoundRect(
                                        color = boxColor,
                                        topLeft = Offset(b.left * w, b.top * h),
                                        size = Size(b.width * w, b.height * h),
                                        cornerRadius = CornerRadius(10f, 10f),
                                        style = Stroke(width = (if (isHovered || isTarget) 2.4f else 1.2f).dp.toPx()),
                                    )
                                }
                            }
                        }

                        // Isolated high-frequency fingertip dot overlay (30fps fluid without screen recomposition)
                        FingertipDotOverlay(liveFingertip = liveFingertip)

                        if (!state.isActive) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(10.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(Color(0xB305070B))
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = if (state.selectedPanel != null) {
                                        "Camera stopped · drag inside box to test finger guidance"
                                    } else {
                                        "Align panel inside blue box · tap Start Panel Camera"
                                    },
                                    color = IrisPalette.TextSecondary,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }

                    Text(
                        text = "${state.handTrackerStatus} · In-box OCR labels: ${state.liveOcr.size}",
                        color = IrisPalette.TextTertiary,
                        fontSize = 12.sp,
                    )
                }
            }
        }

        // Register Panel form
        if (state.mode == TouchscreenMode.REGISTER) {
            item(key = "touch_register_form") {
                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 22.dp,
                    accentBorder = IrisPalette.Indigo.copy(alpha = 0.6f),
                    contentPadding = 16.dp,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "REGISTER NEW APPLIANCE PANEL",
                            color = IrisPalette.TextTertiary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.06f))
                                .border(0.8.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            if (panelNameInput.isEmpty()) {
                                Text("Appliance name (e.g., Kitchen Microwave)", color = IrisPalette.TextTertiary, fontSize = 14.sp)
                            }
                            BasicTextField(
                                value = panelNameInput,
                                onValueChange = { panelNameInput = it },
                                singleLine = true,
                                textStyle = TextStyle(color = IrisPalette.TextPrimary, fontSize = 14.sp),
                                cursorBrush = SolidColor(IrisPalette.Cyan),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics { contentDescription = "Appliance panel name input" },
                            )
                        }

                        if (state.liveOcr.isNotEmpty()) {
                            Text(
                                text = "Detected labels: " + state.liveOcr.take(8).joinToString(" · ") { it.label },
                                color = IrisPalette.Cyan,
                                fontSize = 12.sp,
                            )
                        }

                        TactileGlassButton(
                            onClick = {
                                onRegisterPanel(panelNameInput)
                                panelNameInput = ""
                            },
                            contentDescriptionText = "Save detected button labels as a registered appliance panel",
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 18.dp,
                            tint = Color(0xCC0D231D),
                            glowAccent = IrisPalette.Mint,
                            contentPadding = 14.dp,
                        ) {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Capture & Save Panel (${state.liveOcr.size} labels)",
                                    color = IrisPalette.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Target Control selector (Guide Mode)
        val activePanel = state.selectedPanel
        if (state.mode == TouchscreenMode.GUIDE && activePanel != null) {
            item(key = "touch_target_controls") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "FIND CONTROL ON ${activePanel.name.uppercase()}",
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
                        TactileGlassButton(
                            onClick = { onSelectTargetControl(null) },
                            contentDescriptionText = "Explore all controls without a specific target",
                            cornerRadius = 999.dp,
                            glowAccent = if (state.targetControlId == null) IrisPalette.Cyan else null,
                            contentPadding = 10.dp,
                        ) {
                            Text(
                                text = "Explore All",
                                color = IrisPalette.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }
                        activePanel.controls.forEach { ctrl ->
                            val isSelected = state.targetControlId == ctrl.id
                            TactileGlassButton(
                                onClick = { onSelectTargetControl(ctrl.id) },
                                contentDescriptionText = "Guide finger to ${ctrl.label} button",
                                stateDescriptionText = if (isSelected) "Selected target" else "Not selected",
                                cornerRadius = 999.dp,
                                glowAccent = if (isSelected) IrisPalette.Amber else null,
                                contentPadding = 10.dp,
                            ) {
                                Text(
                                    text = ctrl.label,
                                    color = if (isSelected) IrisPalette.Amber else IrisPalette.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Saved Panels shelf + Sample Microwave quick loader
        item(key = "touch_saved_panels") {
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                contentPadding = 16.dp,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "REGISTERED PANELS (${state.registeredPanels.size})",
                            color = IrisPalette.TextTertiary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                        )
                        TactileGlassButton(
                            onClick = onAddSamplePanel,
                            contentDescriptionText = "Load sample microwave panel to test fingertip guidance",
                            cornerRadius = 12.dp,
                            glowAccent = IrisPalette.Cyan,
                            contentPadding = 8.dp,
                        ) {
                            Text("+ Sample Panel", color = IrisPalette.Cyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    if (state.registeredPanels.isEmpty()) {
                        Text(
                            text = "No panels saved yet. Tap '+ Sample Panel' to try immediately, or switch to 'Register Panel' and point at any microwave/washer.",
                            color = IrisPalette.TextSecondary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                        )
                    } else {
                        state.registeredPanels.forEach { panel ->
                            val selected = panel.id == state.selectedPanel?.id
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TactileGlassButton(
                                    onClick = { onSelectPanel(panel.id) },
                                    contentDescriptionText = "Select registered panel ${panel.name} with ${panel.controls.size} controls",
                                    stateDescriptionText = if (selected) "Selected" else "Not selected",
                                    modifier = Modifier.weight(1f),
                                    cornerRadius = 16.dp,
                                    glowAccent = if (selected) IrisPalette.Mint else null,
                                    contentPadding = 12.dp,
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = panel.name,
                                            color = IrisPalette.TextPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${panel.controls.size} buttons",
                                            color = IrisPalette.TextSecondary,
                                            fontSize = 12.sp,
                                        )
                                    }
                                }
                                TactileGlassButton(
                                    onClick = { onDeletePanel(panel.id) },
                                    contentDescriptionText = "Delete registered panel ${panel.name}",
                                    cornerRadius = 14.dp,
                                    contentPadding = 10.dp,
                                ) {
                                    Text("×", color = IrisPalette.Coral, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }

        state.lastError?.let { err ->
            item(key = "touch_error") {
                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 18.dp,
                    tint = Color(0xCC261116),
                    accentBorder = IrisPalette.Crimson,
                    contentPadding = 12.dp,
                ) {
                    Text(err, color = IrisPalette.Coral, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun FingertipDotOverlay(liveFingertip: StateFlow<Point2D?>) {
    val tip by liveFingertip.collectAsStateWithLifecycle()
    Canvas(modifier = Modifier.fillMaxSize()) {
        val p = tip ?: return@Canvas
        val center = Offset(p.x.coerceIn(0f, 1f) * size.width, p.y.coerceIn(0f, 1f) * size.height)
        drawCircle(color = IrisPalette.Mint.copy(alpha = 0.34f), radius = 16.dp.toPx(), center = center)
        drawCircle(color = IrisPalette.Mint, radius = 7.dp.toPx(), center = center)
        drawCircle(color = Color.White, radius = 3.dp.toPx(), center = center)
    }
}
