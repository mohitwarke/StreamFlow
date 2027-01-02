package com.streamflow.app.ui.tv

import android.view.KeyEvent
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.streamflow.app.BuildConfig
import com.streamflow.app.core.common.AppUpdateDownloadState
import com.streamflow.app.core.common.DevicePerformanceDetector
import com.streamflow.app.core.common.WebViewDiagnostics
import com.streamflow.app.data.model.BrowserPreferences
import com.streamflow.app.data.model.DefaultVideoQuality
import com.streamflow.app.ui.components.tvClickable
import com.streamflow.app.ui.components.tvFocusEffect
import com.streamflow.app.ui.discover.stepCarouselFocus
import com.streamflow.app.ui.theme.StreamFlowColors
import com.streamflow.app.ui.theme.StreamFlowType

private enum class TvSettingsCategory(val label: String) {
    PERFORMANCE("Performance"),
    PLAYER("Player"),
    GENERAL("General"),
    WEBSITES("Websites"),
    INTEGRATIONS("Integrations"),
    PRIVACY("Privacy"),
    UPDATES("Updates"),
}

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
    onToggleScreenTransitions: () -> Unit,
    onCyclePerformanceProfile: () -> Unit = {},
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
    var selectedCategoryName by rememberSaveable { mutableStateOf(TvSettingsCategory.PERFORMANCE.name) }
    val selectedCategory = TvSettingsCategory.entries.find { it.name == selectedCategoryName }
        ?: TvSettingsCategory.PERFORMANCE

    val updateReady = updateDownloadState is AppUpdateDownloadState.ReadyToInstall
    val updateDownloading = updateDownloadState as? AppUpdateDownloadState.Downloading
    val updateDownloadPercent = updateDownloading?.progress?.let { "${(it * 100f).toInt()}%" }
    val hasUpdateBadge = updateReady || updateDownloading != null || hasUpdateAvailable

    val tabListState = rememberLazyListState()
    val tabScope = rememberCoroutineScope()
    val tabRequesters = remember { List(TvSettingsCategory.entries.size) { FocusRequester() } }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "settings-header") {
            Column(
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Settings",
                    style = StreamFlowType.screenTitle,
                )
                Text(
                    text = "Choose a category to adjust performance, playback, websites, or storage",
                    color = StreamFlowColors.Muted,
                    style = StreamFlowType.meta,
                )
            }
        }

        item(key = "settings-category-tabs") {
            LazyRow(
                state = tabListState,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                itemsIndexed(
                    items = TvSettingsCategory.entries,
                    key = { _, it -> it.name },
                ) { idx, category ->
                    SettingsCategoryTab(
                        label = category.label,
                        selected = selectedCategory == category,
                        showDot = hasUpdateBadge && category == TvSettingsCategory.UPDATES,
                        onClick = { selectedCategoryName = category.name },
                        modifier = Modifier
                            .focusRequester(tabRequesters[idx])
                            .onPreviewKeyEvent { ev ->
                                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (ev.nativeKeyEvent.keyCode) {
                                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                                        if (idx > 0) {
                                            stepCarouselFocus(tabScope, tabListState, idx - 1) { tabRequesters[it] }
                                            true
                                        } else {
                                            false
                                        }
                                    }
                                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                        if (idx < TvSettingsCategory.entries.lastIndex) {
                                            stepCarouselFocus(tabScope, tabListState, idx + 1) { tabRequesters[it] }
                                        }
                                        true
                                    }
                                    else -> false
                                }
                            },
                    )
                }
            }
        }

        when (selectedCategory) {
            TvSettingsCategory.PERFORMANCE -> {
                item(key = "section-performance") { SettingsSectionHeader("Performance & Quality") }
                item(key = "setting-perf-profile") {
                    val isSmoothness = preferences.tvPerformanceMode && preferences.lowRenderMode &&
                        preferences.clearCacheOnExit &&
                        preferences.defaultVideoQuality == DefaultVideoQuality.Q_720P
                    val isQuality = !preferences.tvPerformanceMode && !preferences.lowRenderMode &&
                        preferences.screenTransitions &&
                        preferences.defaultVideoQuality == DefaultVideoQuality.AUTO
                    val profileLabel = when {
                        isSmoothness -> "Smoothness (Low-RAM)"
                        isQuality -> "Max Quality"
                        else -> "Balanced"
                    }
                    val profileSubtitle = when {
                        isSmoothness -> "Best for 2 GB RAM TVs: GPU saver ON, Low Render ON, 720p cap, lean cache & smooth fades"
                        isQuality -> "Full page fidelity, Auto/4K quality, and smooth GPU-accelerated transitions"
                        else -> "Recommended mix: Mali GPU saver ON, smooth fades, and Auto video quality"
                    }
                    TvSettingsRow(
                        title = "Performance & Quality Profile",
                        subtitle = profileSubtitle,
                        badgeText = profileLabel,
                        isActiveBadge = true,
                        onClick = onCyclePerformanceProfile,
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
                item(key = "setting-transitions") {
                    TvSettingsRow(
                        title = "Screen Transitions",
                        subtitle = "Smooth GPU-only fade between screens. Turn off for instant switching on slower TVs.",
                        badgeText = if (preferences.screenTransitions) "ON" else "OFF",
                        isActiveBadge = preferences.screenTransitions,
                        onClick = onToggleScreenTransitions,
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
            }

            TvSettingsCategory.PLAYER -> {
                item(key = "section-player") { SettingsSectionHeader("Native Player & Subtitles") }
                item(key = "setting-auto-launch-player") {
                    TvSettingsRow(
                        title = "Auto-Open Native ExoPlayer",
                        subtitle = "Automatically switches from WebView into smooth hardware ExoPlayer as soon as a movie stream starts",
                        badgeText = if (preferences.autoLaunchNativePlayer) "ON" else "OFF",
                        isActiveBadge = preferences.autoLaunchNativePlayer,
                        onClick = onToggleAutoLaunchPlayer,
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
            }

            TvSettingsCategory.GENERAL -> {
                item(key = "section-browser") { SettingsSectionHeader("Appearance & Browser") }
                item(key = "setting-theme") {
                    TvSettingsRow(
                        title = "Background Color",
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
            }

            TvSettingsCategory.WEBSITES -> {
                item(key = "section-websites") { SettingsSectionHeader("Websites") }
                item(key = "setting-manage-websites") {
                    TvSettingsRow(
                        title = "Manage Websites",
                        subtitle = "$websiteCount saved website(s) including Favorites & Recently Used",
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
            }

            TvSettingsCategory.INTEGRATIONS -> {
                item(key = "section-integrations") { SettingsSectionHeader("Integrations & Backup") }
                item(key = "setting-trakt") {
                    TvSettingsRow(
                        title = "Trakt",
                        subtitle = when {
                            preferences.traktConnected && preferences.traktUsername != null ->
                                "Connected as ${preferences.traktUsername} • Scrobbles native player progress"
                            preferences.traktConnected ->
                                "Connected • Scrobbles native player progress"
                            else ->
                                "Connect your Trakt account to scrobble movies and episodes from the native player"
                        },
                        badgeText = when {
                            traktState.isPolling -> "Waiting…"
                            preferences.traktConnected -> "Connected"
                            else -> "Connect"
                        },
                        isActiveBadge = preferences.traktConnected,
                        onClick = { showTraktDialog = true },
                    )
                }
                item(key = "setting-export-backup") {
                    TvSettingsRow(
                        title = "Export Backup",
                        subtitle = "Save websites, watchlist, sources, progress and preferences to a JSON file (no API keys or secrets)",
                        badgeText = "Export",
                        onClick = { backupActions.onExport() },
                    )
                }
                item(key = "setting-import-backup") {
                    TvSettingsRow(
                        title = "Restore Backup",
                        subtitle = "Import a StreamFlow backup JSON file and merge it into this device",
                        badgeText = "Restore",
                        onClick = { backupActions.onImport() },
                    )
                }
            }

            TvSettingsCategory.PRIVACY -> {
                item(key = "section-privacy") { SettingsSectionHeader("Privacy & Storage") }
                if (onOpenHistory != null) {
                    item(key = "setting-open-history") {
                        TvSettingsRow(
                            title = "Browsing History",
                            subtitle = "View or reopen $historyCount recently visited page(s)",
                            badgeText = "Open",
                            onClick = onOpenHistory,
                        )
                    }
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
            }

            TvSettingsCategory.UPDATES -> {
                item(key = "section-updates") { SettingsSectionHeader("App Updates & Diagnostics") }
                item(key = "setting-check-update") {
                    TvSettingsRow(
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
                            else -> "Current version: v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE}) — checks GitHub Releases"
                        },
                        badgeText = when {
                            updateReady -> "Install"
                            updateDownloading != null -> updateDownloadPercent?.let { "Downloading $it" } ?: "Downloading"
                            isCheckingUpdate -> "Checking…"
                            hasUpdateAvailable -> "Update"
                            else -> "Check Now"
                        },
                        isActiveBadge = true,
                        showNotificationDot = hasUpdateBadge,
                        onClick = onCheckForUpdate,
                    )
                }
                item(key = "setting-about-card") {
                    val context = LocalContext.current
                    val webViewInfo = remember { WebViewDiagnostics.inspect() }
                    val perfProfile = remember(context) { DevicePerformanceDetector.detect(context) }
                    val aboutShape = RoundedCornerShape(18.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp)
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
private fun SettingsCategoryTab(
    label: String,
    selected: Boolean,
    showDot: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = remember { RoundedCornerShape(50) }
    val bgColor = when {
        isFocused -> Color.White
        selected -> Color.White.copy(alpha = 0.20f)
        else -> Color(0xFF0E0E12).copy(alpha = 0.68f)
    }
    val textColor = when {
        isFocused -> Color.Black
        selected -> Color.White
        else -> Color.White.copy(alpha = 0.78f)
    }
    val borderColor = when {
        isFocused -> Color.Transparent
        selected -> Color.White.copy(alpha = 0.34f)
        else -> Color.White.copy(alpha = 0.14f)
    }
    Box(
        modifier = modifier
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = isFocused,
                cornerRadius = 18.dp,
                focusedScale = 1.055f,
                ringWidth = 0.dp,
            )
            .tvClickable(onClick = onClick, pressedScale = 0.95f)
            .clip(shape)
            .background(bgColor)
            .border(1.dp, borderColor, shape)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = label,
                color = textColor,
                fontSize = 13.sp,
                fontWeight = if (selected || isFocused) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
            )
            if (showDot) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(StreamFlowColors.Primary),
                )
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
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 8.dp),
    )
}

@Composable
private fun TvSettingsRow(
    title: String,
    subtitle: String,
    badgeText: String,
    onClick: () -> Unit,
    isActiveBadge: Boolean = false,
    showNotificationDot: Boolean = false,
    isDanger: Boolean = false,
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = remember { RoundedCornerShape(16.dp) }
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
            .padding(horizontal = 4.dp)
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusEffect(
                focused = isFocused,
                cornerRadius = 16.dp,
                focusedScale = 1.015f,
                ringWidth = 0.dp,
            )
            .tvClickable(onClick = onClick, pressedScale = 0.985f)
            .clip(shape)
            .background(containerColor)
            .border(1.dp, Color.White.copy(alpha = if (isFocused) 0.5f else 0.07f), shape)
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
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (showNotificationDot) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(StreamFlowColors.Primary),
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(badgeBg)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = badgeText,
                    color = badgeColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}
