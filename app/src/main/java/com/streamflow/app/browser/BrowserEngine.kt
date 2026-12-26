package com.streamflow.app.browser

import kotlinx.coroutines.flow.StateFlow

interface BrowserEngine {
    val state: StateFlow<BrowserState>

    fun loadUrl(url: String)
    fun canGoBackNow(): Boolean
    fun goBack()
    fun goBackSmart(initialUrl: String, onAtRoot: () -> Unit)
    fun goForward()
    fun reload()
    fun stopLoading()
    fun onPause()
    fun onResume()
    fun suspendWebMediaForNativePlayer(onSuspended: () -> Unit)
    fun resumeFromNativePlayer(restoreEmbeddedPlayers: Boolean = false)
    /** Strips all <video>/<audio> src and blanks every <iframe> so the web player is fully stopped. */
    fun stopWebMediaPermanently()
    fun exitFullscreen()
    fun navigateSpatial(direction: SpatialDirection, onAtTopEdge: () -> Unit = {})
    fun activateFocusedElement()
    fun hideSpatialFocusRing()
    fun setWebViewVisible(visible: Boolean)
    fun dispatchNativeTap(x: Float, y: Float)
    fun scrollWebViewBy(dx: Int, dy: Int)
    fun dispatchMediaAction(action: MediaKeyAction)
    fun resolveActiveVideoStream(onResult: (DetectedMediaStream?) -> Unit)
    fun destroy()
}
