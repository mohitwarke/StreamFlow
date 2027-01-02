package com.streamflow.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.streamflow.app.ui.theme.LocalScreenTransitionsEnabled
import kotlinx.coroutines.delay

/**
 * Fluid circular loading arc + icon morph inside fixed bounds so buttons never jump width
 * when transitioning between idle and loading states (works smoothly on both TV and mobile).
 */
@Composable
fun LoadingActionGlyph(
    isLoading: Boolean,
    icon: ImageVector?,
    contentDescription: String?,
    tint: Color,
    modifier: Modifier = Modifier,
    iconSize: Dp = 20.dp,
    spinnerSize: Dp = 18.dp,
) {
    val transitionsEnabled = LocalScreenTransitionsEnabled.current
    val boxSize = maxOf(iconSize, spinnerSize)

    Box(
        modifier = modifier.size(boxSize),
        contentAlignment = Alignment.Center,
    ) {
        if (!transitionsEnabled) {
            if (isLoading) {
                FluidCircularSpinner(color = tint, size = spinnerSize)
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = tint,
                    modifier = Modifier.size(iconSize),
                )
            }
            return@Box
        }

        AnimatedContent(
            targetState = isLoading,
            transitionSpec = {
                (fadeIn(tween(150, easing = AppleTvEaseOut)) +
                    scaleIn(initialScale = 0.78f, animationSpec = tween(170, easing = AppleTvEaseOut))) togetherWith
                    (fadeOut(tween(110, easing = AppleTvEaseOut)) +
                        scaleOut(targetScale = 0.78f, animationSpec = tween(120, easing = AppleTvEaseOut)))
            },
            label = "loadingActionGlyph",
        ) { loading ->
            if (loading) {
                FluidCircularSpinner(color = tint, size = spinnerSize)
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = tint,
                    modifier = Modifier.size(iconSize),
                )
            }
        }
    }
}

/**
 * Lightweight GPU-only rotating arc spinner driven purely in [graphicsLayer] (rotationZ).
 * Draws a subtle background track ring + bright sweeping arc for a crisp round loading motion.
 */
@Composable
fun FluidCircularSpinner(
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    strokeWidth: Dp = 2.dp,
) {
    val infinite = rememberInfiniteTransition(label = "fluidSpinner")
    val rotation by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 780, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "fluidSpinnerRot",
    )

    Canvas(
        modifier = modifier
            .size(size)
            .graphicsLayer { rotationZ = rotation },
    ) {
        val strokePx = strokeWidth.toPx()
        val inset = strokePx / 2f
        val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
        val topLeft = Offset(inset, inset)
        drawArc(
            color = color.copy(alpha = 0.22f),
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokePx),
        )
        drawArc(
            color = color,
            startAngle = -90f,
            sweepAngle = 115f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round),
        )
    }
}

/**
 * Smooth continuous 360° rotation for reload/refresh icons while [isSpinning] is true.
 * Finishes its current turn smoothly back to 0° when [isSpinning] becomes false so it never snaps.
 */
@Composable
fun rememberRefreshSpinAngle(isSpinning: Boolean): Float {
    val transitionsEnabled = LocalScreenTransitionsEnabled.current
    val rotation = remember { Animatable(0f) }
    var completedFirstTurn by remember { mutableStateOf(false) }

    LaunchedEffect(isSpinning, transitionsEnabled) {
        if (!transitionsEnabled) {
            rotation.snapTo(0f)
            completedFirstTurn = false
            return@LaunchedEffect
        }
        if (isSpinning) {
            delay(40L)
            completedFirstTurn = false
            val firstMs = (((360f - rotation.value) / 360f) * 900f).toInt().coerceAtLeast(120)
            rotation.animateTo(360f, tween(durationMillis = firstMs, easing = LinearEasing))
            completedFirstTurn = true
            rotation.snapTo(0f)
            rotation.animateTo(
                targetValue = 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 900, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
            )
        } else if (rotation.value > 0.5f && (completedFirstTurn || rotation.value > 10f)) {
            val remainingMs = (((360f - rotation.value) / 360f) * 900f).toInt().coerceAtLeast(120)
            rotation.animateTo(360f, tween(durationMillis = remainingMs, easing = LinearEasing))
            rotation.snapTo(0f)
            completedFirstTurn = false
        } else {
            rotation.snapTo(0f)
            completedFirstTurn = false
        }
    }
    return rotation.value
}
