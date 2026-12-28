package com.streamflow.app.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.streamflow.app.BuildConfig
import com.streamflow.app.core.common.DevicePerformanceDetector
import com.streamflow.app.core.common.WebViewDiagnostics
import com.streamflow.app.data.model.BrowserPreferences
import com.streamflow.app.ui.components.tvClickable
import com.streamflow.app.ui.components.tvFocusEffect
import com.streamflow.app.ui.theme.StreamFlowColors
import com.streamflow.app.ui.theme.StreamFlowType

@Composable
fun TvSettingsScreen(
    preferences: BrowserPreferences,
    websiteCount: Int,
    historyCount: Int,
    onManageWebsites: () -> Unit,
    onAddWebsite: () -> Unit,
    onToggleUserAgent: () -> Unit,
    onToggleBlockPopups: () -> Unit,
    onToggleClearCacheOnExit: () -> Unit,
    onToggleTvPerformanceMode: () -> Unit,
    onToggleLowRenderMode: () -> Unit,
    onToggleThemeMode: () -> Unit,
    onCycleDefaultQuality: () -> Unit,
    onCyclePreferredAudio: () -> Unit,
    onCyclePreferredSubtitle: () -> Unit,
    onCycleSubtitleScale: () -> Unit,
    onCycleSubtitleStyle: () -> Unit,
    onToggleAutoLaunchPlayer: () -> Unit,
    onRequestClearHistory: () -> Unit,
    onRequestClearCache: () -> Unit,
    onRequestClearCookies: () -> Unit,
    modifier: Modifier = Modifier,
    isCheckingUpdate: Boolean = false,
    hasUpdateAvailable: Boolean = false,
    onCheckForUpdate: () -> Unit = {},
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "settings-header") {
            Column(
                modifier = Modifier.padding(bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Settings",
                    style = StreamFlowType.screenTitle,
                )
                Text(
                    text = "Manage websites, browser behavior, and local storage",
                    color = StreamFlowColors.Muted,
                    style = StreamFlowType.meta,
                )
            }
        }

        item(key = "section-updates") {
            SettingsSectionHeader("App Updates")
        }
        item(key = "setting-check-update") {
            TvSettingsRow(
                title = if (hasUpdateAvailable) "Update Available" else "Check for Updates",
                subtitle = if (hasUpdateAvailable) {
                    "A new version is ready to download inside StreamFlow"
                } else {
                    "Current version: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE}) — checks GitHub Releases"
                },
                badgeText = when {
                    isCheckingUpdate -> "Checking…"
                    hasUpdateAvailable -> "Install"
                    else -> "Check Now"
                },
                isActiveBadge = true,
                onClick = onCheckForUpdate,
            )
        }

        item(key = "section-websites") {
            SettingsSectionHeader("Websites")
        }
        item(key = "setting-manage-websites") {
            TvSettingsRow(
                title = "Manage Websites",
                subtitle = "$websiteCount saved website(s) in your library",
                badgeText = "Open",
                onClick = onManageWebsites,
            )
        }
        item(key = "setting-add-website") {
            TvSettingsRow(
                title = "Add Custom Website",
                subtitle = "Register a new HTTP or HTTPS streaming URL",
                badgeText = "+ Add",
                onClick = onAddWebsite,
            )
        }
        item(key = "section-browser") {
            SettingsSectionHeader("Appearance & Browser Preferences")
        }
        item(key = "setting-theme") {
            TvSettingsRow(
                title = "App Theme",
                subtitle = preferences.themeMode.description,
                badgeText = preferences.themeMode.label,
                isActiveBadge = true,
                onClick = onToggleThemeMode,
            )
        }
        item(key = "setting-user-agent") {
            TvSettingsRow(
                title = "User-Agent Mode",
                subtitle = preferences.userAgentMode.description,
                badgeText = preferences.userAgentMode.label,
                onClick = onToggleUserAgent,
            )
        }
        item(key = "setting-popups") {
            TvSettingsRow(
                title = "Block Pop-ups & External Redirects",
                subtitle = "Blocks window.open pop-ups and untrusted intent:// redirects",
                badgeText = if (preferences.blockPopups) "ON" else "OFF",
                isActiveBadge = preferences.blockPopups,
                onClick = onToggleBlockPopups,
            )
        }
        item(key = "setting-tv-perf") {
            TvSettingsRow(
                title = "TV Performance Mode (Low-RAM / Mali GPU)",
                subtitle = "Disables heavy CSS blur/backdrop effects for smoother browsing & playback on 2 GB RAM TVs",
                badgeText = if (preferences.tvPerformanceMode) "ON" else "OFF",
                isActiveBadge = preferences.tvPerformanceMode,
                onClick = onToggleTvPerformanceMode,
            )
        }
        item(key = "setting-low-render") {
            TvSettingsRow(
                title = "Low Render Mode (Lighter Pages)",
                subtitle = "Blocks third-party image bloat and disables heavy page effects for faster browsing on low-RAM TVs",
                badgeText = if (preferences.lowRenderMode) "ON" else "OFF",
                isActiveBadge = preferences.lowRenderMode,
                onClick = onToggleLowRenderMode,
            )
        }
        item(key = "setting-cache-exit") {
            TvSettingsRow(
                title = "Clear Cache on Browser Exit",
                subtitle = "Frees temporary web cache when leaving the browser (recommended for 2 GB RAM TVs)",
                badgeText = if (preferences.clearCacheOnExit) "ON" else "OFF",
                isActiveBadge = preferences.clearCacheOnExit,
                onClick = onToggleClearCacheOnExit,
            )
        }

        item(key = "section-player") {
            SettingsSectionHeader("Native Player & Subtitles")
        }
        item(key = "setting-auto-launch-player") {
            TvSettingsRow(
                title = "Auto-Open Native ExoPlayer",
                subtitle = "Automatically switches from WebView into smooth hardware ExoPlayer as soon as a movie stream starts",
                badgeText = if (preferences.autoLaunchNativePlayer) "ON" else "OFF",
                isActiveBadge = preferences.autoLaunchNativePlayer,
                onClick = onToggleAutoLaunchPlayer,
            )
        }
        item(key = "setting-default-quality") {
            TvSettingsRow(
                title = "Default Video Quality",
                subtitle = "Maximum automatic quality cap for Media3 ExoPlayer (720p recommended on slow Wi-Fi)",
                badgeText = preferences.defaultVideoQuality.label,
                isActiveBadge = true,
                onClick = onCycleDefaultQuality,
            )
        }
        item(key = "setting-preferred-audio") {
            TvSettingsRow(
                title = "Preferred Audio Language",
                subtitle = "Automatically selects matching audio track when available in the stream",
                badgeText = preferences.preferredAudioLanguage.label,
                onClick = onCyclePreferredAudio,
            )
        }
        item(key = "setting-preferred-subtitle") {
            TvSettingsRow(
                title = "Preferred Subtitle Language",
                subtitle = "Automatically enables matching captions when available in the stream",
                badgeText = preferences.preferredSubtitleLanguage.label,
                onClick = onCyclePreferredSubtitle,
            )
        }
        item(key = "setting-subtitle-scale") {
            TvSettingsRow(
                title = "Subtitle Text Size",
                subtitle = "Adjusts caption readability from couch distance",
                badgeText = preferences.subtitleTextScale.label,
                onClick = onCycleSubtitleScale,
            )
        }
        item(key = "setting-subtitle-style") {
            TvSettingsRow(
                title = "Subtitle Appearance",
                subtitle = "Color and background contrast for embedded captions",
                badgeText = preferences.subtitleStylePreset.label,
                onClick = onCycleSubtitleStyle,
            )
        }

        item(key = "section-privacy") {
            SettingsSectionHeader("Privacy & Storage")
        }
        item(key = "setting-clear-history") {
            TvSettingsRow(
                title = "Clear Browsing History",
                subtitle = "$historyCount history item(s) recorded locally",
                badgeText = "Clear",
                isDanger = true,
                onClick = onRequestClearHistory,
            )
        }
        item(key = "setting-clear-cache") {
            TvSettingsRow(
                title = "Clear Browser & Favicon Cache",
                subtitle = "Removes cached favicons and temporary web files",
                badgeText = "Clear",
                isDanger = true,
                onClick = onRequestClearCache,
            )
        }
        item(key = "setting-clear-cookies") {
            TvSettingsRow(
                title = "Clear Website Data & Cookies",
                subtitle = "Signs you out of websites and removes saved site cookies",
                badgeText = "Clear",
                isDanger = true,
                onClick = onRequestClearCookies,
            )
        }

        item(key = "section-about") {
            SettingsSectionHeader("About StreamFlow")
        }
        item(key = "setting-about-card") {
            val context = LocalContext.current
            val webViewInfo = remember { WebViewDiagnostics.inspect() }
            val perfProfile = remember(context) { DevicePerformanceDetector.detect(context) }
            val aboutShape = RoundedCornerShape(18.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(aboutShape)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.09f), Color.White.copy(alpha = 0.04f)),
                        ),
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.08f), aboutShape)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "StreamFlow — Universal Streaming Website Browser",
                    color = StreamFlowColors.OnBackground,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Version ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE}) • Android TV Mode",
                    color = StreamFlowColors.Muted,
                    fontSize = 14.sp,
                )
                Text(
                    text = "Performance Profile: ${perfProfile.tier.label} (~${perfProfile.totalRamMb} MB RAM)",
                    color = StreamFlowColors.Muted,
                    fontSize = 13.sp,
                )
                Text(
                    text = "System WebView: ${webViewInfo.summary}",
                    color = if (webViewInfo.isOutdatedForModernSpas) StreamFlowColors.Danger else StreamFlowColors.Muted,
                    fontSize = 13.sp,
                )
                if (webViewInfo.isOutdatedForModernSpas) {
                    Text(
                        text = "Tip: Update Android System WebView on this TV for best compatibility with modern streaming sites.",
                        color = StreamFlowColors.Danger,
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        color = Color.White.copy(alpha = 0.48f),
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(top = 14.dp, bottom = 0.dp, start = 4.dp),
    )
}

