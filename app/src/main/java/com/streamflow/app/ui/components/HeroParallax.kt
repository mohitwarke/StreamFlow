package com.streamflow.app.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val HERO_STRETCH_MAX = 140.dp
private const val HERO_STRETCH_DRAG_RESISTANCE = 0.50f
private const val HERO_STRETCH_RELEASE_ABSORB = 0.35f
private val HeroStretchReleaseSpring: SpringSpec<Float> = spring(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = 340f,
)

/**
 * Lightweight GPU-only pull-down overscroll stretch state for the mobile Details hero poster.
 * Disabled cleanly on TV and when system/user screen transitions are off.
 */
@Stable
class HeroStretchState internal constructor(
    private val scope: CoroutineScope,
    private val maxStretchPx: Float,
    private val enabled: Boolean,
    private val isAtTop: () -> Boolean,
) {
    private var stretchFloat by mutableFloatStateOf(0f)
    private var settleJob: Job? = null

    val stretchPx: Float get() = stretchFloat

    val nestedScrollConnection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (!enabled) return Offset.Zero
            val stretch = stretchFloat
            if (available.y < 0f && stretch > 0f) {
                val consumedY = available.y.coerceAtLeast(-stretch)
                snapTo(stretch + consumedY)
                return Offset(0f, consumedY)
            }
            return Offset.Zero
        }

        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource,
        ): Offset {
            if (!enabled || available.y <= 0f || !isAtTop()) return Offset.Zero
            if (source == NestedScrollSource.UserInput) {
                val stretch = stretchFloat
                val resistance = HERO_STRETCH_DRAG_RESISTANCE *
                    (1f - stretch / maxStretchPx).coerceIn(0f, 1f)
                snapTo(stretch + available.y * resistance)
                return Offset(0f, available.y)
            }
            return Offset.Zero
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (!enabled || stretchFloat <= 0.5f) return Velocity.Zero
            if (available.y < 0f) {
                // User is flinging down into the page — release stretch cleanly without swallowing scroll.
                reset()
                return Velocity.Zero
            }
            if (settleJob?.isActive != true) {
                settle(available.y * HERO_STRETCH_RELEASE_ABSORB)
            }
            return Velocity(0f, available.y)
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            if (enabled && stretchFloat > 0.5f && settleJob?.isActive != true) {
                settle(0f)
            }
            return Velocity.Zero
        }
    }

    fun reset() {
        settleJob?.cancel()
        settleJob = null
        stretchFloat = 0f
    }

    private fun snapTo(value: Float) {
        settleJob?.cancel()
        settleJob = null
        stretchFloat = value.coerceIn(0f, maxStretchPx)
    }

    private fun settle(initialVelocity: Float) {
        val start = stretchFloat
        settleJob = scope.launch {
            animate(
                initialValue = start,
                targetValue = 0f,
                initialVelocity = initialVelocity,
                animationSpec = HeroStretchReleaseSpring,
            ) { value, _ ->
                stretchFloat = value
            }
        }
    }
}

@Composable
fun rememberHeroStretchState(
    listState: LazyListState,
    enabled: Boolean,
): HeroStretchState {
    val scope = rememberCoroutineScope()
    val maxStretchPx = with(LocalDensity.current) { HERO_STRETCH_MAX.toPx() }
    return remember(listState, maxStretchPx, enabled) {
        HeroStretchState(
            scope = scope,
            maxStretchPx = maxStretchPx,
            enabled = enabled,
            isAtTop = { !listState.canScrollBackward },
        )
    }
}

/** Expands hero height smoothly by [stretchPx] on mobile pull-down overscroll. */
fun Modifier.heroStretchHeight(
    baseHeight: Dp,
    stretchPx: () -> Float,
): Modifier = layout { measurable, constraints ->
    val extra = stretchPx().coerceAtLeast(0f).roundToInt()
    val height = baseHeight.roundToPx() + extra
    val placeable = measurable.measure(
        constraints.copy(minHeight = height, maxHeight = height),
    )
    layout(placeable.width, height) { placeable.place(0, 0) }
}

/** GPU-only zoom anchored at top-center for the pulled hero artwork. */
fun Modifier.heroStretchZoom(
    stretchPx: () -> Float,
): Modifier = graphicsLayer {
    val zoom = 1f + stretchPx().coerceAtLeast(0f) / size.height.coerceAtLeast(1f)
    transformOrigin = TransformOrigin(0.5f, 0f)
    scaleX = zoom
    scaleY = zoom
}

/** Full-thumb mobile portrait hero height (~70–74% viewport, clamped 460–640 dp) giving artwork room above the fold while leaving a scroll cue for Episodes/Related. */
internal fun calculateMobileDetailsHeroHeightDp(screenWidthDp: Int, screenHeightDp: Int): Int {
    val byWidth = (screenWidthDp * 1.35f).toInt()
    val byViewport = (screenHeightDp * 0.74f).toInt()
    return minOf(byWidth, byViewport).coerceIn(460, 640)
}
