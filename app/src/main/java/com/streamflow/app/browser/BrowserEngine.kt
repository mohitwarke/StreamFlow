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
    fun exitFullscreen()
    fun navigateSpatial(direction: SpatialDirection, onAtTopEdge: () -> Unit = {})
    fun activateFocusedElement()
    fun dispatchMediaAction(action: MediaKeyAction)
    fun resolveActiveVideoUrl(onResult: (String?) -> Unit)
    fun destroy()
}
