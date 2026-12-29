package com.streamflow.app.ui.theme

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.staticCompositionLocalOf

private val AppleTvTransitionEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * True when the user wants screen transitions enabled AND the device's system animations
 * ("Remove animations" / animator or transition scale = 0) are not turned off.
 */
val LocalScreenTransitionsEnabled = staticCompositionLocalOf { true }

fun areSystemAnimationsEnabled(context: Context): Boolean {
    val animatorScale = Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    )
    val transitionScale = Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.TRANSITION_ANIMATION_SCALE,
        1f,
    )
    return animatorScale > 0.01f && transitionScale > 0.01f
}

/**
 * Resolves whether animations should run for this device right now.
 */
fun resolveScreenTransitionsEnabled(
    context: Context,
    preferenceEnabled: Boolean,
): Boolean = preferenceEnabled && areSystemAnimationsEnabled(context)

/**
 * TV transition: single-layer Apple TV-style deceleration fade-in with ExitTransition.None,
 * cutting GPU overdraw in half on low-RAM TVs like Hisense A71F.
 */
fun screenEnterTransition(enabled: Boolean): EnterTransition =
    if (enabled) {
        fadeIn(animationSpec = tween(durationMillis = 150, easing = AppleTvTransitionEasing))
    } else {
        EnterTransition.None
    }

fun screenExitTransition(enabled: Boolean = true): ExitTransition = ExitTransition.None

/**
 * Mobile transition: restores the smooth v0.16.3 (bb718cd) symmetric 200ms FastOutSlowInEasing
 * crossfade so mobile bottom-bar tab switches stay silky with zero dip to black.
 */
fun mobileEnterTransition(enabled: Boolean): EnterTransition =
    if (enabled) {
        fadeIn(animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing))
    } else {
        EnterTransition.None
    }

fun mobileExitTransition(enabled: Boolean): ExitTransition =
    if (enabled) {
        fadeOut(animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing))
    } else {
        ExitTransition.None
    }
