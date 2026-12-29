package com.streamflow.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.streamflow.app.core.common.DeviceFormFactor
import com.streamflow.app.core.common.LocalDeviceFormFactor

/** Apple/tvOS spring-out deceleration curve — snappy initial pop with a silky soft settle. */
val AppleTvEaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * Apple TV-style focus modifier built for smooth 60fps on low-RAM TVs (Android 9 / 2 GB RAM / Mali-470):
 * - lazy Animatable ticks ONLY when focus actually changes (zero idle Choreographer cost for unfocused cards)
 * - draw-phase-only scale lift + subtle soft translucent sheen/halo (no harsh boxed white outline)
 * - zero recomposition, zero layout/measure thrash, zero expensive RenderEffect blur passes
 */
@Composable
fun Modifier.tvFocusEffect(
    focused: Boolean,
    cornerRadius: Dp = 14.dp,
    focusedScale: Float = 1.065f,
    ringWidth: Dp = 1.dp,
    ringColor: Color = Color.White,
    softSheen: Boolean = false,
): Modifier {
    val isTv = LocalDeviceFormFactor.current == DeviceFormFactor.TV
    val progress = remember { Animatable(if (focused) 1f else 0f) }
    LaunchedEffect(focused, isTv) {
        val target = if (focused) 1f else 0f
        if (progress.value != target) {
            progress.animateTo(
                targetValue = target,
                animationSpec = tween(
                    durationMillis = if (isTv) 125 else 135,
                    easing = AppleTvEaseOut,
                ),
            )
        }
    }
    return this
        .graphicsLayer {
            val p = progress.value
            val scale = 1f + (focusedScale - 1f) * p
            scaleX = scale
            scaleY = scale
        }
        .drawWithContent {
            drawContent()
            val p = progress.value
            if (p <= 0.01f) return@drawWithContent
            val radiusPx = cornerRadius.toPx()
            if (softSheen) {
                // Single crisp translucent glass sheen stroke + floating scale (half the GPU fill-rate vs dual halo)
                val innerStroke = 1.dp.toPx()
                val half = innerStroke / 2f
                drawRoundRect(
                    color = ringColor.copy(alpha = 0.36f * p),
                    topLeft = Offset(half, half),
                    size = Size(size.width - innerStroke, size.height - innerStroke),
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                    style = Stroke(width = innerStroke),
                )
            } else if (ringWidth > 0.dp) {
                val stroke = minOf(ringWidth.toPx(), 1.5.dp.toPx())
                val half = stroke / 2f
                drawRoundRect(
                    color = ringColor.copy(alpha = 0.88f * p),
                    topLeft = Offset(half, half),
                    size = Size(size.width - stroke, size.height - stroke),
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                    style = Stroke(width = stroke),
                )
            }
        }
}

/** Clickable without the Material ripple, matching tvOS's clean focus/press states. */
@Composable
fun Modifier.tvClickable(
    enabled: Boolean = true,
    onClick: () -> Unit,
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    return this.clickable(
        interactionSource = interactionSource,
        indication = null,
        enabled = enabled,
        onClick = onClick,
    )
}
