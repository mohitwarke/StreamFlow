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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.streamflow.app.core.common.AppUpdateDownloadState
import com.streamflow.app.core.common.WebViewDiagnostics
import com.streamflow.app.data.model.BrowserPreferences
import com.streamflow.app.ui.components.pressFeedback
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
    onToggleScreenTransitions: () -> Unit,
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
    onOpenHistory: (() -> Unit)? = null,
    isCheckingUpdate: Boolean = false,
    hasUpdateAvailable: Boolean = false,
    updateDownloadState: AppUpdateDownloadState = AppUpdateDownloadState.Idle,
    onCheckForUpdate: () -> Unit = {},
    onExportBackup: suspend () -> Result<String> = {
        Result.failure(IllegalStateException("Backup is unavailable"))
    },
    onImportBackup: (String) -> Unit = {},
    onShowStatus: (String) -> Unit = {},
    traktState: com.streamflow.app.feature.home.TraktUiState =
        com.streamflow.app.feature.home.TraktUiState(),
    onConnectTrakt: (String, String) -> Unit = { _, _ -> },
    onCancelTraktConnect: () -> Unit = {},
    onDisconnectTrakt: () -> Unit = {},
) {
    val backupActions = com.streamflow.app.ui.components.rememberBackupFileActions(
        onExportBackup = onExportBackup,
        onImportBackup = onImportBackup,
        onStatusMessage = onShowStatus,
    )
    var showTraktDialog by remember { mutableStateOf(false) }
    val updateReady = updateDownloadState is AppUpdateDownloadState.ReadyToInstall
    val updateDownloading = updateDownloadState as? AppUpdateDownloadState.Downloading
    val updateDownloadPercent = updateDownloading?.progress?.let { "${(it * 100f).toInt()}%" }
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
                        title = when {
                            updateReady -> "Update Ready to Install"
                            updateDownloading != null -> "Downloading Update"
                            hasUpdateAvailable -> "Update Available"
                            else -> "Check for Updates"
                        },
                        subtitle = when {
                            updateReady -> "Downloaded and verified — tap to install now or choose Later"
                            updateDownloading != null -> "Downloading in the background — tap to view progress"
                            hasUpdateAvailable -> "A new version is ready to download inside StreamFlow"
                            else -> "Current version: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})"
                        },
                        trailingText = when {
                            updateReady -> "Install"
                            updateDownloading != null -> updateDownloadPercent?.let { "Downloading $it" } ?: "Downloading"
                            isCheckingUpdate -> "Checking…"
                            hasUpdateAvailable -> "Update"
                            else -> "Check Now"
                        },
                        showNotificationDot = updateReady || updateDownloading != null || hasUpdateAvailable,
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
                        title = "Background Color",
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
                    MobileSettingsDivider()
                    MobileSettingsSwitchRow(
                        title = "Screen Transitions",
                        subtitle = "Smooth fade between screens. Turn off for instant switching.",
                        checked = preferences.screenTransitions,
                        onCheckedChange = { onToggleScreenTransitions() },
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

        item(key = "sec-integrations") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MobileSettingsHeader("Integrations")
                MobileSettingsGroup {
                    MobileSettingsActionRow(
                        title = "Trakt",
                        subtitle = when {
                            preferences.traktConnected && preferences.traktUsername != null ->
                                "Connected as ${preferences.traktUsername} • Scrobbles native player progress"
                            preferences.traktConnected ->
                                "Connected • Scrobbles native player progress"
                            else ->
                                "Connect Trakt to scrobble movies and episodes from the native player"
                        },
                        trailingText = when {
                            traktState.isPolling -> "Waiting…"
                            preferences.traktConnected -> "Connected"
                            else -> "Connect"
                        },
                        onClick = { showTraktDialog = true },
                    )
                }
            }
        }

        item(key = "sec-backup") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MobileSettingsHeader("Backup & Restore")
                MobileSettingsGroup {
                    MobileSettingsActionRow(
                        title = "Export Backup",
                        subtitle = "Save sites, watchlist, sources, progress and preferences as JSON (no secrets)",
                        trailingText = "Export",
                        onClick = { backupActions.onExport() },
                    )
                    MobileSettingsDivider()
                    MobileSettingsActionRow(
                        title = "Restore Backup",
                        subtitle = "Import a StreamFlow backup JSON file into this device",
                        trailingText = "Restore",
                        onClick = { backupActions.onImport() },
                    )
                }
            }
        }

        item(key = "sec-privacy") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                MobileSettingsHeader("Privacy & Storage")
                MobileSettingsGroup {
                    if (onOpenHistory != null) {
                        MobileSettingsActionRow(
                            title = "Browsing History",
                            subtitle = "View or reopen $historyCount recently visited page(s)",
                            trailingText = "Open",
                            onClick = onOpenHistory,
                        )
                        MobileSettingsDivider()
                    }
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

    if (showTraktDialog) {
        com.streamflow.app.ui.components.TraktConnectionDialog(
            preferences = preferences,
            traktState = traktState,
            onConnect = { id, secret -> onConnectTrakt(id, secret) },
            onCancelConnect = {
                onCancelTraktConnect()
                showTraktDialog = false
            },
            onDisconnect = {
                onDisconnectTrakt()
                showTraktDialog = false
            },
            onDismiss = { showTraktDialog = false },
        )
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
            .background(Color(0xFF0E0E12).copy(alpha = 0.82f))
            .border(1.dp, Color.White.copy(alpha = 0.12f), shape),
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
    showNotificationDot: Boolean = false,
) {
    val interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressFeedback(interactionSource = interactionSource, pressedScale = 0.985f)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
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
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (showNotificationDot) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(StreamFlowColors.Primary),
                )
            }
            Text(
                text = trailingText,
                color = if (isDanger) StreamFlowColors.Danger else Color.White.copy(alpha = 0.64f),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 152.dp),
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
    val interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressFeedback(interactionSource = interactionSource, pressedScale = 0.985f)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = { onCheckedChange(!checked) },
            )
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