@Composable
private fun TvSettingsRow(
    title: String,
    subtitle: String,
    badgeText: String,
    onClick: () -> Unit,
    isActiveBadge: Boolean = false,
    isDanger: Boolean = false,
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    val focusedDanger = isFocused && isDanger
    val containerColor = when {
        focusedDanger -> StreamFlowColors.Danger
        isFocused -> Color(0xFFF2F2F7)
        else -> Color.White.copy(alpha = 0.065f)
    }
    val titleColor = when {
        focusedDanger -> Color.White
        isFocused -> Color.Black
        isDanger -> StreamFlowColors.Danger
        else -> Color.White
    }
    val subtitleColor = when {
        focusedDanger -> Color.White.copy(alpha = 0.82f)
        isFocused -> Color.Black.copy(alpha = 0.58f)
        else -> StreamFlowColors.Muted
    }
    val badgeBg = when {
        isFocused -> Color.Black.copy(alpha = 0.08f)
        isDanger -> StreamFlowColors.Danger.copy(alpha = 0.18f)
        isActiveBadge -> Color.White.copy(alpha = 0.16f)
        else -> Color.White.copy(alpha = 0.08f)
    }
    val badgeColor = when {
        focusedDanger -> Color.White
        isFocused -> Color.Black
        isDanger -> StreamFlowColors.Danger
        else -> Color.White.copy(alpha = 0.82f)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = isFocused,
                cornerRadius = 16.dp,
                focusedScale = 1.015f,
                ringWidth = 0.dp,
            )
            .clip(shape)
            .background(containerColor)
            .border(1.dp, Color.White.copy(alpha = if (isFocused) 0.5f else 0.07f), shape)
            .tvClickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 15.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                color = titleColor,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = subtitleColor,
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(badgeBg)
                .padding(horizontal = 13.dp, vertical = 6.dp),
        ) {
            Text(
                text = badgeText,
                color = badgeColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}
