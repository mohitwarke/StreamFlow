package com.streamflow.app.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Message
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.streamflow.app.core.common.DeviceFormFactor
import com.streamflow.app.core.common.DevicePerformanceDetector
import com.streamflow.app.data.model.BrowserPreferences
import com.streamflow.app.data.model.UserAgentMode
import com.streamflow.app.data.model.WebsiteRenderMode
import java.io.ByteArrayInputStream
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class WebViewEngine(
    context: Context,
    private val formFactor: DeviceFormFactor,
    private val preferences: BrowserPreferences,
    private val userAgentOverride: UserAgentMode?,
    private val renderMode: WebsiteRenderMode = WebsiteRenderMode.LITE_WEB,
    private val fullscreenController: FullscreenVideoController?,
    private val onPageVisited: (title: String, url: String) -> Unit,
) : BrowserEngine {

    private val _state = MutableStateFlow(BrowserState())
    override val state: StateFlow<BrowserState> = _state.asStateFlow()

    private var isDestroyed = false
    private var lastRecordedUrl: String? = null
    private var lastSpatialMoveMs = 0L
    private val performanceProfile = DevicePerformanceDetector.detect(context)
    private val effectiveUserAgent = BrowserPolicy.userAgentFor(
        userAgentOverride
            ?: if (preferences.lowRenderMode) UserAgentMode.MOBILE else preferences.userAgentMode,
    )

    val webView: WebView = WebView(context).apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        setBackgroundColor(0xFF000000.toInt())
        setLayerType(View.LAYER_TYPE_HARDWARE, null)
        // Prevent Android 9 from CPU-throttling the active video renderer on 2 GB RAM TVs.
        setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
        overScrollMode = View.OVER_SCROLL_NEVER
        scrollBarStyle = View.SCROLLBARS_OUTSIDE_OVERLAY
        isFocusable = true
        isFocusableInTouchMode = true
        configureSettings(this)
        configureClients(this)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureSettings(view: WebView) {
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = false
            displayZoomControls = false
            allowFileAccess = false
            allowContentAccess = false
            setGeolocationEnabled(false)
            offscreenPreRaster = false
            cacheMode = WebSettings.LOAD_DEFAULT
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = !preferences.blockPopups
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            userAgentString = effectiveUserAgent
        }

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(view, true)
        }
    }

    private fun configureClients(view: WebView) {
        view.webViewClient = object : WebViewClient() {

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?,
            ): WebResourceResponse? {
                val requestUrl = request?.url?.toString()
                if (request != null && !request.isForMainFrame) {
                    val blockAd = preferences.blockPopups && AdBlockFilter.shouldBlock(requestUrl)
                    val blockLiteBloat = renderMode != WebsiteRenderMode.ORIGINAL_WEB &&
                        preferences.tvPerformanceMode &&
                        AdBlockFilter.shouldBlockLiteWebBloat(requestUrl)
                    if (blockAd || blockLiteBloat) {
                        return WebResourceResponse(
                            "text/plain",
                            "utf-8",
                            ByteArrayInputStream(ByteArray(0)),
                        )
                    }
                }
                val detectedSub = ExternalPlayerLauncher.detectSubtitleTrack(requestUrl)
                if (detectedSub != null) {
                    _state.update { current ->
                        if (current.detectedSubtitles.any { it.url == detectedSub.url }) {
                            current
                        } else {
                            val updatedSubs = current.detectedSubtitles + detectedSub
                            current.copy(
                                detectedSubtitles = updatedSubs,
                                detectedMediaStream = current.detectedMediaStream?.copy(subtitleTracks = updatedSubs),
                            )
                        }
                    }
                }
                // Low Render Mode: block third-party decorative/tracking images while keeping
                // same-origin assets and known movie/anime poster CDNs intact.
                if (preferences.lowRenderMode && request != null && !request.isForMainFrame) {
                    val pageHost = runCatching { java.net.URI(_state.value.currentUrl).host }.getOrNull()
                    if (AdBlockFilter.shouldBlockLowRenderImage(requestUrl, pageHost)) {
                        return WebResourceResponse("image/png", "utf-8", ByteArrayInputStream(ByteArray(0)))
                    }
                }

                val reqHeaders = request?.requestHeaders.orEmpty()
                val acceptHeader = (reqHeaders["Accept"] ?: reqHeaders["accept"]).orEmpty().lowercase()
                val isMediaAccept = acceptHeader.contains("mpegurl") || acceptHeader.contains("dash+xml")
                if ((ExternalPlayerLauncher.isDirectMediaUrl(requestUrl) || isMediaAccept) && requestUrl != null) {
                    val referer = reqHeaders["Referer"] ?: reqHeaders["referer"] ?: _state.value.currentUrl.takeIf { it.isNotBlank() }
                    val origin = reqHeaders["Origin"] ?: reqHeaders["origin"] ?: referer?.let { ref ->
                        runCatching {
                            val u = java.net.URI(ref)
                            if (u.scheme != null && u.host != null) "${u.scheme}://${u.host}" else null
                        }.getOrNull()
                    }
                    val cookie = runCatching { CookieManager.getInstance().getCookie(requestUrl) }.getOrNull()
                    _state.update { current ->
                        val prevUrl = current.detectedMediaStream?.url
                        if (ExternalPlayerLauncher.shouldReplaceDetectedStream(prevUrl, requestUrl)) {
                            current.copy(
                                detectedMediaStream = DetectedMediaStream(
                                    url = requestUrl,
                                    refererUrl = referer,
                                    originUrl = origin,
                                    cookieHeader = cookie,
                                    userAgent = effectiveUserAgent,
                                    subtitleTracks = current.detectedSubtitles,
                                ),
                            )
                        } else {
                            current
                        }
                    }
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?,
            ): Boolean {
                val targetUrl = request?.url?.toString()
                return !BrowserPolicy.isNavigationAllowed(targetUrl)
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                if (isDestroyed) return
                _state.update { current ->
                    current.copy(
                        currentUrl = url ?: current.currentUrl,
                        isLoading = true,
                        progress = 10,
                        errorMessage = null,
                        detectedMediaStream = null,
                        detectedSubtitles = emptyList(),
                        canGoBack = view?.canGoBack() ?: current.canGoBack,
                        canGoForward = view?.canGoForward() ?: current.canGoForward,
                    )
                }
            }

            override fun onPageCommitVisible(view: WebView?, url: String?) {
                if (isDestroyed) return
                _state.update { current ->
                    current.copy(
                        canGoBack = view?.canGoBack() ?: current.canGoBack,
                        canGoForward = view?.canGoForward() ?: current.canGoForward,
                    )
                }
                injectTvNavigationIfNeeded(view)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                if (isDestroyed) return
                val resolvedUrl = url ?: view?.url.orEmpty()
                val resolvedTitle = view?.title?.takeIf { it.isNotBlank() } ?: resolvedUrl
                _state.update { current ->
                    current.copy(
                        currentUrl = resolvedUrl,
                        pageTitle = resolvedTitle,
                        isLoading = false,
                        progress = 100,
                        canGoBack = view?.canGoBack() ?: false,
                        canGoForward = view?.canGoForward() ?: false,
                    )
                }
                recordVisitIfChanged(resolvedTitle, resolvedUrl)
                injectTvNavigationIfNeeded(view)
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                if (isDestroyed) return
                val resolvedUrl = url ?: return
                val resolvedTitle = view?.title?.takeIf { it.isNotBlank() } ?: resolvedUrl
                val previousUrl = _state.value.currentUrl
                val urlChanged = resolvedUrl != previousUrl
                val pathChanged = runCatching {
                    val prevUri = java.net.URI(previousUrl)
                    val nextUri = java.net.URI(resolvedUrl)
                    prevUri.host != nextUri.host || prevUri.path != nextUri.path
                }.getOrDefault(urlChanged)
                _state.update { current ->
                    current.copy(
                        currentUrl = resolvedUrl,
                        pageTitle = resolvedTitle,
                        // Only clear detected stream when navigating to a different host/path, not
                        // when an embed player updates query/hash params on the same movie page.
                        detectedMediaStream = if (pathChanged) null else current.detectedMediaStream,
                        detectedSubtitles = if (pathChanged) emptyList() else current.detectedSubtitles,
                        canGoBack = view?.canGoBack() ?: current.canGoBack,
                        canGoForward = view?.canGoForward() ?: current.canGoForward,
                    )
                }
                if (pathChanged) {
                    view?.evaluateJavascript("window.__streamFlowNav && window.__streamFlowNav.resetFocus();", null)
                }
                if (!isReload) {
                    recordVisitIfChanged(resolvedTitle, resolvedUrl)
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?,
            ) {
                if (isDestroyed || request?.isForMainFrame != true) return
                val rawDescription = error?.description?.toString().orEmpty()
                if (rawDescription.contains("ERR_ABORTED", ignoreCase = true)) {
                    return
                }
                val description = rawDescription.takeIf { it.isNotBlank() }
                    ?: "Unable to load this website."
                _state.update { current ->
                    current.copy(
                        isLoading = false,
                        errorMessage = description,
                    )
                }
            }

            override fun onRenderProcessGone(
                view: WebView?,
                detail: RenderProcessGoneDetail?,
            ): Boolean {
                fullscreenController?.exitFullscreen()
                _state.update { current ->
                    current.copy(
                        isLoading = false,
                        isFullscreenVideo = false,
                        renderProcessCrashed = true,
                    )
                }
                destroy()
                // Return true so the host process stays alive and shows our recovery UI.
                return true
            }
        }

        view.webChromeClient = object : WebChromeClient() {

            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (isDestroyed) return
                val clamped = newProgress.coerceIn(0, 100)
                if (clamped == _state.value.progress && (clamped < 100) == _state.value.isLoading) {
                    return
                }
                _state.update { current ->
                    current.copy(
                        progress = clamped,
                        isLoading = clamped < 100,
                    )
                }
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                if (isDestroyed || title.isNullOrBlank()) return
                _state.update { current -> current.copy(pageTitle = title) }
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (isDestroyed || view == null || callback == null) {
                    callback?.onCustomViewHidden()
                    return
                }
                val controller = fullscreenController
                if (controller == null) {
                    callback.onCustomViewHidden()
                    return
                }
                controller.enterFullscreen(view, callback) { active ->
                    _state.update { it.copy(isFullscreenVideo = active) }
                    if (active && !isDestroyed) {
                        webView.evaluateJavascript(
                            "window.__streamFlowNav && window.__streamFlowNav.hideRing();",
                            null,
                        )
                    }
                }
            }

            override fun onHideCustomView() {
                fullscreenController?.exitFullscreen()
                _state.update { it.copy(isFullscreenVideo = false) }
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?,
            ): Boolean {
                if (preferences.blockPopups) {
                    return false
                }
                // Never spawn background tabs; reuse the single WebView if a link requests a new window.
                val hitUrl = view?.hitTestResult?.extra
                if (BrowserPolicy.isNavigationAllowed(hitUrl)) {
                    loadUrl(hitUrl!!)
                }
                return false
            }

            override fun onJsAlert(
                view: WebView?,
                url: String?,
                message: String?,
                result: JsResult?,
            ): Boolean {
                if (preferences.blockPopups) {
                    // Must call cancel() or WebView's JS thread will deadlock permanently.
                    result?.cancel()
                    return true
                }
                return super.onJsAlert(view, url, message, result)
            }

            override fun onJsConfirm(
                view: WebView?,
                url: String?,
                message: String?,
                result: JsResult?,
            ): Boolean {
                if (preferences.blockPopups) {
                    result?.cancel()
                    return true
                }
                return super.onJsConfirm(view, url, message, result)
            }

            override fun onJsPrompt(
                view: WebView?,
                url: String?,
                message: String?,
                defaultValue: String?,
                result: JsPromptResult?,
            ): Boolean {
                if (preferences.blockPopups) {
                    result?.cancel()
                    return true
                }
                return super.onJsPrompt(view, url, message, defaultValue, result)
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                if (request == null) return
                val origin = request.origin?.toString()
                val requestedProtectedMedia =
                    request.resources.contains(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID)
                if (requestedProtectedMedia && BrowserPolicy.isProtectedMediaOriginAllowed(origin)) {
                    request.grant(arrayOf(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID))
                } else {
                    request.deny()
                }
            }
        }
    }

    private fun recordVisitIfChanged(title: String, url: String) {
        if (!BrowserPolicy.isNavigationAllowed(url)) return
        if (url == lastRecordedUrl) return
        lastRecordedUrl = url
        onPageVisited(title, url)
    }

    private fun injectTvNavigationIfNeeded(view: WebView?) {
        if (isDestroyed || formFactor != DeviceFormFactor.TV || view == null) return
        val applyGpuSaver = preferences.tvPerformanceMode && renderMode != WebsiteRenderMode.ORIGINAL_WEB
        val script = TvSpatialNavigationScript.buildInjectionScript(
            tvPerformanceMode = applyGpuSaver,
            aggressiveGpuSaver = applyGpuSaver && performanceProfile.aggressiveGpuSaver,
            lowRenderMode = preferences.lowRenderMode,
            blockPopups = preferences.blockPopups,
        )
        view.evaluateJavascript(script, null)
    }

    override fun loadUrl(url: String) {
        if (isDestroyed) return
        if (!BrowserPolicy.isNavigationAllowed(url)) {
            _state.update { it.copy(errorMessage = "Only http:// and https:// URLs are supported.") }
            return
        }
        _state.update { it.copy(currentUrl = url, isLoading = true, errorMessage = null) }
        webView.loadUrl(url)
    }

    override fun canGoBackNow(): Boolean {
        return !isDestroyed && webView.canGoBack()
    }

    override fun goBack() {
        if (!isDestroyed && webView.canGoBack()) {
            webView.goBack()
        }
    }

    override fun goBackSmart(initialUrl: String, onAtRoot: () -> Unit) {
        if (isDestroyed) {
            onAtRoot()
            return
        }
        val currentUrl = webView.url.orEmpty().trimEnd('/')
        val startUrl = initialUrl.trimEnd('/')
        // Avoid redirect-loop traps: if we're already back on the initial site URL (same host & path),
        // don't keep calling webView.goBack() through bounce entries.
        val atInitialPath = runCatching {
            val cur = java.net.URI(currentUrl)
            val init = java.net.URI(startUrl)
            cur.host.equals(init.host, ignoreCase = true) && cur.path.orEmpty().trimEnd('/') == init.path.orEmpty().trimEnd('/')
        }.getOrDefault(currentUrl.isNotEmpty() && currentUrl == startUrl)

        if (!atInitialPath && webView.canGoBack()) {
            webView.goBack()
            return
        }
        val escapedInitial = initialUrl.replace("'", "\\'")
        val js = """
            (function() {
              if (document.fullscreenElement) {
                try { document.exitFullscreen(); } catch (e) {}
                return 'exited_fs';
              }
              var current = (window.location.href || '').replace(/\/+$/, '');
              var start = '$escapedInitial'.replace(/\/+$/, '');
              if (current && start && current !== start && window.history.length > 1) {
                window.history.back();
                return 'spa_back';
              }
              return 'at_root';
            })();
        """.trimIndent()
        var handled = false
        val fallbackExit = {
            if (!handled) {
                handled = true
                onAtRoot()
            }
        }
        // Fail-open timeout so a hung/blocked page can never trap the user inside WebView.
        webView.postDelayed({ fallbackExit() }, 250L)
        webView.evaluateJavascript(js) { raw ->
            if (handled) return@evaluateJavascript
            val token = raw?.trim('"')
            if (token == "exited_fs" || token == "spa_back") {
                handled = true
            } else {
                fallbackExit()
            }
        }
    }

    override fun goForward() {
        if (!isDestroyed && webView.canGoForward()) {
            webView.goForward()
        }
    }

    override fun reload() {
        if (!isDestroyed) {
            _state.update { it.copy(errorMessage = null, isLoading = true) }
            webView.reload()
        }
    }

    override fun stopLoading() {
        if (!isDestroyed) {
            webView.stopLoading()
        }
    }

    override fun onPause() {
        if (!isDestroyed) {
            webView.onPause()
        }
    }

    override fun onResume() {
        if (!isDestroyed) {
            webView.onResume()
        }
    }

    override fun suspendWebMediaForNativePlayer(onSuspended: () -> Unit) {
        if (isDestroyed) {
            onSuspended()
            return
        }
        // Immediately stop active network segment fetches and tear down HTML5 <video> + embedded
        // player <iframe>s so Chromium releases its hardware MediaCodec and RAM before ExoPlayer starts.
        webView.stopLoading()
        val teardownJs = """
            (function() {
              try {
                var media = document.querySelectorAll('video, audio');
                for (var i = 0; i < media.length; i++) {
                  var m = media[i];
                  try { m.pause(); } catch (e) {}
                  try { m.muted = true; } catch (e) {}
                  try {
                    var sources = m.querySelectorAll('source');
                    for (var s = 0; s < sources.length; s++) sources[s].removeAttribute('src');
                    m.removeAttribute('src');
                    m.load();
                  } catch (e) {}
                }
                var iframes = document.querySelectorAll('iframe');
                for (var j = 0; j < iframes.length; j++) {
                  var f = iframes[j];
                  var src = f.getAttribute('src') || '';
                  if (src && src !== 'about:blank') {
                    f.setAttribute('data-sf-orig-src', src);
                    f.setAttribute('src', 'about:blank');
                  }
                }
              } catch (e) {}
              return 'suspended';
            })();
        """.trimIndent()
        var completed = false
        val finishSuspend = {
            if (!completed) {
                completed = true
                if (!isDestroyed) {
                    webView.onPause()
                    webView.pauseTimers()
                    webView.visibility = View.GONE
                }
                onSuspended()
            }
        }
        webView.evaluateJavascript(teardownJs) { finishSuspend() }
        // Safety fallback in case the JS thread is busy so Native Player never hangs.
        webView.postDelayed({ finishSuspend() }, 180L)
    }

    override fun stopWebMediaPermanently() {
        if (isDestroyed) return
        webView.stopLoading()
        val teardownJs = """
            (function() {
              try {
                var media = document.querySelectorAll('video, audio');
                for (var i = 0; i < media.length; i++) {
                  var m = media[i];
                  try { m.pause(); } catch (e) {}
                  try { m.muted = true; } catch (e) {}
                  try {
                    var sources = m.querySelectorAll('source');
                    for (var s = 0; s < sources.length; s++) sources[s].removeAttribute('src');
                    m.removeAttribute('src');
                    m.load();
                    m.setAttribute('data-sf-stopped', 'true');
                    m.style.setProperty('display', 'none', 'important');
                  } catch (e) {}
                }
                var iframes = document.querySelectorAll('iframe');
                for (var j = 0; j < iframes.length; j++) {
                  var f = iframes[j];
                  try {
                    f.removeAttribute('data-sf-orig-src');
                    f.setAttribute('src', 'about:blank');
                    f.setAttribute('data-sf-stopped', 'true');
                    f.style.setProperty('display', 'none', 'important');
                  } catch (e) {}
                }
                if (window.__streamFlowNav && window.__streamFlowNav.invalidateCache) {
                  window.__streamFlowNav.invalidateCache();
                }
              } catch (e) {}
              return 'stopped';
            })();
        """.trimIndent()
        // Intentionally do NOT call webView.pauseTimers() here: resuming immediately afterward
        // in resumeFromNativePlayer() would race with this async JS callback and freeze the SPA.
        webView.evaluateJavascript(teardownJs, null)
    }

    override fun resumeFromNativePlayer(restoreEmbeddedPlayers: Boolean) {
        if (isDestroyed) return
        webView.visibility = View.VISIBLE
        webView.resumeTimers()
        webView.onResume()
        if (restoreEmbeddedPlayers) {
            val restoreJs = """
                (function() {
                  try {
                    var iframes = document.querySelectorAll('iframe[data-sf-orig-src]');
                    for (var i = 0; i < iframes.length; i++) {
                      var f = iframes[i];
                      var orig = f.getAttribute('data-sf-orig-src');
                      if (orig) {
                        f.setAttribute('src', orig);
                        f.removeAttribute('data-sf-orig-src');
                      }
                    }
                  } catch (e) {}
                  return 'restored';
                })();
            """.trimIndent()
            webView.evaluateJavascript(restoreJs, null)
        }
    }

    override fun exitFullscreen() {
        fullscreenController?.exitFullscreen()
        _state.update { it.copy(isFullscreenVideo = false) }
    }

    override fun navigateSpatial(direction: SpatialDirection, onAtTopEdge: () -> Unit) {
        if (isDestroyed) return
        val now = SystemClock.uptimeMillis()
        if (now - lastSpatialMoveMs < 60L) return
        lastSpatialMoveMs = now
        val script = "window.__streamFlowNav ? window.__streamFlowNav.move('${direction.jsName}') : 'uninstalled';"
        webView.evaluateJavascript(script) { rawResult ->
            val cleaned = rawResult?.trim('"')
            if (direction == SpatialDirection.UP && (cleaned == "at_top" || cleaned == "uninstalled")) {
                onAtTopEdge()
            }
        }
    }

    override fun activateFocusedElement() {
        if (isDestroyed) return
        webView.evaluateJavascript(
            "window.__streamFlowNav && window.__streamFlowNav.activate();",
        ) { rawResult ->
            val cleaned = rawResult?.trim('"').orEmpty()
            if (cleaned.startsWith("input_focused")) {
                showSoftKeyboardForWebInput(cleaned)
            }
        }
    }

    private fun showSoftKeyboardForWebInput(resultToken: String) {
        if (isDestroyed) return
        if (!webView.hasFocus()) {
            webView.requestFocus(View.FOCUS_FORWARD)
        }
        val imm = webView.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        imm.restartInput(webView)
        if (imm.showSoftInput(webView, InputMethodManager.SHOW_IMPLICIT)) return

        val parts = resultToken.split(":")
        val cssX = parts.getOrNull(1)?.toFloatOrNull()
        val cssY = parts.getOrNull(2)?.toFloatOrNull()
        val density = webView.resources.displayMetrics.density.coerceAtLeast(1f)

        // Only synthesize a native tap if SHOW_IMPLICIT was rejected (avoids toggling overlays closed).
        if (cssX != null && cssY != null && webView.width > 0 && webView.height > 0) {
            val vx = (cssX * density).coerceIn(8f, (webView.width - 8).coerceAtLeast(16).toFloat())
            val vy = (cssY * density).coerceIn(8f, (webView.height - 8).coerceAtLeast(16).toFloat())
            dispatchNativeTap(vx, vy)
        }
        webView.postDelayed({
            if (isDestroyed) return@postDelayed
            if (!imm.isActive(webView)) {
                webView.requestFocusFromTouch()
                imm.restartInput(webView)
            }
            if (!imm.showSoftInput(webView, InputMethodManager.SHOW_IMPLICIT)) {
                @Suppress("DEPRECATION")
                imm.showSoftInput(webView, InputMethodManager.SHOW_FORCED)
            }
        }, 80L)
    }

    override fun hideSpatialFocusRing() {
        if (isDestroyed) return
        webView.evaluateJavascript("window.__streamFlowNav && window.__streamFlowNav.hideRing();", null)
    }

    override fun setWebViewVisible(visible: Boolean) {
        if (isDestroyed) return
        webView.visibility = if (visible) View.VISIBLE else View.GONE
    }

    override fun dispatchNativeTap(x: Float, y: Float) {
        if (isDestroyed) return
        webView.requestFocus()
        val downTime = SystemClock.uptimeMillis()
        val downEvent = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0)
        val upEvent = MotionEvent.obtain(downTime, downTime + 45L, MotionEvent.ACTION_UP, x, y, 0)
        try {
            webView.dispatchTouchEvent(downEvent)
            webView.dispatchTouchEvent(upEvent)
        } finally {
            downEvent.recycle()
            upEvent.recycle()
        }
    }

    override fun scrollWebViewBy(dx: Int, dy: Int) {
        if (isDestroyed) return
        webView.evaluateJavascript("window.scrollBy($dx, $dy);", null)
    }

    override fun dispatchMediaAction(action: MediaKeyAction) {
        if (isDestroyed) return
        webView.evaluateJavascript(
            "window.__streamFlowNav && window.__streamFlowNav.mediaAction('${action.jsName}');",
            null,
        )
    }

    override fun resolveActiveVideoStream(onResult: (DetectedMediaStream?) -> Unit) {
        val currentState = _state.value
        val detected = currentState.detectedMediaStream
        if (isDestroyed) {
            onResult(detected)
            return
        }
        // Inspect DOM <video> and <track> elements to capture any HTML5 sidecar subtitles too.
        val js = """
            (function(){
              var v = document.querySelector('video');
              var src = (v && (v.currentSrc || v.src)) || '';
              var tracks = [];
              var nodes = document.querySelectorAll('video track[src]');
              for (var i = 0; i < nodes.length; i++) {
                var t = nodes[i];
                if (t.src) {
                  tracks.push(t.src + '|' + (t.label || '') + '|' + (t.srclang || ''));
                }
              }
              return src + ':::' + tracks.join(';;;');
            })();
        """.trimIndent()
        webView.evaluateJavascript(js) { raw ->
            val cleaned = raw?.trim('"')?.replace("\\/", "/").orEmpty()
            val parts = cleaned.split(":::", limit = 2)
            val domVideoSrc = parts.getOrNull(0)?.takeIf { BrowserPolicy.isNavigationAllowed(it) }
            val domTracksRaw = parts.getOrNull(1).orEmpty()

            val domTracks = domTracksRaw.split(";;;").mapNotNull { entry ->
                if (entry.isBlank()) return@mapNotNull null
                val fields = entry.split("|")
                val url = fields.getOrNull(0)?.takeIf { BrowserPolicy.isNavigationAllowed(it) } ?: return@mapNotNull null
                val parsed = ExternalPlayerLauncher.detectSubtitleTrack(url)
                val label = fields.getOrNull(1)?.takeIf { it.isNotBlank() } ?: parsed?.label ?: "Subtitles"
                val lang = fields.getOrNull(2)?.takeIf { it.isNotBlank() } ?: parsed?.language
                val mime = parsed?.mimeType ?: "text/vtt"
                DetectedSubtitleTrack(url = url, label = label, language = lang, mimeType = mime)
            }

            val mergedSubs = (currentState.detectedSubtitles + domTracks).distinctBy { it.url }

            if (detected != null) {
                onResult(detected.copy(subtitleTracks = mergedSubs))
            } else if (domVideoSrc != null) {
                val cookie = runCatching { CookieManager.getInstance().getCookie(domVideoSrc) }.getOrNull()
                onResult(
                    DetectedMediaStream(
                        url = domVideoSrc,
                        refererUrl = currentState.currentUrl.takeIf { it.isNotBlank() },
                        originUrl = null,
                        cookieHeader = cookie,
                        userAgent = effectiveUserAgent,
                        subtitleTracks = mergedSubs,
                    ),
                )
            } else {
                onResult(null)
            }
        }
    }

    override fun destroy() {
        if (isDestroyed) return
        isDestroyed = true

        fullscreenController?.exitFullscreen()

        runCatching { CookieManager.getInstance().flush() }

        runCatching {
            webView.resumeTimers()
            webView.stopLoading()
            if (preferences.clearCacheOnExit) {
                webView.clearCache(true)
            }
            webView.loadUrl("about:blank")
            webView.clearHistory()
            webView.removeAllViews()
            webView.webChromeClient = null
            webView.webViewClient = WebViewClient()
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.destroy()
        }
    }
}
