package com.streamflow.app.ui.mobile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamflow.app.BuildConfig
import com.streamflow.app.core.common.WebViewDiagnostics
import com.streamflow.app.data.model.BrowserPreferences
import com.streamflow.app.ui.theme.StreamFlowColors

@Composable
fun MobileSettingsScreen(
    preferences: BrowserPreferences,
    websiteCount: Int,
    historyCount: Int,
    onManageWebsites: () -> Unit,
    onAddWebsite: () -> Unit,
    onToggleUserAgent: () -> Unit,
    onToggleBlockPopups: () -> Unit,
    onToggleClearCacheOnExit: () -> Unit,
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
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "mobile-settings-header") {
            Text(
                text = "Settings",
                color = StreamFlowColors.OnBackground,
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }

        item(key = "sec-websites") { MobileSettingsHeader("Websites") }
        item(key = "row-manage") {
            MobileSettingsActionRow(
                title = "Manage Websites",
                subtitle = "$websiteCount saved website(s)",
                trailingText = "Open",
                onClick = onManageWebsites,
            )
        }
        item(key = "row-add") {
            MobileSettingsActionRow(
                title = "Add Custom Website",
                subtitle = "Register an HTTP or HTTPS streaming URL",
                trailingText = "+ Add",
                onClick = onAddWebsite,
            )
        }
        item(key = "row-tmdb-key") {
            MobileSettingsActionRow(
                title = "TMDB Discover API Key",
                subtitle = "Stored locally only — powers 60 FPS native Movies, TV Shows & Search",
                trailingText = if (preferences.hasTmdbApiKey) "Connected" else "Set Key",
                onClick = onConfigureTmdbKey,
            )
        }

        item(key = "sec-browser") { MobileSettingsHeader("Appearance & Browser Preferences") }
        item(key = "row-theme") {
            MobileSettingsActionRow(
                title = "App Theme",
                subtitle = preferences.themeMode.description,
                trailingText = preferences.themeMode.label,
                onClick = onToggleThemeMode,
            )
        }
        item(key = "row-ua") {
            MobileSettingsActionRow(
                title = "User-Agent Mode",
                subtitle = preferences.userAgentMode.description,
                trailingText = preferences.userAgentMode.label,
                onClick = onToggleUserAgent,
            )
        }
        item(key = "row-popups") {
            MobileSettingsSwitchRow(
                title = "Block Pop-ups & External Redirects",
                subtitle = "Blocks window.open pop-ups and intent:// redirects",
                checked = preferences.blockPopups,
                onCheckedChange = { onToggleBlockPopups() },
            )
        }
        item(key = "row-cache-exit") {
            MobileSettingsSwitchRow(
                title = "Clear Cache on Browser Exit",
                subtitle = "Frees temporary web cache when returning to Home",
                checked = preferences.clearCacheOnExit,
                onCheckedChange = { onToggleClearCacheOnExit() },
            )
        }
        item(key = "row-low-render") {
            MobileSettingsSwitchRow(
                title = "Low Render Mode (Lighter Pages)",
                subtitle = "Blocks third-party image bloat and disables heavy page effects for faster browsing",
                checked = preferences.lowRenderMode,
                onCheckedChange = { onToggleLowRenderMode() },
            )
        }

        item(key = "sec-player") { MobileSettingsHeader("Native Player & Subtitles") }
        item(key = "row-auto-launch-player") {
            MobileSettingsSwitchRow(
                title = "Auto-Open Native ExoPlayer",
                subtitle = "Automatically switches to smooth hardware ExoPlayer when a movie stream starts",
                checked = preferences.autoLaunchNativePlayer,
                onCheckedChange = { onToggleAutoLaunchPlayer() },
            )
        }
        item(key = "row-default-quality") {
            MobileSettingsActionRow(
                title = "Default Video Quality",
                subtitle = "Maximum automatic resolution cap for Media3 ExoPlayer",
                trailingText = preferences.defaultVideoQuality.label,
                onClick = onCycleDefaultQuality,
            )
        }
        item(key = "row-pref-audio") {
            MobileSettingsActionRow(
                title = "Preferred Audio Language",
                subtitle = "Auto-selects matching audio track when available",
                trailingText = preferences.preferredAudioLanguage.label,
                onClick = onCyclePreferredAudio,
            )
        }
        item(key = "row-pref-sub") {
            MobileSettingsActionRow(
                title = "Preferred Subtitle Language",
                subtitle = "Auto-enables matching captions when available",
                trailingText = preferences.preferredSubtitleLanguage.label,
                onClick = onCyclePreferredSubtitle,
            )
        }
        item(key = "row-sub-scale") {
            MobileSettingsActionRow(
                title = "Subtitle Text Size",
                subtitle = "Caption text scaling inside the native player",
                trailingText = preferences.subtitleTextScale.label,
                onClick = onCycleSubtitleScale,
            )
        }
        item(key = "row-sub-style") {
            MobileSettingsActionRow(
                title = "Subtitle Appearance",
                subtitle = "Color & contrast style for embedded captions",
                trailingText = preferences.subtitleStylePreset.label,
                onClick = onCycleSubtitleStyle,
            )
        }

        item(key = "sec-privacy") { MobileSettingsHeader("Privacy & Storage") }
        item(key = "row-clear-history") {
            MobileSettingsActionRow(
                title = "Clear Browsing History",
                subtitle = "$historyCount history item(s) stored locally",
                trailingText = "Clear",
                isDanger = true,
                onClick = onRequestClearHistory,
            )
        }
        item(key = "row-clear-cache") {
            MobileSettingsActionRow(
                title = "Clear Browser & Favicon Cache",
                subtitle = "Removes cached favicons and temporary files",
                trailingText = "Clear",
                isDanger = true,
                onClick = onRequestClearCache,
            )
        }
        item(key = "row-clear-cookies") {
            MobileSettingsActionRow(
                title = "Clear Website Data & Cookies",
                subtitle = "Signs you out of websites and removes saved cookies",
                trailingText = "Clear",
                isDanger = true,
                onClick = onRequestClearCookies,
            )
        }

        item(key = "sec-about") { MobileSettingsHeader("About StreamFlow") }
        item(key = "row-about") {
            val webViewInfo = remember { WebViewDiagnostics.inspect() }
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = StreamFlowColors.Surface),
                border = BorderStroke(1.dp, StreamFlowColors.CardBorder),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "StreamFlow — Universal Streaming Website Browser",
                        color = StreamFlowColors.OnBackground,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Version ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE}) • Smartphone Mode",
                        color = StreamFlowColors.Muted,
                        fontSize = 13.sp,
                    )
                    Text(
                        text = "System WebView: ${webViewInfo.summary}",
                        color = if (webViewInfo.isOutdatedForModernSpas) StreamFlowColors.Danger else StreamFlowColors.Muted,
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun MobileSettingsHeader(title: String) {
    Text(
        text = title,
        color = StreamFlowColors.Primary,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun MobileSettingsActionRow(
    title: String,
    subtitle: String,
    trailingText: String,
    onClick: () -> Unit,
    isDanger: Boolean = false,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = StreamFlowColors.Surface),
        border = BorderStroke(1.dp, StreamFlowColors.CardBorder),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    color = if (isDanger) StreamFlowColors.Danger else StreamFlowColors.OnBackground,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = subtitle,
                    color = StreamFlowColors.Muted,
                    fontSize = 12.sp,
                )
            }
            Text(
                text = trailingText,
                color = if (isDanger) StreamFlowColors.Danger else StreamFlowColors.Primary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun MobileSettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = StreamFlowColors.Surface),
        border = BorderStroke(1.dp, StreamFlowColors.CardBorder),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    color = StreamFlowColors.OnBackground,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = subtitle,
                    color = StreamFlowColors.Muted,
                    fontSize = 12.sp,
                )
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}
