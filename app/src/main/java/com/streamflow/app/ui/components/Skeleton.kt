package com.streamflow.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import com.streamflow.app.core.common.DeviceFormFactor
import com.streamflow.app.core.common.LocalDeviceFormFactor
import com.streamflow.app.ui.theme.LocalScreenTransitionsEnabled
import kotlin.math.PI
import kotlin.math.sin

/**
 * Shared loading-placeholder style:
 * - Phones: one GPU gradient sweep per skeleton box while loading.
 * - Low-RAM TVs: a single alpha pulse per box (no gradient redraw on Mali-470).
 * - Reduced motion / system animations off: static placeholder.
 *
 * The phase is read inside [drawBehind], so animation frames invalidate the draw phase only and
 * never recompose the surrounding screen.
 */
@Immutable
class SkeletonStyle internal constructor(
    internal val phase: State<Float>?,
    internal val mode: Mode,
) {
    internal enum class Mode { STATIC, PULSE, SHIMMER }
}

@Composable
fun rememberSkeletonStyle(): SkeletonStyle {
    val transitionsEnabled = LocalScreenTransitionsEnabled.current
    val isTv = LocalDeviceFormFactor.current == DeviceFormFactor.TV
    if (!transitionsEnabled) {
        return SkeletonStyle(phase = null, mode = SkeletonStyle.Mode.STATIC)
    }
    val transition = rememberInfiniteTransition(label = "skeleton")
    val phase = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (isTv) 1900 else 1150,
                easing = LinearEasing,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "skeletonPhase",
    )
    return SkeletonStyle(
        phase = phase,
        mode = if (isTv) SkeletonStyle.Mode.PULSE else SkeletonStyle.Mode.SHIMMER,
    )
}

fun Modifier.skeletonFill(
    style: SkeletonStyle,
    cornerRadius: Dp,
    color: Color = Color.White,
): Modifier = drawBehind {
    val radius = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx())
    val p = style.phase?.value ?: 0f
    when (style.mode) {
        SkeletonStyle.Mode.STATIC -> drawRoundRect(
            color = color.copy(alpha = 0.07f),
            size = size,
            cornerRadius = radius,
        )

        SkeletonStyle.Mode.PULSE -> {
            val wave = (sin(p * 2f * PI.toFloat() - (PI.toFloat() / 2f)) + 1f) / 2f
            drawRoundRect(
                color = color.copy(alpha = 0.055f + 0.055f * wave),
                size = size,
                cornerRadius = radius,
            )
        }

        SkeletonStyle.Mode.SHIMMER -> {
            drawRoundRect(
                color = color.copy(alpha = 0.07f),
                size = size,
                cornerRadius = radius,
            )
            val sweepWidth = (size.width * 0.9f).coerceAtLeast(1f)
            val centerX = -sweepWidth + (size.width + sweepWidth * 2f) * p
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        color.copy(alpha = 0.14f),
                        Color.Transparent,
                    ),
                    startX = centerX - sweepWidth / 2f,
                    endX = centerX + sweepWidth / 2f,
                ),
                topLeft = Offset.Zero,
                size = Size(size.width, size.height),
                cornerRadius = radius,
            )
        }
    }
}
