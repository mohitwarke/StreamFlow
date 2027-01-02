package com.streamflow.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.streamflow.app.core.common.DeviceFormFactor
import com.streamflow.app.core.common.LocalDeviceFormFactor

/** Apple/tvOS spring-out deceleration curve — used by buttons and smooth panel fades. */
val AppleTvEaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * Animates a focus/selection color on touch devices, but snaps immediately on TV.
 * Snapping avoids per-frame recomposition of focused pills/buttons during D-pad navigation
 * on low-RAM TVs while keeping the GPU-only scale/ring transition from [tvFocusEffect].
 */
@Composable
fun animatedFocusColor(
    targetValue: Color,
    animate: Boolean,
    animationSpec: AnimationSpec<Color>,
    label: String,
): Color {
    if (!animate) return targetValue
    val color by animateColorAsState(
        targetValue = targetValue,
        animationSpec = animationSpec,
        label = label,
    )
    return color
}

/**
 * Stable, GPU-only focus modifier built for smooth D-pad navigation on low-RAM TVs (Mali-470):
 * - Keeps ONE consistent modifier chain for both focused and unfocused states (zero RenderNode
 *   tear-down/rebuild or Animatable re-allocation on every D-pad press).
 * - Uses a lazy Animatable that ONLY ticks during actual focus transitions (0 idle Choreographer
 *   cost for unfocused cards) and animates both focus-in and focus-out cleanly.
 * - Skips the drawWithContent ring pass completely when [ringWidth] <= 0.dp and ![softSheen].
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
    val progress = remember { Animatable(if (focused) 1f else 0f) }
    LaunchedEffect(focused, isTv) {
        val target = if (focused) 1f else 0f
        if (progress.value != target) {
            progress.animateTo(
                targetValue = target,
                animationSpec = tween(
                    durationMillis = when {
                        isTv && focused -> 80
                        isTv -> 65
                        else -> 110
                    },
                    easing = FastOutSlowInEasing,
                ),
            )
        }
    }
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
        } else {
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

/**
 * Smooth GPU-only press dip shared by touch and D-pad clicks. Uses a spring-out release so quick
 * taps and TV remote OK presses still visibly recoil without triggering layout recomposition.
 */
@Composable
fun Modifier.pressScale(
    pressed: Boolean,
    pressedScale: Float = 0.96f,
): Modifier {
    val isTv = LocalDeviceFormFactor.current == DeviceFormFactor.TV
    val scale = remember { Animatable(1f) }
    LaunchedEffect(pressed, pressedScale, isTv) {
        if (pressed) {
            scale.animateTo(
                targetValue = pressedScale,
                animationSpec = tween(durationMillis = 80, easing = FastOutSlowInEasing),
            )
        } else {
            scale.animateTo(
                targetValue = 1f,
                // Fast dip on press, then a springy release: phones get a tiny overshoot, TV stays
                // critically damped so repeated D-pad OK presses never feel bouncy.
                animationSpec = spring(
                    dampingRatio = if (isTv) Spring.DampingRatioNoBouncy else 0.58f,
                    stiffness = if (isTv) Spring.StiffnessMedium else 620f,
                ),
            )
        }
    }
    return this.graphicsLayer {
        val s = scale.value
        scaleX = s
        scaleY = s
    }
}

/**
 * Press feedback backed by an existing [InteractionSource]. Apply this modifier BEFORE any
 * background/clip/border modifiers so the whole button (not just its label) dips smoothly.
 */
@Composable
fun Modifier.pressFeedback(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = 0.96f,
): Modifier {
    val isPressed by interactionSource.collectIsPressedAsState()
    var isFocused by remember { mutableStateOf(false) }
    var keyPressed by remember { mutableStateOf(false) }
    val confirmKeyPressed = this
        .onFocusChanged { state ->
            isFocused = state.isFocused
            if (!state.isFocused) keyPressed = false
        }
        .onPreviewKeyEvent { event ->
            if (!enabled || !isFocused) return@onPreviewKeyEvent false
            val confirmKey = event.key == Key.Enter ||
                event.key == Key.NumPadEnter ||
                event.key == Key.DirectionCenter ||
                event.key == Key.Spacebar
            if (confirmKey) {
                when (event.type) {
                    KeyEventType.KeyDown -> keyPressed = true
                    KeyEventType.KeyUp -> keyPressed = false
                    else -> Unit
                }
            }
            // Never consume the event; clickable / parent focus handlers still receive it.
            false
        }
    return confirmKeyPressed.pressScale(
        pressed = enabled && (isPressed || keyPressed),
        pressedScale = pressedScale,
    )
}

/**
 * Clickable without the Material ripple, matching tvOS's clean focus/press states.
 * Apply before background/border modifiers so [pressFeedback] wraps the complete control.
 */
@Composable
fun Modifier.tvClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.96f,
    onClick: () -> Unit,
): Modifier {
    val interactionSource = remember { MutableInteractionSource() }
    return this
        .pressFeedback(interactionSource = interactionSource, enabled = enabled, pressedScale = pressedScale)
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = onClick,
        )
}
