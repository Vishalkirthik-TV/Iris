package org.eyephone.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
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

/**
 * Exact Iris Brand Design Tokens derived from the Iris optical emblem.
 */
internal object IrisPalette {
    val Obsidian = Color(0xFF080B12)
    val DeepSlate = Color(0xFF0B101B)
    val GlassBase = Color(0xD90F1724)
    val GlassElevated = Color(0xE6131D2E)
    val TertiaryFill = Color(0xFF162033)
    val HairlineBorder = Color(0xFF26354D)

    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFFB4C2D6)
    val TextTertiary = Color(0xFF7B8CA6)
    val TextOnBrand = Color(0xFF06151D)

    // Primary Brand Accent (Cyan Arc)
    val Cyan = Color(0xFF38BDF8)
    val CyanTop = Color(0xFF5AC9FA)
    val CyanBottom = Color(0xFF1CA5E5)

    // Secondary / Safe / Active (Emerald Arc)
    val Mint = Color(0xFF34D399)
    val MintTop = Color(0xFF52DEA9)
    val MintBottom = Color(0xFF1FB880)

    // Sensor Fusion / AI (Indigo Arc)
    val Indigo = Color(0xFF818CF8)
    val IndigoTop = Color(0xFF99A3FA)
    val IndigoBottom = Color(0xFF6672E6)

    // Safety Warning (Reserved strictly for O&M White-Cane reminder & Auto-Torch)
    val Amber = Color(0xFFFBBF24)

    // Stop / Alert (Coral / Danger)
    val Coral = Color(0xFFF87171)
    val CoralTop = Color(0xFFFA8E8E)
    val CoralBottom = Color(0xFFE05252)
    val Crimson = Color(0xFFEF4444)
}

/**
 * Atmospheric Obsidian canvas with subtle radial depth behind Liquid Glass cards.
 */
@Composable
internal fun LiquidGlassBackdrop(
    isRunning: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val topGlow by animateColorAsState(
        targetValue = if (isRunning) accentColor.copy(alpha = 0.16f) else IrisPalette.Cyan.copy(alpha = 0.09f),
        animationSpec = tween(durationMillis = 500, easing = FastOutSlowInEasing),
        label = "topGlow",
    )
    val bottomGlow by animateColorAsState(
        targetValue = IrisPalette.Indigo.copy(alpha = 0.08f),
        animationSpec = tween(durationMillis = 500, easing = FastOutSlowInEasing),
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
                    center = Offset(size.width * 0.22f, size.height * 0.06f),
                    radius = size.width * 0.90f,
                ),
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(bottomGlow, Color.Transparent),
                    center = Offset(size.width * 0.85f, size.height * 0.80f),
                    radius = size.width * 0.85f,
                ),
            )
        }
        content()
    }
}

/**
 * Liquid Glass container with crisp `#26354D` hairline border and subtle top inner refraction.
 */
@Composable
internal fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
    tint: Color = IrisPalette.GlassBase,
    accentBorder: Color? = null,
    contentPadding: Dp = 16.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val borderBrush = remember(accentBorder) {
        if (accentBorder != null) {
            Brush.linearGradient(
                colors = listOf(
                    accentBorder.copy(alpha = 0.72f),
                    accentBorder.copy(alpha = 0.28f),
                ),
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.16f),
                    IrisPalette.HairlineBorder,
                ),
            )
        }
    }
    val sheenBrush = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.07f),
                Color.Transparent,
            ),
        )
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(tint)
            .background(sheenBrush)
            .border(width = 1.dp, brush = borderBrush, shape = shape)
            .padding(contentPadding),
        content = content,
    )
}

/**
 * Tactile Liquid Glass secondary/surface button with spring press physics & haptic click.
 */
@Composable
internal fun TactileGlassButton(
    onClick: () -> Unit,
    contentDescriptionText: String,
    modifier: Modifier = Modifier,
    stateDescriptionText: String? = null,
    cornerRadius: Dp = 12.dp,
    tint: Color = IrisPalette.TertiaryFill,
    glowAccent: Color? = null,
    contentPadding: Dp = 14.dp,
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
        if (glowAccent != null) {
            Brush.verticalGradient(
                colors = listOf(
                    glowAccent.copy(alpha = if (isPressed) 0.95f else 0.78f),
                    glowAccent.copy(alpha = 0.35f),
                ),
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = if (isPressed) 0.32f else 0.18f),
                    IrisPalette.HairlineBorder,
                ),
            )
        }
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(tint)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (isPressed) 0.12f else 0.06f),
                        Color.Transparent,
                    ),
                ),
            )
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
 * Primary Brand Tactile Button with top-to-bottom brand gradient, 1px top inset highlight,
 * soft ambient shadow, and spring press scale (0.965).
 */
@Composable
internal fun TactileGradientButton(
    onClick: () -> Unit,
    contentDescriptionText: String,
    topColor: Color,
    bottomColor: Color,
    modifier: Modifier = Modifier,
    stateDescriptionText: String? = null,
    cornerRadius: Dp = 14.dp,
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
        label = "gradientScale",
    )
    val shape = RoundedCornerShape(cornerRadius)
    val fillBrush = remember(topColor, bottomColor) {
        Brush.verticalGradient(colors = listOf(topColor, bottomColor))
    }
    val topHighlight = remember {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.34f),
                Color.White.copy(alpha = 0.04f),
            ),
        )
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = if (isPressed) 2.dp else 10.dp,
                shape = shape,
                ambientColor = bottomColor.copy(alpha = 0.45f),
                spotColor = bottomColor.copy(alpha = 0.45f),
            )
            .clip(shape)
            .background(fillBrush)
            .border(width = 1.dp, brush = topHighlight, shape = shape)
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
 * Apple HIG-style animated sliding toggle switch with haptic feedback and TalkBack semantics.
 */
@Composable
internal fun IosToggleSwitch(
    checked: Boolean,
    onCheckedChange: () -> Unit,
    activeColor: Color,
    contentDescriptionText: String,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    val trackColor by animateColorAsState(
        targetValue = if (checked) activeColor else IrisPalette.TertiaryFill,
        animationSpec = tween(200),
        label = "switchTrack",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 22.dp else 2.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "switchThumb",
    )

    Box(
        modifier = modifier
            .width(52.dp)
            .height(32.dp)
            .clip(CircleShape)
            .background(trackColor)
            .border(
                width = 1.dp,
                color = if (checked) activeColor.copy(alpha = 0.85f) else IrisPalette.HairlineBorder,
                shape = CircleShape,
            )
            .semantics {
                contentDescription = contentDescriptionText
                stateDescription = if (checked) "On" else "Off"
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Switch,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCheckedChange()
                },
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(26.dp)
                .shadow(3.dp, CircleShape)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

@Composable
internal fun HairlineDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(IrisPalette.HairlineBorder.copy(alpha = 0.7f)),
    )
}

/**
 * Breathing status dot for live reflex and voice agent state.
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
        0.75f
    }

    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(color.copy(alpha = alpha)),
    )
}
