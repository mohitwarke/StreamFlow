package com.streamflow.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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

/**
 * Apple TV style focus treatment: GPU-only scale animation plus a draw-phase white focus ring.
 * Nothing here changes layout bounds, so moving focus never triggers remeasure or relayout.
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
        animationSpec = tween(durationMillis = 170, easing = FastOutSlowInEasing),
        label = "tvFocusScale",
    )
    val ringAlpha by animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing),
        label = "tvFocusRing",
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .drawWithContent {
            drawContent()
            if (ringAlpha > 0.01f) {
                val stroke = ringWidth.toPx()
                val half = stroke / 2f
                drawRoundRect(
                    color = ringColor.copy(alpha = ringAlpha),
                    topLeft = Offset(half, half),
                    size = Size(size.width - stroke, size.height - stroke),
                    cornerRadius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx()),
                    style = Stroke(width = stroke),
                )
            }
        }
}
