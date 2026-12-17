package org.eyephone.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal object IrisPalette {
    val Obsidian = Color(0xFF05070B)
    val DeepSlate = Color(0xFF0B101A)
    val GlassBase = Color(0xBF111723)
    val GlassElevated = Color(0xCC182132)

    val TextPrimary = Color(0xFFF5F8FF)
    val TextSecondary = Color(0xFFA8B4C9)
    val TextTertiary = Color(0xFF6E7B91)

    val Mint = Color(0xFF34D399)
    val Cyan = Color(0xFF38BDF8)
    val Indigo = Color(0xFF818CF8)
    val Amber = Color(0xFFFBBF24)
    val Coral = Color(0xFFFB7185)
    val Crimson = Color(0xFFEF4444)
}

/**
 * Lightweight atmospheric backdrop with soft radial light fields that give Liquid Glass
 * surfaces depth without expensive GPU blur passes.
 */
@Composable
internal fun LiquidGlassBackdrop(
    isRunning: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val topGlow by animateColorAsState(
        targetValue = if (isRunning) accentColor.copy(alpha = 0.22f) else IrisPalette.Cyan.copy(alpha = 0.14f),
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "topGlow",
    )
    val bottomGlow by animateColorAsState(
        targetValue = if (isRunning) IrisPalette.Indigo.copy(alpha = 0.16f) else IrisPalette.Indigo.copy(alpha = 0.11f),
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "bottomGlow",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(IrisPalette.Obsidian),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(topGlow, Color.Transparent),
                    center = Offset(size.width * 0.18f, size.height * 0.08f),
                    radius = size.width * 0.95f,
                ),
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(bottomGlow, Color.Transparent),
                    center = Offset(size.width * 0.88f, size.height * 0.78f),
                    radius = size.width * 0.90f,
                ),
            )
        }
        content()
    }
}

/**
 * Translucent Liquid Glass container with layered frosting and directional specular rim light.
 */
@Composable
internal fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    tint: Color = IrisPalette.GlassBase,
    accentBorder: Color? = null,
    contentPadding: Dp = 16.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val rimBrush = remember(accentBorder) {
        if (accentBorder != null) {
            Brush.linearGradient(
                colors = listOf(
                    accentBorder.copy(alpha = 0.65f),
                    Color.White.copy(alpha = 0.16f),
                    accentBorder.copy(alpha = 0.28f),
                ),
            )
        } else {
            Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.34f),
                    Color.White.copy(alpha = 0.08f),
                    Color.White.copy(alpha = 0.18f),
                ),
            )
        }
    }
    val sheenBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.11f),
                Color.White.copy(alpha = 0.03f),
                Color.Transparent,
            ),
        )
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(tint)
            .background(sheenBrush)
            .border(width = 0.9.dp, brush = rimBrush, shape = shape)
            .padding(contentPadding),
        content = content,
    )
}

/**
 * Tactile Liquid Glass button with spring press physics, haptic feedback, specular rim,
 * and full TalkBack semantics.
 */
@Composable
internal fun TactileGlassButton(
    onClick: () -> Unit,
    contentDescriptionText: String,
    modifier: Modifier = Modifier,
    stateDescriptionText: String? = null,
    cornerRadius: Dp = 22.dp,
    tint: Color = IrisPalette.GlassElevated,
    glowAccent: Color? = null,
    contentPadding: Dp = 16.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.965f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "tactileScale",
    )
    val shape: Shape = RoundedCornerShape(cornerRadius)

    val rimBrush = remember(glowAccent, isPressed) {
        val topAlpha = if (isPressed) 0.60f else 0.40f
        if (glowAccent != null) {
            Brush.linearGradient(
                colors = listOf(
                    glowAccent.copy(alpha = if (isPressed) 0.85f else 0.65f),
                    Color.White.copy(alpha = 0.18f),
                    glowAccent.copy(alpha = 0.30f),
                ),
            )
        } else {
            Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = topAlpha),
                    Color.White.copy(alpha = 0.09f),
                    Color.White.copy(alpha = 0.22f),
                ),
            )
        }
    }

    val sheenBrush = remember(glowAccent, isPressed) {
        val highlight = (glowAccent ?: Color.White).copy(alpha = if (isPressed) 0.20f else 0.13f)
        Brush.verticalGradient(
            colors = listOf(
                highlight,
                Color.White.copy(alpha = 0.03f),
                Color.Transparent,
            ),
        )
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(tint)
            .background(sheenBrush)
            .border(width = 1.dp, brush = rimBrush, shape = shape)
            .semantics {
                contentDescription = contentDescriptionText
                if (stateDescriptionText != null) {
                    stateDescription = stateDescriptionText
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onClick()
                },
            )
            .padding(contentPadding),
        content = content,
    )
}

/**
 * Breathing status dot for live reflex state.
 */
@Composable
internal fun PulsingStatusDot(
    color: Color,
    isPulsing: Boolean,
    size: Dp = 8.dp,
) {
    val alpha = if (isPulsing) {
        val transition = rememberInfiniteTransition(label = "statusPulse")
        val anim by transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1000, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "dotAlpha",
        )
        anim
    } else {
        0.7f
    }

    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(color.copy(alpha = alpha)),
    )
}
