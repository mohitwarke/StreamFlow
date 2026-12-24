package com.streamflow.app

import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ComposeView
import com.streamflow.app.browser.ActivityFullscreenVideoController
import com.streamflow.app.browser.LocalFullscreenVideoController
import com.streamflow.app.browser.MediaKeyAction
import com.streamflow.app.core.common.DeviceFormFactor
import com.streamflow.app.core.common.LocalDeviceFormFactor
import com.streamflow.app.core.common.detectDeviceFormFactor
import com.streamflow.app.ui.mobile.MobileAppRoot
import com.streamflow.app.ui.theme.StreamFlowTheme
import com.streamflow.app.ui.tv.TvAppRoot

class MainActivity : ComponentActivity() {

    private var fullscreenController: ActivityFullscreenVideoController? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val formFactor = detectDeviceFormFactor(this)

        val rootContainer = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setBackgroundColor(0xFF0B0E14.toInt())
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

        val composeView = ComposeView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setContent {
                CompositionLocalProvider(
                    LocalDeviceFormFactor provides formFactor,
                    LocalFullscreenVideoController provides controller,
                ) {
                    StreamFlowTheme(formFactor = formFactor) {
                        when (formFactor) {
                            DeviceFormFactor.TV -> TvAppRoot()
                            DeviceFormFactor.MOBILE -> MobileAppRoot()
                        }
                    }
                }
            }
        }

        rootContainer.addView(composeView)
        rootContainer.addView(fullscreenContainer)
        setContentView(rootContainer)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val controller = fullscreenController
        if (controller != null && controller.isFullscreen && event.action == KeyEvent.ACTION_DOWN) {
            val mediaAction = when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> MediaKeyAction.PLAY_PAUSE
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> MediaKeyAction.FAST_FORWARD
                KeyEvent.KEYCODE_MEDIA_REWIND -> MediaKeyAction.REWIND
                else -> null
            }
            if (mediaAction != null && controller.dispatchMediaKey(mediaAction)) {
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onDestroy() {
        fullscreenController?.setMediaKeyHandler(null)
        fullscreenController?.exitFullscreen()
        fullscreenController = null
        super.onDestroy()
    }
}
