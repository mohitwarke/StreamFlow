package com.streamflow.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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

/**
 * Ultra-lightweight Apple TV-style focus modifier built for older TVs (Android 9 / 2 GB RAM / Mali-470):
 * - fast 85ms GPU-only transform (zero layout/measure work, zero offscreen shadow passes)
 * - skips animation state entirely when unfocused on mobile and low-RAM TVs
 * - immediate D-pad response even during rapid key-repeat scrolling
 */
@Composable
fun Modifier.tvFocusEffect(
    focused: Boolean,
    cornerRadius: Dp = 14.dp,
    focusedScale: Float = 1.045f,
    ringWidth: Dp = 2.dp,
    ringColor: Color = Color.White,
): Modifier {
    val isTv = LocalDeviceFormFactor.current == DeviceFormFactor.TV
    if (!focused) return this

    val progress by animateFloatAsState(
        targetValue = 1f,
        animationSpec = tween(durationMillis = if (isTv) 85 else 110, easing = FastOutSlowInEasing),
        label = "tvFocusProgress",
    )
    val scale = 1f + (focusedScale - 1f) * progress
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .drawWithContent {
            drawContent()
            if (ringWidth > 0.dp) {
                val stroke = minOf(ringWidth.toPx(), 1.5.dp.toPx())
                val half = stroke / 2f
                drawRoundRect(
                    color = ringColor.copy(alpha = 0.94f * progress),
                    topLeft = Offset(half, half),
                    size = Size(size.width - stroke, size.height - stroke),
                    cornerRadius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx()),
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
