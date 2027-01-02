package com.streamflow.app.ui.components

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Pure spring state for a draggable Jelly floating tab bar pill.
 * Runs inside [androidx.compose.runtime.withFrameNanos] only while actively moving
 * (zero idle Choreographer cost when resting on a tab).
 */
@Stable
internal class JellyTabSpring(
    initial: Double,
    private val stiffness: Double,
    private val dampingRatio: Double,
) {
    var value: Double = initial
    var velocity: Double = 0.0

    fun snapTo(target: Double) {
        value = target
        velocity = 0.0
    }

    fun advance(target: Double, dtSeconds: Double) {
        val dt = dtSeconds.coerceIn(0.0, 0.032)
        val c = 2.0 * dampingRatio * sqrt(stiffness)
        val x = value - target
        val acc = -stiffness * x - c * velocity
        velocity += acc * dt
        value += velocity * dt
    }

    fun isAtRest(target: Double, epsilon: Double = 0.001): Boolean =
        abs(value - target) < epsilon && abs(velocity) < epsilon
}

internal data class JellyTabFrame(
    val position: Float,
    val pillScaleX: Float = 1f,
    val pillScaleY: Float = 1f,
    val trackScale: Float = 1f,
    val trackOffsetY: Float = 0f,
    val activeIconScale: Float = 1f,
)

@Stable
internal class JellyTabBarMotion(initialIndex: Int, private var tabCount: Int) {
    private val position = JellyTabSpring(initialIndex.coerceAtLeast(0).toDouble(), stiffness = 560.0, dampingRatio = 0.80)
    private val pillStretchX = JellyTabSpring(1.0, stiffness = 340.0, dampingRatio = 0.70)
    private val pillSquishY = JellyTabSpring(1.0, stiffness = 360.0, dampingRatio = 0.76)
    private val trackPress = JellyTabSpring(1.0, stiffness = 360.0, dampingRatio = 0.82)
    private val trackLiftY = JellyTabSpring(0.0, stiffness = 320.0, dampingRatio = 0.80)
    private val iconBounce = JellyTabSpring(1.0, stiffness = 380.0, dampingRatio = 0.62)

    private var target: Double = position.value
    private var dragging: Boolean = false
    private var dragStartX: Double = 0.0
    private var dragStartY: Double = 0.0
    private var dragStartTarget: Double = target
    private var barWidthPx: Double = 0.0
    private var barHeightPx: Double = 64.0
    private var movedPx: Double = 0.0
    private var releasePending: Boolean = false

    private val maxIndex: Int get() = (tabCount - 1).coerceAtLeast(0)
    private val tabWidthPx: Double get() = barWidthPx / tabCount.coerceAtLeast(1)

    var isRunning by mutableStateOf(false)
        private set
    var frame by mutableStateOf(JellyTabFrame(position.value.toFloat()))
        private set

    fun updateLayout(widthPx: Float, heightPx: Float, count: Int) {
        barWidthPx = widthPx.toDouble()
        barHeightPx = heightPx.toDouble().coerceAtLeast(1.0)
        tabCount = count.coerceAtLeast(1)
        target = target.coerceIn(0.0, maxIndex.toDouble())
        publish()
    }

    fun selectTab(index: Int, animate: Boolean) {
        val clamped = index.coerceIn(0, maxIndex).toDouble()
        dragging = false
        if (!animate) {
            target = clamped
            position.snapTo(clamped)
            pillStretchX.snapTo(1.0)
            pillSquishY.snapTo(1.0)
            trackPress.snapTo(1.0)
            trackLiftY.snapTo(0.0)
            iconBounce.snapTo(1.0)
            releasePending = false
            isRunning = false
            publish()
            return
        }
        val dist = abs(clamped - position.value)
        target = clamped
        if (dist > 0.05) {
            // Subtle squash-and-stretch impulse proportional to jump distance.
            pillStretchX.velocity += (dist.coerceAtMost(2.5)) * 1.4
            pillSquishY.velocity -= (dist.coerceAtMost(2.5)) * 0.65
            iconBounce.snapTo(0.84)
        }
        releasePending = true
        isRunning = true
    }

