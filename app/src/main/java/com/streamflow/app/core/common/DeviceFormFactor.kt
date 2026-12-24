package com.streamflow.app.core.common

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.runtime.staticCompositionLocalOf

enum class DeviceFormFactor {
    TV,
    MOBILE,
}

fun detectDeviceFormFactor(context: Context): DeviceFormFactor {
    val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    val isTelevisionMode =
        uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    val hasLeanback = context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
    return if (isTelevisionMode || hasLeanback) {
        DeviceFormFactor.TV
    } else {
        DeviceFormFactor.MOBILE
    }
}

val LocalDeviceFormFactor = staticCompositionLocalOf { DeviceFormFactor.TV }
