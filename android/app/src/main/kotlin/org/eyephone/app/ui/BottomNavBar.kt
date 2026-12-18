package org.eyephone.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class AppDestination(val label: String, val a11yDescription: String) {
    HOME("Home", "Home overview tab"),
    ROUTES("Routes", "Places and low-obstacle route planner tab"),
    IRIS("Iris", "Open Iris live camera and obstacle guidance"),
    TOUCH("Touch", "Invisible Touchscreen appliance panel assistant tab"),
    SETTINGS("Settings", "Audio, accessibility, and system settings tab"),
}

/**
 * Non-overlapping docked Apple HIG bottom tab bar placed inside a root flex Column
 * so scrolling content never clips behind or collides with navigation tabs.
 */
@Composable
internal fun IrisBottomNavBar(
    current: AppDestination,
    isIrisRunning: Boolean,
    onSelect: (AppDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xF50A0F1A))
            .navigationBarsPadding(),
    ) {
        HairlineDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            AppDestination.entries.forEach { dest ->
                NavDockItem(
                    destination = dest,
                    selected = current == dest,
                    isIrisRunning = dest == AppDestination.IRIS && isIrisRunning,
                    onClick = { onSelect(dest) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun NavDockItem(
    destination: AppDestination,
    selected: Boolean,
    isIrisRunning: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "navScale",
    )
    val tint by animateColorAsState(
        targetValue = when {
            isIrisRunning -> IrisPalette.Mint
            selected -> IrisPalette.Cyan
            else -> IrisPalette.TextTertiary
        },
        animationSpec = tween(180),
        label = "navTint",
    )
    val pillBg by animateColorAsState(
        targetValue = if (selected) IrisPalette.TertiaryFill else Color.Transparent,
        animationSpec = tween(180),
        label = "navPill",
    )
    val pillBorder by animateColorAsState(
        targetValue = if (selected) IrisPalette.HairlineBorder else Color.Transparent,
        animationSpec = tween(180),
        label = "navBorder",
    )
    val shape = RoundedCornerShape(12.dp)

    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(pillBg)
            .border(width = 1.dp, color = pillBorder, shape = shape)
            .semantics {
                contentDescription = destination.a11yDescription
                stateDescription = if (selected) "Selected" else "Not selected"
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            NavGlyph(destination = destination, color = tint)
            if (isIrisRunning) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 5.dp, y = (-3).dp),
                ) {
                    PulsingStatusDot(color = IrisPalette.Mint, isPulsing = true, size = 6.dp)
                }
            }
        }
        Text(
            text = destination.label,
            color = tint,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

@Composable
private fun NavGlyph(destination: AppDestination, color: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val stroke = Stroke(
            width = 1.8.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
        when (destination) {
            AppDestination.HOME -> {
                val path = Path().apply {
                    moveTo(size.width * 0.14f, size.height * 0.48f)
                    lineTo(size.width * 0.50f, size.height * 0.16f)
                    lineTo(size.width * 0.86f, size.height * 0.48f)
                    moveTo(size.width * 0.24f, size.height * 0.44f)
                    lineTo(size.width * 0.24f, size.height * 0.84f)
                    lineTo(size.width * 0.76f, size.height * 0.84f)
                    lineTo(size.width * 0.76f, size.height * 0.44f)
                }
                drawPath(path, color = color, style = stroke)
            }
            AppDestination.ROUTES -> {
                drawCircle(color = color, radius = 2.5.dp.toPx(), center = Offset(size.width * 0.26f, size.height * 0.74f))
                drawCircle(color = color, radius = 2.5.dp.toPx(), center = Offset(size.width * 0.74f, size.height * 0.26f))
                val path = Path().apply {
                    moveTo(size.width * 0.26f, size.height * 0.64f)
                    cubicTo(
                        size.width * 0.26f, size.height * 0.30f,
                        size.width * 0.74f, size.height * 0.70f,
                        size.width * 0.74f, size.height * 0.36f,
                    )
                }
                drawPath(path, color = color, style = stroke)
            }
            AppDestination.IRIS -> {
                drawCircle(color = color, radius = size.minDimension * 0.42f, style = stroke)
                drawCircle(color = color, radius = size.minDimension * 0.18f)
            }
            AppDestination.TOUCH -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(size.width * 0.14f, size.height * 0.16f),
                    size = Size(size.width * 0.72f, size.height * 0.68f),
                    cornerRadius = CornerRadius(3.5.dp.toPx(), 3.5.dp.toPx()),
                    style = stroke,
                )
                drawCircle(color = color, radius = 1.8.dp.toPx(), center = Offset(size.width * 0.37f, size.height * 0.40f))
                drawCircle(color = color, radius = 1.8.dp.toPx(), center = Offset(size.width * 0.63f, size.height * 0.40f))
                drawCircle(color = color, radius = 1.8.dp.toPx(), center = Offset(size.width * 0.37f, size.height * 0.62f))
                drawCircle(color = color, radius = 1.8.dp.toPx(), center = Offset(size.width * 0.63f, size.height * 0.62f))
            }
            AppDestination.SETTINGS -> {
                val y1 = size.height * 0.28f
                val y2 = size.height * 0.50f
                val y3 = size.height * 0.72f
                drawLine(color, Offset(size.width * 0.14f, y1), Offset(size.width * 0.86f, y1), strokeWidth = 1.8.dp.toPx(), cap = StrokeCap.Round)
                drawLine(color, Offset(size.width * 0.14f, y2), Offset(size.width * 0.86f, y2), strokeWidth = 1.8.dp.toPx(), cap = StrokeCap.Round)
                drawLine(color, Offset(size.width * 0.14f, y3), Offset(size.width * 0.86f, y3), strokeWidth = 1.8.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(color, radius = 2.4.dp.toPx(), center = Offset(size.width * 0.34f, y1))
                drawCircle(color, radius = 2.4.dp.toPx(), center = Offset(size.width * 0.68f, y2))
                drawCircle(color, radius = 2.4.dp.toPx(), center = Offset(size.width * 0.42f, y3))
            }
        }
    }
}
