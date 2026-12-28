package com.streamflow.app.ui.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamflow.app.BuildConfig
import com.streamflow.app.core.common.WebViewDiagnostics
import com.streamflow.app.data.model.BrowserPreferences
import com.streamflow.app.ui.theme.StreamFlowColors
import com.streamflow.app.ui.theme.StreamFlowType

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
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "mobile-settings-header") {
            Text(
                text = "Settings",
                style = StreamFlowType.screenTitleMobile,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }

        item(key = "sec-updates") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MobileSettingsHeader("App Updates")
                MobileSettingsGroup {
                    MobileSettingsActionRow(
                        title = if (hasUpdateAvailable) "Update Available" else "Check for Updates",
                        subtitle = if (hasUpdateAvailable) {
                            "A new version is ready to download inside StreamFlow"
                        } else {
                            "Current version: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})"
                        },
                        trailingText = when {
                            isCheckingUpdate -> "Checking…"
                            hasUpdateAvailable -> "Install"
                            else -> "Check Now"
                        },
                        onClick = onCheckForUpdate,
                    )
                }
            }
        }

        item(key = "sec-websites") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MobileSettingsHeader("Websites")
                MobileSettingsGroup {
                    MobileSettingsActionRow(
                        title = "Manage Websites",
                        subtitle = "$websiteCount saved website(s)",
                        trailingText = "Open",
                        onClick = onManageWebsites,
                    )
                    MobileSettingsDivider()
                    MobileSettingsActionRow(
                        title = "Add Custom Website",
                        subtitle = "Register an HTTP or HTTPS streaming URL",
                        trailingText = "+ Add",
                        onClick = onAddWebsite,
                    )
                }
            }
        }

        item(key = "sec-browser") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MobileSettingsHeader("Appearance & Browser Preferences")
                MobileSettingsGroup {
                    MobileSettingsActionRow(
                        title = "App Theme",
                        subtitle = preferences.themeMode.description,
                        trailingText = preferences.themeMode.label,
                        onClick = onToggleThemeMode,
                    )
                    MobileSettingsDivider()
                    MobileSettingsActionRow(
                        title = "User-Agent Mode",
                        subtitle = preferences.userAgentMode.description,
                        trailingText = preferences.userAgentMode.label,
                        onClick = onToggleUserAgent,
                    )
                    MobileSettingsDivider()
                    MobileSettingsSwitchRow(
                        title = "Block Pop-ups & External Redirects",
                        subtitle = "Blocks window.open pop-ups and intent:// redirects",
                        checked = preferences.blockPopups,
                        onCheckedChange = { onToggleBlockPopups() },
                    )
                    MobileSettingsDivider()
                    MobileSettingsSwitchRow(
                        title = "Clear Cache on Browser Exit",
                        subtitle = "Frees temporary web cache when returning to Home",
                        checked = preferences.clearCacheOnExit,
                        onCheckedChange = { onToggleClearCacheOnExit() },
                    )
                    MobileSettingsDivider()
                    MobileSettingsSwitchRow(
                        title = "Low Render Mode (Lighter Pages)",
                        subtitle = "Blocks third-party image bloat and disables heavy page effects for faster browsing",
                        checked = preferences.lowRenderMode,
                        onCheckedChange = { onToggleLowRenderMode() },
                    )
                }
            }
        }

        item(key = "sec-player") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MobileSettingsHeader("Native Player & Subtitles")
                MobileSettingsGroup {
                    MobileSettingsSwitchRow(
                        title = "Auto-Open Native ExoPlayer",
                        subtitle = "Automatically switches to smooth hardware ExoPlayer when a movie stream starts",
                        checked = preferences.autoLaunchNativePlayer,
                        onCheckedChange = { onToggleAutoLaunchPlayer() },
                    )
                    MobileSettingsDivider()
                    MobileSettingsActionRow(
                        title = "Default Video Quality",
                        subtitle = "Maximum automatic resolution cap for Media3 ExoPlayer",
                        trailingText = preferences.defaultVideoQuality.label,
                        onClick = onCycleDefaultQuality,
                    )
                    MobileSettingsDivider()
                    MobileSettingsActionRow(
                        title = "Preferred Audio Language",
                        subtitle = "Auto-selects matching audio track when available",
                        trailingText = preferences.preferredAudioLanguage.label,
                        onClick = onCyclePreferredAudio,
                    )
                    MobileSettingsDivider()
                    MobileSettingsActionRow(
                        title = "Preferred Subtitle Language",
                        subtitle = "Auto-enables matching captions when available",
                        trailingText = preferences.preferredSubtitleLanguage.label,
                        onClick = onCyclePreferredSubtitle,
                    )
                    MobileSettingsDivider()
                    MobileSettingsActionRow(
                        title = "Subtitle Text Size",
                        subtitle = "Caption text scaling inside the native player",
                        trailingText = preferences.subtitleTextScale.label,
                        onClick = onCycleSubtitleScale,
                    )
                    MobileSettingsDivider()
                    MobileSettingsActionRow(
                        title = "Subtitle Appearance",
                        subtitle = "Color & contrast style for embedded captions",
                        trailingText = preferences.subtitleStylePreset.label,
                        onClick = onCycleSubtitleStyle,
                    )
                }
            }
        }

        item(key = "sec-privacy") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MobileSettingsHeader("Privacy & Storage")
                MobileSettingsGroup {
                    MobileSettingsActionRow(
                        title = "Clear Browsing History",
                        subtitle = "$historyCount history item(s) stored locally",
                        trailingText = "Clear",
                        isDanger = true,
                        onClick = onRequestClearHistory,
                    )
                    MobileSettingsDivider()
                    MobileSettingsActionRow(
                        title = "Clear Browser & Favicon Cache",
                        subtitle = "Removes cached favicons and temporary files",
                        trailingText = "Clear",
                        isDanger = true,
                        onClick = onRequestClearCache,
                    )
                    MobileSettingsDivider()
                    MobileSettingsActionRow(
                        title = "Clear Website Data & Cookies",
                        subtitle = "Signs you out of websites and removes saved cookies",
                        trailingText = "Clear",
                        isDanger = true,
                        onClick = onRequestClearCookies,
                    )
                }
            }
        }

        item(key = "sec-about") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MobileSettingsHeader("About StreamFlow")
                val webViewInfo = remember { WebViewDiagnostics.inspect() }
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
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "StreamFlow — Universal Streaming Website Browser",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Version ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE}) • Smartphone Mode",
                        color = Color.White.copy(alpha = 0.55f),
                        fontSize = 12.sp,
                    )
                    Text(
                        text = "System WebView: ${webViewInfo.summary}",
                        color = if (webViewInfo.isOutdatedForModernSpas) StreamFlowColors.Danger else Color.White.copy(alpha = 0.55f),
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
        color = Color.White.copy(alpha = 0.48f),
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.7.sp,
        modifier = Modifier.padding(top = 10.dp, start = 4.dp),
    )
}

@Composable
private fun MobileSettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.065f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape),
        content = content,
    )
}

@Composable
private fun MobileSettingsDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp)
            .height(1.dp)
            .background(Color.White.copy(alpha = 0.07f)),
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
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
                color = if (isDanger) StreamFlowColors.Danger else Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = Color.White.copy(alpha = 0.48f),
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = trailingText,
            color = if (isDanger) StreamFlowColors.Danger else Color.White.copy(alpha = 0.58f),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun MobileSettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 9.dp),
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
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = Color.White.copy(alpha = 0.48f),
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Color(0xFF30D158),
                uncheckedThumbColor = Color.White.copy(alpha = 0.8f),
                uncheckedTrackColor = Color.White.copy(alpha = 0.16f),
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}
