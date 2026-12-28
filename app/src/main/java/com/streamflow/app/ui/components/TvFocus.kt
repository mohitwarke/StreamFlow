package com.streamflow.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Apple TV style focus treatment:
 * - spring-based GPU-only scale (no layout work, slight overshoot like tvOS)
 * - cheap draw-phase ambient shadow + soft edge highlight instead of heavy borders
 * Everything is drawn on the GPU layer, so focus changes never remeasure or relayout.
 */
@Composable
fun Modifier.tvFocusEffect(
    focused: Boolean,
    cornerRadius: Dp = 14.dp,
    focusedScale: Float = 1.06f,
    ringWidth: Dp = 2.5.dp,
    ringColor: Color = Color.White,
): Modifier {
    val scale by animateFloatAsState(
        targetValue = if (focused) focusedScale else 1f,
        animationSpec = spring(
            dampingRatio = 0.76f,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "tvFocusScale",
    )
    val lift by animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = tween(durationMillis = 170, easing = FastOutSlowInEasing),
        label = "tvFocusLift",
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .drawBehind {
            if (lift > 0.01f) {
                // Layered ambient shadow (cheap on low-end Mali GPUs; no blur required).
                val spread = 4.dp.toPx() * lift
                val radius = cornerRadius.toPx() + spread
                drawRoundRect(
                    color = Color.Black.copy(alpha = 0.22f * lift),
                    topLeft = Offset(-spread, spread * 0.9f),
                    size = Size(size.width + spread * 2f, size.height + spread * 2f),
                    cornerRadius = CornerRadius(radius, radius),
                )
                drawRoundRect(
                    color = Color.Black.copy(alpha = 0.30f * lift),
                    topLeft = Offset(-spread / 2f, spread * 0.45f),
                    size = Size(size.width + spread, size.height + spread),
                    cornerRadius = CornerRadius(cornerRadius.toPx() + spread / 2f, cornerRadius.toPx() + spread / 2f),
                )
            }
        }
        .drawWithContent {
            drawContent()
            if (lift > 0.01f && ringWidth > 0.dp) {
                val stroke = minOf(ringWidth.toPx(), 1.5.dp.toPx())
                val half = stroke / 2f
                drawRoundRect(
                    color = ringColor.copy(alpha = 0.92f * lift),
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
