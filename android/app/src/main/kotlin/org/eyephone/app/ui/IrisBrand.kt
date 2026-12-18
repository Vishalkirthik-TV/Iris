package org.eyephone.app.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.eyephone.app.R

/**
 * Bespoke Iris optical-aperture emblem inside a frosted Liquid Glass squircle.
 */
@Composable
internal fun IrisMark(
    size: Dp = 44.dp,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(size * 0.28f)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF132944), Color(0xFF070C16)),
                ),
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.42f),
                        IrisPalette.Cyan.copy(alpha = 0.35f),
                        IrisPalette.Mint.copy(alpha = 0.28f),
                    ),
                ),
                shape = shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.size(size * 1.18f),
        )
    }
}

/**
 * Horizontal product logo lockup: <Iris Icon> <Iris Wordmark>.
 */
@Composable
internal fun IrisLogoLockup(
    iconSize: Dp = 42.dp,
    titleSize: TextUnit = 30.sp,
    subtitle: String? = "Offline O&M Companion",
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.semantics(mergeDescendants = true) {
            heading()
            contentDescription = if (subtitle != null) "Iris, $subtitle" else "Iris"
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        IrisMark(size = iconSize)
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = "Iris",
                color = IrisPalette.TextPrimary,
                fontSize = titleSize,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-1.0).sp,
                lineHeight = titleSize * 1.05f,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    color = IrisPalette.TextSecondary,
                    fontSize = 12.sp,
                    letterSpacing = 0.2.sp,
                )
            }
        }
    }
}

/**
 * Fluid Liquid Glass launch/loading overlay featuring the <Icon> Iris product lockup.
 */
@Composable
internal fun IrisLoadingScreen(
    onFinished: () -> Unit,
) {
    var revealed by remember { mutableStateOf(false) }
    var fadingOut by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        revealed = true
        delay(950L)
        fadingOut = true
        delay(280L)
        onFinished()
    }

    val scale by animateFloatAsState(
        targetValue = if (revealed) 1f else 0.90f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "splashScale",
    )
    val contentAlpha by animateFloatAsState(
        targetValue = when {
            fadingOut -> 0f
            revealed -> 1f
            else -> 0f
        },
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "splashAlpha",
    )
    val barProgress by animateFloatAsState(
        targetValue = if (revealed) 1f else 0.08f,
        animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing),
        label = "splashProgress",
    )

    LiquidGlassBackdrop(
        isRunning = false,
        accentColor = IrisPalette.Cyan,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = contentAlpha },
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            IrisLogoLockup(
                iconSize = 68.dp,
                titleSize = 44.sp,
                subtitle = null,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Offline Spatial Vision · Tactile Guidance",
                color = IrisPalette.TextSecondary,
                fontSize = 13.sp,
                letterSpacing = 0.4.sp,
            )
            Spacer(Modifier.height(26.dp))
            Box(
                modifier = Modifier
                    .width(140.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color.White.copy(alpha = 0.12f)),
            ) {
                Box(
                    modifier = Modifier
                        .width(140.dp * barProgress)
                        .height(3.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(IrisPalette.Cyan, IrisPalette.Mint),
                            ),
                        ),
                )
            }
        }
    }
}
