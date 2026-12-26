package com.streamflow.app.ui.tv

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.streamflow.app.BuildConfig
import com.streamflow.app.core.common.DevicePerformanceDetector
import com.streamflow.app.core.common.WebViewDiagnostics
import com.streamflow.app.data.model.BrowserPreferences
import com.streamflow.app.ui.theme.StreamFlowColors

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
    onConfigureTmdbKey: () -> Unit,
    onRequestClearHistory: () -> Unit,
    onRequestClearCache: () -> Unit,
    onRequestClearCookies: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "settings-header") {
            Column(
                modifier = Modifier.padding(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Settings",
                    color = StreamFlowColors.OnBackground,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Manage websites, browser behavior, and local storage",
                    color = StreamFlowColors.Muted,
                    fontSize = 15.sp,
                )
            }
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
        item(key = "setting-tmdb-key") {
            TvSettingsRow(
                title = "TMDB Discover API Key",
                subtitle = "Stored locally only — powers 60 FPS native Trending, Movies, TV Shows & Search",
                badgeText = if (preferences.hasTmdbApiKey) "Connected" else "Set Key",
                isActiveBadge = preferences.hasTmdbApiKey,
                onClick = onConfigureTmdbKey,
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
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(StreamFlowColors.Surface)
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
        color = StreamFlowColors.Primary,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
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
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(shape = RoundedCornerShape(12.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = StreamFlowColors.Surface,
            focusedContainerColor = StreamFlowColors.SurfaceVariant,
            contentColor = StreamFlowColors.OnSurface,
            focusedContentColor = StreamFlowColors.OnBackground,
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, StreamFlowColors.CardBorder),
                shape = RoundedCornerShape(12.dp),
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, StreamFlowColors.FocusBorder),
                shape = RoundedCornerShape(12.dp),
            ),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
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
                    color = if (isDanger) StreamFlowColors.Danger else StreamFlowColors.OnBackground,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = subtitle,
                    color = StreamFlowColors.Muted,
                    fontSize = 13.sp,
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        when {
                            isDanger -> StreamFlowColors.DangerSurface
                            isActiveBadge -> StreamFlowColors.Primary.copy(alpha = 0.2f)
                            else -> StreamFlowColors.Background
                        },
                    )
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = badgeText,
                    color = when {
                        isDanger -> StreamFlowColors.Danger
                        isActiveBadge -> StreamFlowColors.Primary
                        else -> StreamFlowColors.OnSurface
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
