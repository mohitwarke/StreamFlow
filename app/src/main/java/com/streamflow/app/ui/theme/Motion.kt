package com.streamflow.app.ui.theme

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * True when the user wants screen transitions enabled AND the device's system animations
 * ("Remove animations" / animator duration scale = 0) are not turned off.
 */
val LocalScreenTransitionsEnabled = staticCompositionLocalOf { true }

fun areSystemAnimationsEnabled(context: Context): Boolean {
    val scale = Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    )
    return scale > 0.01f
}

/**
 * Resolves whether animations should run for this device right now.
 */
fun resolveScreenTransitionsEnabled(
    context: Context,
    preferenceEnabled: Boolean,
): Boolean = preferenceEnabled && areSystemAnimationsEnabled(context)

/**
 * Symmetric overlapping crossfade matching v0.16.3's smooth feel without dipping to black.
 * Equal enter/exit durations keep combined opacity balanced on both mobile and TV.
 */
fun screenEnterTransition(enabled: Boolean): EnterTransition =
    if (enabled) {
        fadeIn(animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing))
    } else {
        EnterTransition.None
    }

fun screenExitTransition(enabled: Boolean = true): ExitTransition =
    if (enabled) {
        fadeOut(animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing))
    } else {
        ExitTransition.None
    }
