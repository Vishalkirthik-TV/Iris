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
import androidx.compose.ui.text.font.FontFamily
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
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header matching mockup: Invisible Touch + OCR ONLY / HANDS ON pill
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
                        text = "OCR + Hands + Tilt Correction",
                        color = IrisPalette.TextSecondary,
                        fontSize = 13.sp,
                    )
                }
                GlassBadge(
                    text = if (state.handTrackerReady) "HANDS ON" else "OCR ONLY",
                    color = if (state.handTrackerReady) IrisPalette.Mint else IrisPalette.Amber,
                )
            }
        }

        // 2x2 Tactile Control Grid matching mockup
        item(key = "touch_control_grid") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TactileGlassButton(
                        onClick = { onSetMode(TouchscreenMode.GUIDE) },
                        contentDescriptionText = "Switch to Guide Finger mode",
                        stateDescriptionText = if (state.mode == TouchscreenMode.GUIDE) "Selected" else "Not selected",
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                        cornerRadius = 12.dp,
                        tint = IrisPalette.TertiaryFill,
                        glowAccent = if (state.mode == TouchscreenMode.GUIDE) IrisPalette.Cyan else null,
                        contentPadding = 10.dp,
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "Guide Finger",
                                color = IrisPalette.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    TactileGlassButton(
                        onClick = { onSetMode(TouchscreenMode.REGISTER) },
                        contentDescriptionText = "Switch to Register Panel mode",
                        stateDescriptionText = if (state.mode == TouchscreenMode.REGISTER) "Selected" else "Not selected",
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp),
                        cornerRadius = 12.dp,
                        tint = IrisPalette.TertiaryFill,
                        glowAccent = if (state.mode == TouchscreenMode.REGISTER) IrisPalette.Indigo else null,
                        contentPadding = 10.dp,
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "Register Panel",
                                color = IrisPalette.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                if (!hasCameraPermission) {
                    TactileGradientButton(
                        onClick = onRequestCameraPermission,
                        contentDescriptionText = "Grant camera permission for Invisible Touch",
                        topColor = IrisPalette.Amber,
                        bottomColor = Color(0xFFD97706),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        cornerRadius = 12.dp,
                        contentPadding = 12.dp,
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("Grant Camera Permission", color = IrisPalette.TextOnBrand, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TactileGradientButton(
                            onClick = {
                                if (state.isActive) onStopCamera() else onStartCamera(surfaceProvider)
                            },
                            contentDescriptionText = if (state.isActive) "Stop panel camera" else "Start panel camera",
                            stateDescriptionText = if (state.isActive) "Running" else "Stopped",
                            topColor = if (state.isActive) IrisPalette.CoralTop else IrisPalette.MintTop,
                            bottomColor = if (state.isActive) IrisPalette.CoralBottom else IrisPalette.MintBottom,
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp),
                            cornerRadius = 12.dp,
                            contentPadding = 10.dp,
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (state.isActive) "Stop Camera" else "Start Panel Camera",
                                    color = IrisPalette.TextOnBrand,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }

                        if (state.speechEnabled) {
                            TactileGradientButton(
                                onClick = onToggleSpeech,
                                contentDescriptionText = "Mute touchscreen voice guidance",
                                stateDescriptionText = "Voice on",
                                topColor = IrisPalette.CyanTop,
                                bottomColor = IrisPalette.CyanBottom,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp),
                                cornerRadius = 12.dp,
                                contentPadding = 10.dp,
                            ) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "Voice ON",
                                        color = IrisPalette.TextOnBrand,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        } else {
                            TactileGlassButton(
                                onClick = onToggleSpeech,
                                contentDescriptionText = "Enable touchscreen voice guidance",
                                stateDescriptionText = "Voice muted",
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp),
                                cornerRadius = 12.dp,
                                contentPadding = 10.dp,
                            ) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "Voice OFF",
                                        color = IrisPalette.TextSecondary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Active Instruction Card matching mockup
        if (state.mode == TouchscreenMode.GUIDE) {
            item(key = "touch_guidance_card") {
                val guidance = state.guidance
                val accent = when {
                    guidance?.isOnTarget == true -> IrisPalette.Mint
                    guidance?.hoveredControl != null -> IrisPalette.Cyan
                    else -> IrisPalette.Mint
                }
                LiquidGlassCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = guidance?.message ?: "Select or register a panel to start finger guidance"
                        },
                    cornerRadius = 16.dp,
                    tint = IrisPalette.GlassBase,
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
                                "Register an appliance panel or load Sample Microwave below."
                            } else {
                                "Start camera and point your index finger inside the blue scan box."
                            },
                            color = IrisPalette.TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            lineHeight = 23.sp,
                        )
                    }
                }
            }
        }

        // Framed Blue Scan Box Viewport matching mockup
        item(key = "touch_camera_preview") {
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 16.dp,
                contentPadding = 12.dp,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "BLUE SCAN BOX · ML KIT OCR",
                            color = IrisPalette.Cyan,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                        Text(
                            text = "3–6 CM",
                            color = IrisPalette.Cyan,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(state.frameAspectRatio.coerceIn(0.65f, 1.35f))
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF060910))
                            .border(1.5.dp, IrisPalette.Cyan.copy(alpha = 0.85f), RoundedCornerShape(14.dp))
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

                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height
                            val roi = InvisibleTouchscreenCoordinator.ROI_BOX
                            val roiL = roi.left * w
                            val roiT = roi.top * h
                            val roiR = roi.right * w
                            val roiB = roi.bottom * h

                            val dim = Color(0x6605070B)
                            drawRect(dim, Offset(0f, 0f), Size(w, roiT))
                            drawRect(dim, Offset(0f, roiB), Size(w, h - roiB))
                            drawRect(dim, Offset(0f, roiT), Size(roiL, roiB - roiT))
                            drawRect(dim, Offset(roiR, roiT), Size(w - roiR, roiB - roiT))

                            drawRoundRect(
                                color = IrisPalette.Cyan.copy(alpha = 0.85f),
                                topLeft = Offset(roiL, roiT),
                                size = Size(roiR - roiL, roiB - roiT),
                                cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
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
                                state.selectedPanel?.controls?.forEach { ctrl ->
                                    val b = ctrl.box
                                    val isHovered = state.guidance?.hoveredControl?.id == ctrl.id
                                    val isTarget = state.targetControlId == ctrl.id
                                    val boxColor = when {
                                        isHovered && isTarget -> IrisPalette.Mint
                                        isHovered -> IrisPalette.Cyan
                                        isTarget -> IrisPalette.Amber
                                        else -> IrisPalette.HairlineBorder
                                    }
                                    drawRoundRect(
                                        color = if (isHovered) boxColor.copy(alpha = 0.28f) else IrisPalette.TertiaryFill.copy(alpha = 0.65f),
                                        topLeft = Offset(b.left * w, b.top * h),
                                        size = Size(b.width * w, b.height * h),
                                        cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                                    )
                                    drawRoundRect(
                                        color = boxColor,
                                        topLeft = Offset(b.left * w, b.top * h),
                                        size = Size(b.width * w, b.height * h),
                                        cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                                        style = Stroke(width = (if (isHovered || isTarget) 2.2f else 1.2f).dp.toPx()),
                                    )
                                }
                            }
                        }

                        FingertipDotOverlay(liveFingertip = liveFingertip)
                    }

                    Text(
                        text = "${state.handTrackerStatus} · In-box OCR labels: ${state.liveOcr.size}",
                        color = IrisPalette.TextTertiary,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        }

        // Register Panel form
        if (state.mode == TouchscreenMode.REGISTER) {
            item(key = "touch_register_form") {
                LiquidGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 16.dp,
                    accentBorder = IrisPalette.Indigo,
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
                                .clip(RoundedCornerShape(10.dp))
                                .background(IrisPalette.TertiaryFill)
                                .border(1.dp, IrisPalette.HairlineBorder, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 12.dp),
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

                        TactileGradientButton(
                            onClick = {
                                onRegisterPanel(panelNameInput)
                                panelNameInput = ""
                            },
                            contentDescriptionText = "Save detected button labels as a registered appliance panel",
                            topColor = IrisPalette.MintTop,
                            bottomColor = IrisPalette.MintBottom,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            cornerRadius = 12.dp,
                            contentPadding = 12.dp,
                        ) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Capture & Save Panel (${state.liveOcr.size} labels)",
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

        // Target Control selector chips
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
                            Text("Explore All", color = IrisPalette.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 6.dp))
                        }
                        activePanel.controls.forEach { ctrl ->
                            val isSelected = state.targetControlId == ctrl.id
                            TactileGlassButton(
                                onClick = { onSelectTargetControl(ctrl.id) },
                                contentDescriptionText = "Guide finger to ${ctrl.label} button",
                                stateDescriptionText = if (isSelected) "Selected target" else "Not selected",
                                cornerRadius = 999.dp,
                                glowAccent = if (isSelected) IrisPalette.Cyan else null,
                                contentPadding = 10.dp,
                            ) {
                                Text(
                                    text = ctrl.label,
                                    color = if (isSelected) IrisPalette.Cyan else IrisPalette.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 6.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Saved Panels shelf
        item(key = "touch_saved_panels") {
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 16.dp,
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
                            cornerRadius = 10.dp,
                            contentPadding = 8.dp,
                        ) {
                            Text("+ Sample Panel", color = IrisPalette.Cyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    if (state.registeredPanels.isEmpty()) {
                        Text(
                            text = "No panels saved yet. Tap '+ Sample Panel' to try immediately, or switch to 'Register Panel'.",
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
                                    cornerRadius = 12.dp,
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
                                    cornerRadius = 12.dp,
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
                    cornerRadius = 14.dp,
                    tint = Color(0xCC261116),
                    accentBorder = IrisPalette.Coral,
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