    fun beginDrag(x: Float, y: Float) {
        if (barWidthPx <= 0.0) return
        dragging = true
        releasePending = false
        movedPx = 0.0
        dragStartX = x.toDouble()
        dragStartY = y.toDouble()
        val touchedIndex = indexAt(dragStartX).toDouble()
        dragStartTarget = touchedIndex
        target = touchedIndex
        isRunning = true
    }

    /** Returns the hovered tab index so callers can trigger subtle haptic ticks on boundary crosses. */
    fun dragTo(x: Float, y: Float): Int {
        if (!dragging || tabWidthPx <= 0.0) return target.toInt().coerceIn(0, maxIndex)
        val dx = x.toDouble() - dragStartX
        val dy = y.toDouble() - dragStartY
        movedPx = max(movedPx, max(abs(dx), abs(dy)))
        val raw = dragStartTarget + dx / tabWidthPx
        target = rubberBand(raw, 0.0, maxIndex.toDouble(), factor = 0.22)
        trackLiftY.snapTo(rubberBand(dy * 0.16, -8.0, 8.0, factor = 0.25))
        return floor(raw + 0.5).toInt().coerceIn(0, maxIndex)
    }

    fun finishDrag(fallbackIndex: Int): Int {
        if (!dragging) return fallbackIndex
        val chosen = if (movedPx < 8.0 && tabWidthPx > 0.0) {
            indexAt(dragStartX)
        } else {
            floor(target + 0.5).toInt().coerceIn(0, maxIndex)
        }
        dragging = false
        target = chosen.toDouble()
        releasePending = true
        iconBounce.snapTo(0.86)
        isRunning = true
        return chosen
    }

    fun cancelDrag(selectedIndex: Int) {
        dragging = false
        target = selectedIndex.coerceIn(0, maxIndex).toDouble()
        releasePending = false
        isRunning = true
    }

    fun advance(dtSeconds: Double) {
        val dt = dtSeconds.coerceIn(0.0, 0.048)
        position.advance(target, dt)
        val speed = (abs(position.velocity) / max(1, maxIndex)).coerceIn(0.0, 4.0)
        val desiredStretchX = if (dragging) 1.09 + speed * 0.06 else 1.0 + speed * 0.10
        val desiredSquishY = if (dragging) 0.94 - speed * 0.02 else 1.0 - speed * 0.04
        pillStretchX.advance(desiredStretchX.coerceIn(1.0, 1.24), dt)
        pillSquishY.advance(desiredSquishY.coerceIn(0.88, 1.0), dt)
        trackPress.advance(if (dragging) 1.022 else 1.0, dt)
        if (!dragging) {
            trackLiftY.advance(0.0, dt)
        }
        iconBounce.advance(1.0, dt)
        if (releasePending && abs(position.value - target) < 0.04) {
            releasePending = false
        }
        publish()
        isRunning = dragging || releasePending ||
            !position.isAtRest(target) ||
            !pillStretchX.isAtRest(1.0) ||
            !pillSquishY.isAtRest(1.0) ||
            !trackPress.isAtRest(1.0) ||
            !trackLiftY.isAtRest(0.0) ||
            !iconBounce.isAtRest(1.0)
    }

    private fun indexAt(x: Double): Int =
        if (tabWidthPx <= 0.0) 0 else floor(x / tabWidthPx).toInt().coerceIn(0, maxIndex)

    private fun rubberBand(value: Double, min: Double, max: Double, factor: Double): Double = when {
        value < min -> min + (value - min) * factor
        value > max -> max + (value - max) * factor
        else -> value
    }

    private fun publish() {
        frame = JellyTabFrame(
            position = position.value.toFloat(),
            pillScaleX = pillStretchX.value.toFloat(),
            pillScaleY = pillSquishY.value.toFloat(),
            trackScale = trackPress.value.toFloat(),
            trackOffsetY = trackLiftY.value.toFloat(),
            activeIconScale = iconBounce.value.toFloat(),
        )
    }
}
