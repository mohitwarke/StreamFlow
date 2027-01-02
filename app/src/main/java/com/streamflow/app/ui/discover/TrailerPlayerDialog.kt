package com.streamflow.app.ui.discover

import android.annotation.SuppressLint
import android.content.Intent
import androidx.core.net.toUri
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.streamflow.app.ui.components.UniversalActionButton
import com.streamflow.app.ui.components.UniversalIconButton
import kotlinx.coroutines.delay

@Immutable
data class TrailerLaunchRequest(
    val title: String,
    val youtubeUrl: String,
    val videoId: String,
)

/** Extracts a YouTube 11-char video ID from standard watch, short, or embed URLs. */
fun extractYoutubeVideoId(url: String?): String? {
    val clean = url?.trim().orEmpty()
    if (clean.isEmpty()) return null
    val uri = runCatching { clean.toUri() }.getOrNull() ?: return null
    val host = uri.host?.lowercase().orEmpty()
    val raw = when {
        host.endsWith("youtu.be") -> uri.lastPathSegment
        host.endsWith("youtube.com") || host.endsWith("youtube-nocookie.com") -> {
            uri.getQueryParameter("v")
                ?: uri.pathSegments.let { segs ->
                    val idx = segs.indexOfFirst { it == "embed" || it == "shorts" || it == "v" }
                    if (idx >= 0 && idx + 1 < segs.size) segs[idx + 1] else null
                }
        }
        else -> null
    }
    return raw?.takeIf { Regex("""^[A-Za-z0-9_-]{6,20}$""").matches(it) }
}

/**
 * Clean, borderless in-app YouTube official trailer player using YouTube's privacy-enhanced embed.
 * Destroys the WebView immediately on close so zero audio or RAM leaks on 2 GB TVs, and includes
 * an "Open in YouTube" fallback button for studio trailers that disable third-party embedding.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun TrailerPlayerDialog(
    request: TrailerLaunchRequest,
    isTv: Boolean,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val closeFocusRequester = remember { FocusRequester() }
    val embedUrl = remember(request.videoId) {
        "https://www.youtube-nocookie.com/embed/${request.videoId}" +
            "?autoplay=1&rel=0&modestbranding=1&playsinline=1&fs=1&enablejsapi=1"
    }
    val webView = remember(context, request.videoId) {
        WebView(context).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                mediaPlaybackRequiresUserGesture = false
                loadWithOverviewMode = true
                useWideViewPort = true
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                setSupportMultipleWindows(false)
                cacheMode = WebSettings.LOAD_DEFAULT
            }
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    req: WebResourceRequest?,
                ): Boolean {
                    val host = req?.url?.host?.lowercase().orEmpty()
                    // Keep embed/player resources inside; route external clicks safely out of the modal.
                    val allowed = host.endsWith("youtube-nocookie.com") ||
                        host.endsWith("youtube.com") ||
                        host.endsWith("googlevideo.com") ||
                        host.endsWith("ytimg.com")
                    if (!allowed && req?.url != null) {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, req.url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                        return true
                    }
                    return false
                }
            }
            loadUrl(embedUrl)
        }
    }

    DisposableEffect(webView) {
        onDispose {
            runCatching {
                webView.onPause()
                webView.stopLoading()
                webView.loadUrl("about:blank")
                webView.clearHistory()
                webView.removeAllViews()
                webView.webChromeClient = null
                webView.webViewClient = WebViewClient()
                webView.destroy()
            }
        }
    }

    LaunchedEffect(Unit) {
        repeat(4) {
            if (runCatching { closeFocusRequester.requestFocus() }.isSuccess) return@LaunchedEffect
            delay(40L)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        BackHandler(onBack = onDismiss)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            AndroidView(
                factory = { webView },
                modifier = Modifier.fillMaxSize(),
            )

            // Minimal translucent top bar (does not cover playback controls at bottom).
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent),
                        ),
                    )
                    .statusBarsPadding()
                    .padding(horizontal = if (isTv) 28.dp else 14.dp, vertical = if (isTv) 16.dp else 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                UniversalIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Close trailer",
                    onClick = onDismiss,
                    size = if (isTv) 42.dp else 38.dp,
                    iconSize = 18.dp,
                    modifier = Modifier.focusRequester(closeFocusRequester),
                )
                Text(
                    text = "${request.title} — Official Trailer",
                    color = Color.White,
                    fontSize = if (isTv) 16.sp else 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                UniversalActionButton(
                    label = "YouTube",
                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                    compact = !isTv,
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, request.youtubeUrl.toUri())
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    },
                )
            }
        }
    }
}
