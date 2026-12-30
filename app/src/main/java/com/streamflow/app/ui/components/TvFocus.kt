package com.streamflow.app.ui.components

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.streamflow.app.core.common.DeviceFormFactor
import com.streamflow.app.core.common.LocalDeviceFormFactor

/** Apple/tvOS spring-out deceleration curve — used by buttons and smooth panel fades. */
val AppleTvEaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * Hybrid v0.16.6 + GPU-fused focus modifier for low-RAM TVs (Android 9 / 2 GB RAM / Mali-470):
 * - ONLY the newly focused card runs an 85ms FastOutSlowInEasing animation (unfocused cards skip
 *   animation state entirely — half the Mali-470 GPU work per D-pad press!)
 * - optional clipShape stays applied when unfocused so rounded corners remain consistent in 1 RenderNode
 * - crisp 1.5.dp white focus ring (matching v0.16.6) for instant visibility across the room
 */
@Composable
fun Modifier.tvFocusEffect(
    focused: Boolean,
    cornerRadius: Dp = 14.dp,
    focusedScale: Float = 1.045f,
    ringWidth: Dp = 1.5.dp,
    ringColor: Color = Color.White,
    softSheen: Boolean = false,
    clipShape: Shape? = null,
): Modifier {
    val isTv = LocalDeviceFormFactor.current == DeviceFormFactor.TV
    if (!focused) {
        return if (clipShape != null) {
            this.graphicsLayer {
                shape = clipShape
                clip = true
            }
        } else {
            this
        }
    }
    val progress = animateFloatAsState(
        targetValue = 1f,
        animationSpec = tween(
            durationMillis = if (isTv) 85 else 110,
            easing = FastOutSlowInEasing,
        ),
        label = "tvFocusProgress",
    )
    val scaled = this.graphicsLayer {
        val p = progress.value
        val scale = 1f + (focusedScale - 1f) * p
        scaleX = scale
        scaleY = scale
        if (clipShape != null) {
            shape = clipShape
            clip = true
        }
    }
    if (!softSheen && ringWidth <= 0.dp) return scaled
    return scaled.drawWithContent {
            drawContent()
            val p = progress.value
            if (p <= 0.01f) return@drawWithContent
            val radiusPx = cornerRadius.toPx()
            if (softSheen) {
                val innerStroke = 1.dp.toPx()
                val half = innerStroke / 2f
                drawRoundRect(
                    color = ringColor.copy(alpha = 0.42f * p),
                    topLeft = Offset(half, half),
                    size = Size(size.width - innerStroke, size.height - innerStroke),
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                    style = Stroke(width = innerStroke),
                )
            } else if (ringWidth > 0.dp) {
                val stroke = minOf(ringWidth.toPx(), 1.5.dp.toPx())
                val half = stroke / 2f
                drawRoundRect(
                    color = ringColor.copy(alpha = 0.94f * p),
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
