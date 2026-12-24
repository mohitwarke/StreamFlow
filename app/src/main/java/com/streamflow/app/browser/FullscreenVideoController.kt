package com.streamflow.app.browser

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.widget.FrameLayout
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

interface FullscreenVideoController {
    val isFullscreen: Boolean
    fun enterFullscreen(
        customView: View,
        callback: WebChromeClient.CustomViewCallback,
        onStateChanged: (Boolean) -> Unit,
    )
    fun exitFullscreen()
    fun setMediaKeyHandler(handler: ((MediaKeyAction) -> Unit)?)
}

class ActivityFullscreenVideoController(
    private val activity: Activity,
    private val container: FrameLayout,
) : FullscreenVideoController {

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var stateCallback: ((Boolean) -> Unit)? = null
    private var mediaKeyHandler: ((MediaKeyAction) -> Unit)? = null

    override val isFullscreen: Boolean
        get() = customView != null

    override fun setMediaKeyHandler(handler: ((MediaKeyAction) -> Unit)?) {
        mediaKeyHandler = handler
    }

    fun dispatchMediaKey(action: MediaKeyAction): Boolean {
        val handler = mediaKeyHandler ?: return false
        handler(action)
        return true
    }

    override fun enterFullscreen(
        customView: View,
        callback: WebChromeClient.CustomViewCallback,
        onStateChanged: (Boolean) -> Unit,
    ) {
        if (this.customView != null) {
            callback.onCustomViewHidden()
            return
        }

        this.customView = customView
        this.customViewCallback = callback
        this.stateCallback = onStateChanged

        container.removeAllViews()
        container.addView(
            customView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        container.visibility = View.VISIBLE
        container.bringToFront()
        customView.requestFocus()

        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setSystemBarsHidden(hidden = true)
        onStateChanged(true)
    }

    override fun exitFullscreen() {
        val currentView = customView ?: return
        val callback = customViewCallback
        val onStateChanged = stateCallback

        customView = null
        customViewCallback = null
        stateCallback = null

        container.removeView(currentView)
        container.visibility = View.GONE

        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setSystemBarsHidden(hidden = false)

        runCatching { callback?.onCustomViewHidden() }
        onStateChanged?.invoke(false)
    }

    private fun setSystemBarsHidden(hidden: Boolean) {
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hidden) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

val LocalFullscreenVideoController = staticCompositionLocalOf<FullscreenVideoController?> { null }
