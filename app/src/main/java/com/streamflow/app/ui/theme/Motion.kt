package com.streamflow.app.ui.theme

import android.content.Context
import android.provider.Settings
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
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
 * Single-screen fade-in: the outgoing screen is removed immediately (ExitTransition.None)
 * so two full Lazy screens are never composited/drawn together on low-end TV GPUs.
 */
fun screenEnterTransition(enabled: Boolean): EnterTransition =
    if (enabled) fadeIn(animationSpec = tween(durationMillis = 160)) else EnterTransition.None

fun screenExitTransition(): ExitTransition = ExitTransition.None
