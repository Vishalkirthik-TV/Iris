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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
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
 * Floating Apple Liquid Glass bottom dock with a raised, glowing Iris centerpiece button.
 */
@Composable
internal fun IrisBottomNavBar(
    current: AppDestination,
    isIrisRunning: Boolean,
    onSelect: (AppDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dockShape = RoundedCornerShape(30.dp)
    val rimBrush = remember {
        Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.36f),
                Color.White.copy(alpha = 0.08f),
                Color.White.copy(alpha = 0.22f),
            ),
        )
    }
    val sheenBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.14f),
                Color.White.copy(alpha = 0.04f),
                Color.Transparent,
            ),
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .clip(dockShape)
                .background(Color(0xE6101622))
                .background(sheenBrush)
                .border(1.dp, rimBrush, dockShape)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            NavDockItem(
                destination = AppDestination.HOME,
                selected = current == AppDestination.HOME,
                onClick = { onSelect(AppDestination.HOME) },
                modifier = Modifier.weight(1f),
            )
            NavDockItem(
                destination = AppDestination.ROUTES,
                selected = current == AppDestination.ROUTES,
                onClick = { onSelect(AppDestination.ROUTES) },
                modifier = Modifier.weight(1f),
            )
            IrisCenterDockButton(
                selected = current == AppDestination.IRIS,
                isRunning = isIrisRunning,
                onClick = { onSelect(AppDestination.IRIS) },
                modifier = Modifier.weight(1.15f),
            )
            NavDockItem(
                destination = AppDestination.TOUCH,
                selected = current == AppDestination.TOUCH,
                onClick = { onSelect(AppDestination.TOUCH) },
                modifier = Modifier.weight(1f),
            )
            NavDockItem(
                destination = AppDestination.SETTINGS,
                selected = current == AppDestination.SETTINGS,
                onClick = { onSelect(AppDestination.SETTINGS) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun NavDockItem(
    destination: AppDestination,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "navScale",
    )
    val tint by animateColorAsState(
        targetValue = if (selected) IrisPalette.Cyan else IrisPalette.TextSecondary,
        animationSpec = tween(180),
        label = "navTint",
    )
    val pillBg by animateColorAsState(
        targetValue = if (selected) Color.White.copy(alpha = 0.11f) else Color.Transparent,
        animationSpec = tween(180),
        label = "navPill",
    )

    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(20.dp))
            .background(pillBg)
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
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        NavGlyph(destination = destination, color = tint)
        Text(
            text = destination.label,
            color = tint,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

@Composable
private fun IrisCenterDockButton(
    selected: Boolean,
    isRunning: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else if (selected) 1.03f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "irisCenterScale",
    )
    val accent by animateColorAsState(
        targetValue = when {
            isRunning -> IrisPalette.Mint
            selected -> IrisPalette.Cyan
            else -> IrisPalette.Indigo
        },
        animationSpec = tween(220),
        label = "irisCenterAccent",
    )

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            accent.copy(alpha = if (selected) 0.34f else 0.22f),
                            accent.copy(alpha = 0.10f),
                        ),
                    ),
                )
                .border(
                    width = 1.1.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            accent.copy(alpha = 0.85f),
                            Color.White.copy(alpha = 0.35f),
                            accent.copy(alpha = 0.45f),
                        ),
                    ),
                    shape = RoundedCornerShape(24.dp),
                )
                .semantics {
                    contentDescription = if (isRunning) {
                        "Iris live vision, running"
                    } else {
                        "Open Iris live vision screen"
                    }
                    stateDescription = if (selected) "Selected" else "Not selected"
                }
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Tab,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onClick()
                    },
                )
                .padding(horizontal = 16.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.size(22.dp)) {
                    val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                    drawCircle(
                        color = accent,
                        radius = size.minDimension * 0.42f,
                        style = stroke,
                    )
                    drawCircle(
                        color = Color.White,
                        radius = size.minDimension * 0.16f,
                    )
                }
                if (isRunning) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 3.dp, y = (-2).dp),
                    ) {
                        PulsingStatusDot(color = IrisPalette.Mint, isPulsing = true, size = 6.dp)
                    }
                }
            }
            Text(
                text = "Iris",
                color = IrisPalette.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.3.sp,
            )
        }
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
                drawCircle(color = color, radius = 2.6.dp.toPx(), center = Offset(size.width * 0.26f, size.height * 0.74f))
                drawCircle(color = color, radius = 2.6.dp.toPx(), center = Offset(size.width * 0.74f, size.height * 0.26f))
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
            AppDestination.SETTINGS -> {
                val y1 = size.height * 0.28f
                val y2 = size.height * 0.50f
                val y3 = size.height * 0.72f
                drawLine(color, Offset(size.width * 0.14f, y1), Offset(size.width * 0.86f, y1), strokeWidth = 1.8.dp.toPx(), cap = StrokeCap.Round)
                drawLine(color, Offset(size.width * 0.14f, y2), Offset(size.width * 0.86f, y2), strokeWidth = 1.8.dp.toPx(), cap = StrokeCap.Round)
                drawLine(color, Offset(size.width * 0.14f, y3), Offset(size.width * 0.86f, y3), strokeWidth = 1.8.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(color, radius = 2.5.dp.toPx(), center = Offset(size.width * 0.34f, y1))
                drawCircle(color, radius = 2.5.dp.toPx(), center = Offset(size.width * 0.68f, y2))
                drawCircle(color, radius = 2.5.dp.toPx(), center = Offset(size.width * 0.42f, y3))
            }
            AppDestination.TOUCH -> {
                // Tactile touch-grid + fingertip glyph
                drawRoundRect(
                    color = color,
                    topLeft = Offset(size.width * 0.14f, size.height * 0.18f),
                    size = androidx.compose.ui.geometry.Size(size.width * 0.72f, size.height * 0.64f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                    style = stroke,
                )
                drawCircle(color = color, radius = 2.dp.toPx(), center = Offset(size.width * 0.36f, size.height * 0.42f))
                drawCircle(color = color, radius = 2.dp.toPx(), center = Offset(size.width * 0.64f, size.height * 0.42f))
                drawCircle(color = color, radius = 2.dp.toPx(), center = Offset(size.width * 0.50f, size.height * 0.62f))
            }
            AppDestination.IRIS -> Unit
        }
    }
}
