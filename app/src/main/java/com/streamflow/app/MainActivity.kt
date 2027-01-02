package com.streamflow.app

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.streamflow.app.browser.ActivityFullscreenVideoController
import com.streamflow.app.browser.LocalFullscreenVideoController
import com.streamflow.app.browser.MediaKeyAction
import com.streamflow.app.core.common.AppUpdateNotifier
import com.streamflow.app.core.common.DeviceFormFactor
import com.streamflow.app.core.common.LocalDeviceFormFactor
import com.streamflow.app.core.common.UiRefreshRatePolicy
import com.streamflow.app.core.common.detectDeviceFormFactor
import com.streamflow.app.data.model.AppThemeMode
import com.streamflow.app.ui.mobile.MobileAppRoot
import com.streamflow.app.ui.theme.StreamFlowTheme
import com.streamflow.app.ui.tv.TvAppRoot
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class MainActivity : ComponentActivity() {

    private var fullscreenController: ActivityFullscreenVideoController? = null
    private val updateDialogRequestSignal = mutableIntStateOf(0)
    private var formFactor = DeviceFormFactor.TV
    private var requestedRefreshRate: Float? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        consumeUpdateIntent(intent)

        formFactor = detectDeviceFormFactor(this)

        // Ensure edge-to-edge full-screen rendering on Android 15+ and TV displays.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (formFactor == DeviceFormFactor.TV) {
            WindowInsetsControllerCompat(window, window.decorView).apply {
                hide(WindowInsetsCompat.Type.systemBars())
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }

        val rootContainer = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setBackgroundColor(0xFF000000.toInt())
        }

        val fullscreenContainer = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setBackgroundColor(0xFF000000.toInt())
            visibility = View.GONE
        }

        val controller = ActivityFullscreenVideoController(this, fullscreenContainer)
        fullscreenController = controller
        val themeModeFlow = (application as StreamFlowApp).appContainer.preferencesRepository
            .observePreferences()
            .map { it.themeMode }
            .distinctUntilChanged()

        val composeView = ComposeView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setContent {
                val defaultThemeMode = if (formFactor == DeviceFormFactor.MOBILE) {
                    AppThemeMode.AMOLED_BLACK
                } else {
                    AppThemeMode.APPLE_TV_CHARCOAL
                }
                val themeMode by themeModeFlow.collectAsStateWithLifecycle(initialValue = defaultThemeMode)
                LaunchedEffect(themeMode) {
                    applySystemBarsTheme(rootContainer, themeMode)
                }
                CompositionLocalProvider(
                    LocalDeviceFormFactor provides formFactor,
                    LocalFullscreenVideoController provides controller,
                ) {
                    StreamFlowTheme(
                        formFactor = formFactor,
                        themeMode = themeMode,
                    ) {
                        val updateSignal = updateDialogRequestSignal.intValue
                        when (formFactor) {
                            DeviceFormFactor.TV -> TvAppRoot(updateDialogSignal = updateSignal)
                            DeviceFormFactor.MOBILE -> MobileAppRoot(updateDialogSignal = updateSignal)
                        }
                    }
                }
            }
        }

        rootContainer.addView(composeView)
        rootContainer.addView(fullscreenContainer)
        setContentView(rootContainer)
    }

    override fun onResume() {
        super.onResume()
        applyUiRefreshRate()
    }

    override fun onStop() {
        clearUiRefreshRate()
        super.onStop()
    }

    /**
     * Keeps the phone status bar and 3-button / gesture navigation bar seamlessly matched
     * to the active StreamFlow theme (AMOLED, Charcoal, Deep Slate, Warm Obsidian).
     */
    private fun applySystemBarsTheme(rootContainer: View, themeMode: AppThemeMode) {
        val bgArgb = when (themeMode) {
            AppThemeMode.AMOLED_BLACK -> 0xFF000000.toInt()
            AppThemeMode.APPLE_TV_CHARCOAL -> 0xFF111114.toInt()
            AppThemeMode.DARK_SLATE -> 0xFF0C1118.toInt()
            AppThemeMode.WARM_OBSIDIAN -> 0xFF120E0D.toInt()
        }
        rootContainer.setBackgroundColor(bgArgb)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            @Suppress("DEPRECATION")
            window.statusBarColor = bgArgb
            @Suppress("DEPRECATION")
            window.navigationBarColor = bgArgb
        }
    }

    /**
     * Phones with 90/120 Hz panels can opt into their highest UI mode up to 120 Hz for smoother
     * scrolling and press/focus motion. TV stays on its native 60 Hz mode, and battery saver is
     * respected. The request is released in [onStop] so it never keeps the panel high while the
     * app is backgrounded.
     */
    private fun applyUiRefreshRate() {
        if (formFactor != DeviceFormFactor.MOBILE) return
        val powerSave = getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
        @Suppress("DEPRECATION")
        val supportedRates = windowManager.defaultDisplay.supportedModes
            ?.map { it.refreshRate }
            .orEmpty()
        val chosen = UiRefreshRatePolicy.chooseUiRefreshRate(
            supportedRates = supportedRates,
            isTv = false,
            powerSaveMode = powerSave,
        )
        requestedRefreshRate = chosen
        updateWindowRefreshRate(chosen)
    }

    private fun clearUiRefreshRate() {
        if (formFactor != DeviceFormFactor.MOBILE || requestedRefreshRate == null) return
        requestedRefreshRate = null
        updateWindowRefreshRate(null)
    }

    private fun updateWindowRefreshRate(rate: Float?) {
        val attrs = window.attributes
        attrs.preferredRefreshRate = rate ?: 0f
        window.attributes = attrs
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeUpdateIntent(intent)
    }

    private fun consumeUpdateIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(AppUpdateNotifier.EXTRA_OPEN_UPDATE_DIALOG, false) == true) {
            updateDialogRequestSignal.intValue += 1
            intent.removeExtra(AppUpdateNotifier.EXTRA_OPEN_UPDATE_DIALOG)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val controller = fullscreenController
        if (controller != null && controller.isFullscreen) {
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                controller.exitFullscreen()
                return true
            }
            val mediaAction = when (keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                -> MediaKeyAction.PLAY_PAUSE
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
                KeyEvent.KEYCODE_DPAD_RIGHT,
                -> MediaKeyAction.FAST_FORWARD
                KeyEvent.KEYCODE_MEDIA_REWIND,
                KeyEvent.KEYCODE_DPAD_LEFT,
                -> MediaKeyAction.REWIND
                else -> null
            }
            if (mediaAction != null && controller.dispatchMediaKey(mediaAction)) {
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        fullscreenController?.setMediaKeyHandler(null)
        fullscreenController?.exitFullscreen()
        fullscreenController = null
        super.onDestroy()
    }
}
