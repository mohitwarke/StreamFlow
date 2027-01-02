package com.streamflow.app.ui.sources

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.streamflow.app.core.common.DeviceFormFactor
import com.streamflow.app.core.common.LocalDeviceFormFactor
import com.streamflow.app.core.common.UrlValidationResult
import com.streamflow.app.core.common.UrlValidator
import com.streamflow.app.data.repository.AddonProbeResult
import com.streamflow.app.data.repository.NativeSourceInfo
import com.streamflow.app.integrations.debrid.DebridProvider
import com.streamflow.app.integrations.debrid.DebridProviders
import com.streamflow.app.integrations.plugins.PluginDescriptor
import com.streamflow.app.integrations.plugins.PluginKind
import com.streamflow.app.integrations.plugins.PluginRepository
import com.streamflow.app.integrations.plugins.PluginRepositoryState
import com.streamflow.app.integrations.scrapers.ScraperProviderInfo
import com.streamflow.app.playback.ProviderDiagnostics
import com.streamflow.app.playback.ProviderOutcomeKind
import com.streamflow.app.ui.components.UniversalActionButton
import com.streamflow.app.ui.components.UniversalIconButton
import com.streamflow.app.ui.discover.DiscoverFilterPill
import com.streamflow.app.ui.discover.stepCarouselFocus
import com.streamflow.app.ui.theme.StreamFlowColors
import com.streamflow.app.ui.theme.StreamFlowType
import java.util.Locale
import kotlinx.coroutines.launch

private enum class SourcesCategory(val label: String) {
    OVERVIEW("Overview"),
    DEBRID("Debrid"),
    SCRAPERS("Scrapers"),
    PLUGINS("Plugins"),
    ADDONS("Addons"),
    M3U("M3U"),
}

private val SourcesCardShape = RoundedCornerShape(18.dp)
private val SourcesCardBg = Color(0xFF0E0E12).copy(alpha = 0.82f)
private val SourcesCardBorder = Color.White.copy(alpha = 0.12f)
private val ScraperHealthyColor = Color(0xFF34C759)

@Composable
fun SourcesHubScreen(
    nativeSources: List<NativeSourceInfo>,
    hasTmdbKey: Boolean,
    savedWebsiteCount: Int,
    modifier: Modifier = Modifier,
    scraperProviders: List<ScraperProviderInfo> = emptyList(),
    scraperHealth: Map<String, ProviderDiagnostics> = emptyMap(),
    probingScrapers: Map<String, String> = emptyMap(),
    onProbeScrapers: (Boolean) -> Unit = {},
    disabledScraperIds: Set<String> = emptySet(),
    onToggleScraper: (String, Boolean) -> Unit = { _, _ -> },
    debridApiKeys: Map<String, String> = emptyMap(),
    preferredDebridProviderId: String = "",
    onSaveDebridKey: (String, String) -> Unit = { _, _ -> },
    onSelectPreferredDebrid: (String) -> Unit = {},
    pluginState: PluginRepositoryState = PluginRepositoryState(),
    enabledPluginIds: Set<String> = emptySet(),
    onAddPluginRepository: (String) -> Unit = {},
    onRefreshPluginRepository: (String) -> Unit = {},
    onRemovePluginRepository: (String) -> Unit = {},
    onTogglePlugin: (String, Boolean) -> Unit = { _, _ -> },
    onAddAddonSource: (name: String, manifestUrl: String) -> Unit,
    onAddM3uSource: (name: String, playlistUrl: String) -> Unit,
    onDeleteNativeSource: (NativeSourceInfo) -> Unit,
    onProbeAddon: suspend (NativeSourceInfo) -> AddonProbeResult?,
    onOpenWebsites: () -> Unit,
    onRefreshCatalog: () -> Unit,
) {
    val formFactor = LocalDeviceFormFactor.current
    val scope = rememberCoroutineScope()

    val addons = remember(nativeSources) { nativeSources.filter { it.isAddon } }
    val m3uPlaylists = remember(nativeSources) { nativeSources.filter { it.isM3u } }
    val activeScraperCount = scraperProviders.count { it.isAvailable && it.id !in disabledScraperIds }
    val checkingScraperCount = scraperProviders.count { it.id in probingScrapers }
    val testedScraperCount = scraperProviders.count { it.isAvailable && scraperHealth[it.id]?.lastOutcome != null }
    val healthyScraperCount = scraperProviders.count { provider ->
        val diagnostics = scraperHealth[provider.id] ?: return@count false
        provider.isAvailable && diagnostics.lastOutcome == ProviderOutcomeKind.SUCCESS && !diagnostics.isCircuitOpen
    }
    val configuredDebridCount = DebridProviders.all.count { provider ->
        debridApiKeys[provider.id]?.isNotBlank() == true
    }
    val activeDebridProviderId = DebridProviders.activeProviderId(debridApiKeys, preferredDebridProviderId)
    val activeDebridName = activeDebridProviderId?.let { DebridProviders.displayName(it) }
    val activePluginCount = pluginState.plugins.count { it.installed && it.id in enabledPluginIds }

    var showAddAddonDialog by remember { mutableStateOf(false) }
    var showAddM3uDialog by remember { mutableStateOf(false) }
    var showAddPluginDialog by remember { mutableStateOf(false) }
    var debridDialogProviderId by remember { mutableStateOf<String?>(null) }
    var selectedCategoryName by rememberSaveable { mutableStateOf(SourcesCategory.OVERVIEW.name) }
    val selectedCategory = SourcesCategory.entries.find { it.name == selectedCategoryName }
        ?: SourcesCategory.OVERVIEW
    val probeResults = remember { mutableStateMapOf<String, AddonProbeResult>() }
    val probingIds = remember { mutableStateMapOf<String, Boolean>() }
    var manualRefreshPulse by remember { mutableStateOf(false) }
    LaunchedEffect(manualRefreshPulse) {
        if (manualRefreshPulse) {
            kotlinx.coroutines.delay(950L)
            manualRefreshPulse = false
        }
    }
    val isHubRefreshing = manualRefreshPulse || probingScrapers.isNotEmpty() || probingIds.values.any { it }
    val isTv = formFactor == DeviceFormFactor.TV
    val tabListState = rememberLazyListState()
    val headerListState = rememberLazyListState()
    val tabRequesters = remember { List(SourcesCategory.entries.size) { FocusRequester() } }
    val headerRequesters = remember { List(4) { FocusRequester() } }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = if (isTv) 4.dp else 16.dp,
            end = if (isTv) 4.dp else 16.dp,
            top = if (isTv) 2.dp else 14.dp,
            bottom = if (isTv) 40.dp else 28.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "sources-header") {
            Column(
                modifier = Modifier.padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Sources",
                        style = if (isTv) {
                            StreamFlowType.screenTitle
                        } else {
                            StreamFlowType.screenTitleMobile
                        },
                    )
                    Text(
                        text = "Manage addons, playlists, scrapers, plugins, and debrid providers.",
                        color = StreamFlowColors.Muted,
                        style = StreamFlowType.meta,
                    )
                }
                LazyRow(
                    state = headerListState,
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    item(key = "hdr-add-addon") {
                        UniversalActionButton(
                            label = "Add Addon",
                            icon = Icons.Filled.Extension,
                            isPrimary = true,
                            compact = !isTv,
                            onClick = { showAddAddonDialog = true },
                            modifier = Modifier
                                .focusRequester(headerRequesters[0])
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when (ev.nativeKeyEvent.keyCode) {
                                        KeyEvent.KEYCODE_DPAD_LEFT -> false
                                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                            stepCarouselFocus(scope, headerListState, 1) { headerRequesters[it] }
                                            true
                                        }
                                        else -> false
                                    }
                                },
                        )
                    }
                    item(key = "hdr-add-m3u") {
                        UniversalActionButton(
                            label = "Add M3U",
                            icon = Icons.Filled.Add,
                            compact = !isTv,
                            onClick = { showAddM3uDialog = true },
                            modifier = Modifier
                                .focusRequester(headerRequesters[1])
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when (ev.nativeKeyEvent.keyCode) {
                                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                                            stepCarouselFocus(scope, headerListState, 0) { headerRequesters[it] }
                                            true
                                        }
                                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                            stepCarouselFocus(scope, headerListState, 2) { headerRequesters[it] }
                                            true
                                        }
                                        else -> false
                                    }
                                },
                        )
                    }
                    item(key = "hdr-add-plugin") {
                        UniversalActionButton(
                            label = if (isTv) "Add Plugin Repo" else "Plugin Repo",
                            icon = Icons.Filled.Extension,
                            compact = !isTv,
                            onClick = { showAddPluginDialog = true },
                            modifier = Modifier
                                .focusRequester(headerRequesters[2])
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when (ev.nativeKeyEvent.keyCode) {
                                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                                            stepCarouselFocus(scope, headerListState, 1) { headerRequesters[it] }
                                            true
                                        }
                                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                            stepCarouselFocus(scope, headerListState, 3) { headerRequesters[it] }
                                            true
                                        }
                                        else -> false
                                    }
                                },
                        )
                    }
                    item(key = "hdr-refresh") {
                        UniversalIconButton(
                            icon = Icons.Filled.Refresh,
                            contentDescription = "Refresh all sources",
                            isSpinning = isHubRefreshing,
                            onClick = {
                                manualRefreshPulse = true
                                onRefreshCatalog()
                            },
                            modifier = Modifier
                                .focusRequester(headerRequesters[3])
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when (ev.nativeKeyEvent.keyCode) {
                                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                                            stepCarouselFocus(scope, headerListState, 2) { headerRequesters[it] }
                                            true
                                        }
                                        KeyEvent.KEYCODE_DPAD_RIGHT -> true
                                        else -> false
                                    }
                                },
                        )
                    }
                }
            }
        }

        // Categorized Apple TV filter tabs (mirrors Settings/Websites) with explicit Left/Right navigation
        item(key = "sources-category-tabs") {
            LazyRow(
                state = tabListState,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                itemsIndexed(
                    items = SourcesCategory.entries,
                    key = { _, it -> it.name },
                ) { idx, category ->
                    val label = when (category) {
                        SourcesCategory.OVERVIEW -> category.label
                        SourcesCategory.DEBRID -> "${category.label} ($configuredDebridCount)"
                        SourcesCategory.SCRAPERS -> "${category.label} ($activeScraperCount)"
                        SourcesCategory.PLUGINS -> "${category.label} (${pluginState.repositories.size})"
                        SourcesCategory.ADDONS -> "${category.label} (${addons.size})"
                        SourcesCategory.M3U -> "${category.label} (${m3uPlaylists.size})"
                    }
                    DiscoverFilterPill(
                        label = label,
                        selected = selectedCategory == category,
                        onClick = { selectedCategoryName = category.name },
                        modifier = Modifier
                            .focusRequester(tabRequesters[idx])
                            .onPreviewKeyEvent { ev ->
                                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (ev.nativeKeyEvent.keyCode) {
                                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                                        if (idx > 0) {
                                            stepCarouselFocus(scope, tabListState, idx - 1) { tabRequesters[it] }
                                            true
                                        } else {
                                            // Only leftmost tab opens the sidebar
                                            false
                                        }
                                    }
                                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                        if (idx < SourcesCategory.entries.lastIndex) {
                                            stepCarouselFocus(scope, tabListState, idx + 1) { tabRequesters[it] }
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

        // Built-in Provider Status Section
        if (selectedCategory == SourcesCategory.OVERVIEW) item(key = "built-in-section") {
            Column(
                modifier = Modifier.padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Built-in Providers",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.2).sp,
                )
                BuiltInSourceCard(
                    icon = Icons.Filled.Key,
                    title = "TMDB Metadata & Episodes",
                    subtitle = if (hasTmdbKey) {
                        "Connected — Posters, Ratings, Cast, External IMDb IDs, TV Seasons & Episodes"
                    } else {
                        "Unavailable — TMDB metadata is not configured for this build"
                    },
                    badgeText = if (hasTmdbKey) "Active" else "Unavailable",
                    isHealthy = hasTmdbKey,
                )
                BuiltInSourceCard(
                    icon = Icons.Filled.Extension,
                    title = "Native Cloud Scrapers ($activeScraperCount/${scraperProviders.size})",
                    subtitle = buildString {
                        append("Parallel HLS/DASH/MP4 providers with priority tiers, automatic retries, and per-provider controls below")
                        if (checkingScraperCount > 0) {
                            append(" · checking $checkingScraperCount providers…")
                        } else if (testedScraperCount > 0) {
                            append(" · $healthyScraperCount/$testedScraperCount healthy")
                        } else {
                            append(" · health tags appear after a lookup")
                        }
                    },
                    badgeText = if (activeScraperCount > 0) "Active" else "All Off",
                    isHealthy = activeScraperCount > 0,
                )
                BuiltInSourceCard(
                    icon = Icons.Filled.Extension,
                    title = "Plugin Repositories (${pluginState.repositories.size} repos · $activePluginCount active)",
                    subtitle = "QuickJS JavaScript scrapers and CloudStream .cs3 extensions run on-demand in the background with bounded timeouts",
                    badgeText = if (activePluginCount > 0) "Active" else if (pluginState.repositories.isNotEmpty()) "Ready" else "Optional",
                    isHealthy = activePluginCount > 0,
                )
                BuiltInSourceCard(
                    icon = Icons.Filled.Key,
                    title = "Debrid Services ($configuredDebridCount/${DebridProviders.all.size})",
                    subtitle = if (activeDebridName != null) {
                        "$activeDebridName connected — Torrentio magnets resolve to native Media3 streams"
                    } else {
                        "Connect Real-Debrid, Premiumize, or Torbox below to unlock Torrentio cached streams"
                    },
                    badgeText = if (configuredDebridCount > 0) "Active" else "Optional",
                    isHealthy = configuredDebridCount > 0,
                )
                BuiltInSourceCard(
                    icon = Icons.Filled.Movie,
                    title = "Open Cinema (Adaptive HLS)",
                    subtitle = "5 built-in Creative Commons & adaptive test streams playing natively in Media3 ExoPlayer",
                    badgeText = "Active",
                    isHealthy = true,
                )
                BuiltInSourceCard(
                    icon = Icons.Filled.Language,
                    title = "Web Players & Saved Websites",
                    subtitle = "$savedWebsiteCount saved websites + VidNest, VIDsrc & SuperEmbed WebView fallback players",
                    badgeText = "Active",
                    isHealthy = true,
                    actionLabel = "Open Websites",
                    onAction = onOpenWebsites,
                )
            }
        }

        // Debrid Provider Management
        if (selectedCategory == SourcesCategory.DEBRID) {
        item(key = "debrid-header") {
            Column(
                modifier = Modifier.padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = "Debrid Services ($configuredDebridCount connected)",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.2).sp,
                )
                Text(
                    text = "Torrentio is an optional last-resort source. Connect a debrid account to turn its magnets into direct Media3 links; API keys remain on this device and Torrentio is enabled automatically for your first key.",
                    color = StreamFlowColors.Muted,
                    fontSize = 12.sp,
                )
            }
        }
        items(DebridProviders.all, key = { "debrid-${it.id}" }) { provider ->
            val configured = debridApiKeys[provider.id]?.isNotBlank() == true
            DebridProviderCard(
                provider = provider,
                isConfigured = configured,
                isPreferred = configured && activeDebridProviderId == provider.id,
                onOpenKey = { debridDialogProviderId = provider.id },
                onClearKey = { onSaveDebridKey(provider.id, "") },
                onSelectPreferred = { onSelectPreferredDebrid(provider.id) },
            )
        }
        }

        // Native Cloud Scraper Provider Management
        if (selectedCategory == SourcesCategory.SCRAPERS && scraperProviders.isNotEmpty()) {
            item(key = "scrapers-header") {
                Column(
                    modifier = Modifier.padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Native Cloud Scrapers ($activeScraperCount active)",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.2).sp,
                            modifier = Modifier.weight(1f),
                        )
                        UniversalActionButton(
                            label = if (checkingScraperCount > 0) "Pinging…" else "Ping All",
                            icon = Icons.Filled.Refresh,
                            compact = !isTv,
                            isLoading = checkingScraperCount > 0,
                            onClick = { if (checkingScraperCount == 0) onProbeScrapers(true) },
                        )
                    }
                    Text(
                        text = when {
                            checkingScraperCount > 0 ->
                                "Pinging $checkingScraperCount providers on live fixed targets… ($healthyScraperCount/${testedScraperCount + checkingScraperCount} healthy so far)"
                            testedScraperCount > 0 ->
                                "Last manual check: $healthyScraperCount/$testedScraperCount healthy."
                            else ->
                                "Tap Ping All to test every provider on demand (avoids unnecessary rate limits / HTTP 429)."
                        },
                        color = StreamFlowColors.Muted,
                        fontSize = 12.sp,
                    )
                    Text(
                        text = "Network Error means DNS failed, the host was blocked, or the connection could not be made. Timed Out means the provider did not answer within its budget. Probes only record diagnostics — they never disable a provider or affect playback health.",
                        color = StreamFlowColors.Muted.copy(alpha = 0.82f),
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                    )
                }
            }
            items(scraperProviders, key = { "scraper-${it.id}" }) { provider ->
                ScraperProviderCard(
                    provider = provider,
                    enabled = provider.id !in disabledScraperIds,
                    health = scraperHealth[provider.id],
                    checkingTarget = probingScrapers[provider.id],
                    onToggle = { enabled -> onToggleScraper(provider.id, enabled) },
                )
            }
        }

        // Plugin Repository & Community Plugin Management
        if (selectedCategory == SourcesCategory.PLUGINS) {
        item(key = "plugins-header") {
            Column(
                modifier = Modifier.padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = "Plugin Repositories (${pluginState.repositories.size})",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.2).sp,
                )
                Text(
                    text = "Add a QuickJS scraper bundle manifest or CloudStream repository manifest. Plugins are downloaded when enabled and run alongside native scrapers.",
                    color = StreamFlowColors.Muted,
                    fontSize = 12.sp,
                )
            }
        }

        if (pluginState.repositories.isEmpty()) {
            item(key = "plugins-empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .clip(SourcesCardShape)
                        .background(SourcesCardBg)
                        .border(1.dp, SourcesCardBorder, SourcesCardShape)
                        .padding(18.dp),
                ) {
                    Text(
                        text = "No plugin repositories added. Tap Add Plugin Repo to import a QuickJS or CloudStream repository manifest URL.",
                        color = StreamFlowColors.Muted,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                }
            }
        } else {
            items(pluginState.repositories, key = { "plugin-repo-${it.url}" }) { repo ->
                val repoPlugins = pluginState.plugins.filter { it.repositoryUrl == repo.url }
                PluginRepositoryCard(
                    repository = repo,
                    plugins = repoPlugins,
                    enabledPluginIds = enabledPluginIds,
                    onRefresh = { onRefreshPluginRepository(repo.url) },
                    onRemove = { onRemovePluginRepository(repo.url) },
                    onTogglePlugin = onTogglePlugin,
                )
            }
        }
        }

        // Stremio-Compatible Addons Section
        if (selectedCategory == SourcesCategory.ADDONS) {
        item(key = "addons-header") {
            Text(
                text = "Stremio-Compatible Addons (${addons.size})",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.2).sp,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        if (addons.isEmpty()) {
            item(key = "addons-empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .clip(SourcesCardShape)
                        .background(SourcesCardBg)
                        .border(1.dp, SourcesCardBorder, SourcesCardShape)
                        .padding(18.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "No addons installed yet",
                            color = StreamFlowColors.OnBackground,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Add any user-supplied http://, https://, or stremio:// manifest.json addon URL. StreamFlow queries all installed addons in parallel via SourceResolver and plays direct HTTP streams natively in Media3 ExoPlayer.",
                            color = StreamFlowColors.Muted,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                        )
                    }
                }
            }
        } else {
            items(addons, key = { it.id }) { addon ->
                val probe = probeResults[addon.id]
                val isProbing = probingIds[addon.id] == true
                InstalledSourceCard(
                    icon = Icons.Filled.Extension,
                    source = addon,
                    statusText = probe?.message ?: "Manifest configured • tap Test to check latency & capabilities",
                    isHealthy = probe?.isHealthy,
                    isTesting = isProbing,
                    onTest = {
                        scope.launch {
                            probingIds[addon.id] = true
                            val result = onProbeAddon(addon)
                            if (result != null) {
                                probeResults[addon.id] = result
                            }
                            probingIds[addon.id] = false
                        }
                    },
                    onRemove = { onDeleteNativeSource(addon) },
                )
            }
        }
        }

        // M3U Playlists Section
        if (selectedCategory == SourcesCategory.M3U) {
        item(key = "m3u-header") {
            Text(
                text = "M3U Playlists (${m3uPlaylists.size})",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.2).sp,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        if (m3uPlaylists.isEmpty()) {
            item(key = "m3u-empty") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp)
                        .clip(SourcesCardShape)
                        .background(SourcesCardBg)
                        .border(1.dp, SourcesCardBorder, SourcesCardShape)
                        .padding(18.dp),
                ) {
                    Text(
                        text = "No M3U playlists added. Tap Add M3U to import live TV or VOD streams.",
                        color = StreamFlowColors.Muted,
                        fontSize = 13.sp,
                    )
                }
            }
        } else {
            items(m3uPlaylists, key = { it.id }) { playlist ->
                InstalledSourceCard(
                    icon = Icons.Filled.LiveTv,
                    source = playlist,
                    statusText = "M3U Playlist • bounded to 300 entries for 2 GB RAM TVs",
                    isHealthy = true,
                    isTesting = false,
                    onTest = null,
                    onRemove = { onDeleteNativeSource(playlist) },
                )
            }
        }
        }
    }

    val debridDialogProvider = DebridProviders.byId(debridDialogProviderId)
    if (debridDialogProvider != null) {
        DebridKeyDialog(
            provider = debridDialogProvider,
            hasExistingKey = debridApiKeys[debridDialogProvider.id]?.isNotBlank() == true,
            onDismiss = { debridDialogProviderId = null },
            onSave = { key ->
                onSaveDebridKey(debridDialogProvider.id, key)
                debridDialogProviderId = null
            },
        )
    }

    if (showAddAddonDialog) {
        SourcesUrlDialog(
            title = "Add Stremio-Compatible Addon",
            description = "Paste an http://, https://, or stremio:// manifest.json URL. Direct HTTP streams play natively in Media3 ExoPlayer.",
            urlLabel = "Manifest URL (https://.../manifest.json)",
            allowStremioScheme = true,
            confirmLabel = "Add Addon",
            onDismiss = { showAddAddonDialog = false },
            onSave = { name, url ->
                onAddAddonSource(name, url)
                showAddAddonDialog = false
            },
        )
    }

    if (showAddM3uDialog) {
        SourcesUrlDialog(
            title = "Add M3U Playlist",
            description = "Import an http:// or https:// #EXTM3U playlist for live TV or VOD streams.",
            urlLabel = "Playlist URL (https://.../playlist.m3u)",
            allowStremioScheme = false,
            confirmLabel = "Add M3U",
            onDismiss = { showAddM3uDialog = false },
            onSave = { name, url ->
                onAddM3uSource(name, url)
                showAddM3uDialog = false
            },
        )
    }

    if (showAddPluginDialog) {
        SourcesUrlDialog(
            title = "Add Plugin Repository",
            description = "Paste an http:// or https:// repository manifest URL. Supports QuickJS plugin manifests, CloudStream repository manifests with pluginLists, and direct CloudStream plugin arrays.",
            urlLabel = "Manifest URL (https://.../manifest.json or plugins.json)",
            allowStremioScheme = false,
            confirmLabel = "Add Repository",
            showNameField = false,
            onDismiss = { showAddPluginDialog = false },
            onSave = { _, url ->
                onAddPluginRepository(url)
                showAddPluginDialog = false
            },
        )
    }
}

@Composable
private fun PluginRepositoryCard(
    repository: PluginRepository,
    plugins: List<PluginDescriptor>,
    enabledPluginIds: Set<String>,
    onRefresh: () -> Unit,
    onRemove: () -> Unit,
    onTogglePlugin: (String, Boolean) -> Unit,
) {
    val refreshReq = remember(repository.url) { FocusRequester() }
    val removeReq = remember(repository.url) { FocusRequester() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .clip(SourcesCardShape)
            .background(SourcesCardBg)
            .border(1.dp, SourcesCardBorder, SourcesCardShape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = repository.name.ifBlank { "Plugin Repository" },
                        color = StreamFlowColors.OnBackground,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    ScraperBadge(
                        text = if (repository.kind == PluginKind.QUICKJS) "QuickJS" else "CloudStream",
                        color = if (repository.kind == PluginKind.QUICKJS) StreamFlowColors.Primary else StreamFlowColors.FavoriteGold,
                    )
                    ScraperBadge(text = "${plugins.size} plugins", color = StreamFlowColors.Muted)
                }
                Text(
                    text = repository.url,
                    color = StreamFlowColors.Muted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (repository.description.isNotBlank()) {
                    Text(
                        text = repository.description,
                        color = StreamFlowColors.Muted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }
            }
            UniversalIconButton(
                icon = Icons.Filled.Refresh,
                contentDescription = "Refresh plugin repository",
                onClick = onRefresh,
                modifier = Modifier
                    .focusRequester(refreshReq)
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (ev.nativeKeyEvent.keyCode) {
                            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                runCatching { removeReq.requestFocus() }
                                true
                            }
                            else -> false
                        }
                    },
            )
            UniversalActionButton(
                label = "Remove",
                icon = Icons.Filled.Delete,
                onClick = onRemove,
                modifier = Modifier
                    .focusRequester(removeReq)
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (ev.nativeKeyEvent.keyCode) {
                            KeyEvent.KEYCODE_DPAD_LEFT -> {
                                runCatching { refreshReq.requestFocus() }
                                true
                            }
                            KeyEvent.KEYCODE_DPAD_RIGHT -> true
                            else -> false
                        }
                    },
            )
        }
        plugins.forEach { plugin ->
            val enabled = plugin.installed && plugin.id in enabledPluginIds
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(StreamFlowColors.SurfaceVariant.copy(alpha = 0.5f))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = plugin.name,
                                color = if (enabled) StreamFlowColors.OnBackground else StreamFlowColors.Muted,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (plugin.version.isNotBlank()) {
                                ScraperBadge("v${plugin.version}", StreamFlowColors.Muted)
                            }
                            if (plugin.isAnimeOnly) {
                                ScraperBadge("Anime", StreamFlowColors.FavoriteGold)
                            }
                            if (enabled) {
                                ScraperBadge("Enabled", StreamFlowColors.Primary)
                            } else if (plugin.installed) {
                                ScraperBadge("Installed", StreamFlowColors.Primary)
                            }
                        }
                        Text(
                            text = plugin.error?.let { "Error: $it" }
                                ?: plugin.description.ifBlank { "No description provided" },
                            color = if (plugin.error != null) StreamFlowColors.Danger else StreamFlowColors.Muted,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                        )
                    }
                    UniversalActionButton(
                        label = if (enabled) "Disable" else if (plugin.installed) "Enable" else "Install & Enable",
                        icon = if (enabled) Icons.Filled.CheckCircle else Icons.Filled.Add,
                        isPrimary = !enabled,
                        isHighlighted = enabled,
                        onClick = { onTogglePlugin(plugin.id, !enabled) },
                    )
                }
            }
        }
    }
}

@Composable
private fun BuiltInSourceCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    badgeText: String,
    isHealthy: Boolean,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.085f), Color.White.copy(alpha = 0.04f)),
                ),
            )
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isHealthy) StreamFlowColors.Primary else StreamFlowColors.FavoriteGold,
            modifier = Modifier.size(26.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = title,
                    color = StreamFlowColors.OnBackground,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (isHealthy) {
                                StreamFlowColors.Primary.copy(alpha = 0.2f)
                            } else {
                                StreamFlowColors.FavoriteGold.copy(alpha = 0.2f)
                            },
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = badgeText,
                        color = if (isHealthy) StreamFlowColors.Primary else StreamFlowColors.FavoriteGold,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Text(
                text = subtitle,
                color = StreamFlowColors.Muted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        }
        if (actionLabel != null && onAction != null) {
            UniversalActionButton(label = actionLabel, onClick = onAction)
        }
    }
}

@Composable
private fun DebridProviderCard(
    provider: DebridProvider,
    isConfigured: Boolean,
    isPreferred: Boolean,
    onOpenKey: () -> Unit,
    onClearKey: () -> Unit,
    onSelectPreferred: () -> Unit,
) {
    val keyBtnReq = remember(provider.id) { FocusRequester() }
    val clearBtnReq = remember(provider.id) { FocusRequester() }
    val preferredBtnReq = remember(provider.id) { FocusRequester() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .clip(SourcesCardShape)
            .background(SourcesCardBg)
            .border(1.dp, SourcesCardBorder, SourcesCardShape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.Key,
                contentDescription = null,
                tint = if (isConfigured) StreamFlowColors.Primary else StreamFlowColors.Muted,
                modifier = Modifier.size(22.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = provider.displayName,
                        color = StreamFlowColors.OnBackground,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    when {
                        isConfigured && isPreferred -> ScraperBadge("Preferred", StreamFlowColors.Primary)
                        isConfigured -> ScraperBadge("Connected", StreamFlowColors.Primary)
                        else -> ScraperBadge("Not Connected", StreamFlowColors.Muted)
                    }
                }
                Text(
                    text = if (isConfigured) {
                        "${provider.description} · API key saved locally on this device"
                    } else {
                        "${provider.description} · ${provider.apiKeyHint}"
                    },
                    color = StreamFlowColors.Muted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
            }
        }
        Row(
            modifier = Modifier.padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            UniversalActionButton(
                label = if (isConfigured) "Update Key" else "Add Key",
                icon = Icons.Filled.Key,
                isPrimary = !isConfigured,
                onClick = onOpenKey,
                modifier = Modifier
                    .focusRequester(keyBtnReq)
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (ev.nativeKeyEvent.keyCode) {
                            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                when {
                                    isConfigured -> runCatching { clearBtnReq.requestFocus() }
                                }
                                true
                            }
                            else -> false
                        }
                    },
            )
            if (isConfigured) {
                UniversalActionButton(
                    label = "Clear",
                    icon = Icons.Filled.Delete,
                    onClick = onClearKey,
                    modifier = Modifier
                        .focusRequester(clearBtnReq)
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_DPAD_LEFT -> {
                                    runCatching { keyBtnReq.requestFocus() }
                                    true
                                }
                                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                    if (!isPreferred) runCatching { preferredBtnReq.requestFocus() }
                                    true
                                }
                                else -> false
                            }
                        },
                )
            }
            if (isConfigured && !isPreferred) {
                UniversalActionButton(
                    label = "Use as Preferred",
                    icon = Icons.Filled.CheckCircle,
                    onClick = onSelectPreferred,
                    modifier = Modifier
                        .focusRequester(preferredBtnReq)
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_DPAD_LEFT -> {
                                    runCatching { clearBtnReq.requestFocus() }
                                    true
                                }
                                KeyEvent.KEYCODE_DPAD_RIGHT -> true
                                else -> false
                            }
                        },
                )
            }
        }
    }
}

@Composable
private fun DebridKeyDialog(
    provider: DebridProvider,
    hasExistingKey: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var apiKey by remember(provider.id) { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val firstFocus = remember(provider.id) { FocusRequester() }
    LaunchedEffect(provider.id) {
        runCatching { firstFocus.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .widthIn(min = 320.dp, max = 520.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF2B2B32), Color(0xFF17171C)),
                    ),
                )
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp))
                .padding(24.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "${provider.displayName} API Key",
                    color = StreamFlowColors.OnBackground,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (hasExistingKey) {
                        "A key is already saved on this device. Enter a new key to replace it, or remove the saved key. Keys are only sent to ${provider.displayName} to resolve Torrentio streams."
                    } else {
                        "Stored locally on this device and only sent to ${provider.displayName} to resolve Torrentio streams. StreamFlow validates the key before saving it."
                    },
                    color = StreamFlowColors.Muted,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = {
                        apiKey = it
                        error = null
                    },
                    label = { Text(if (hasExistingKey) "New ${provider.apiKeyHint}" else provider.apiKeyHint) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(firstFocus),
                )
                error?.let { message ->
                    Text(text = message, color = StreamFlowColors.Danger, fontSize = 12.sp)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                ) {
                    if (hasExistingKey) {
                        UniversalActionButton(
                            label = "Remove Key",
                            onClick = { onSave("") },
                        )
                    }
                    UniversalActionButton(label = "Cancel", onClick = onDismiss)
                    UniversalActionButton(
                        label = "Validate & Save",
                        isPrimary = true,
                        onClick = {
                            val trimmed = apiKey.trim()
                            if (trimmed.isEmpty()) {
                                error = "Enter your ${provider.displayName} API key."
                            } else {
                                onSave(trimmed)
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ScraperProviderCard(
    provider: ScraperProviderInfo,
    enabled: Boolean,
    health: ProviderDiagnostics?,
    checkingTarget: String?,
    onToggle: (Boolean) -> Unit,
) {
    val isTv = LocalDeviceFormFactor.current == DeviceFormFactor.TV
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .clip(SourcesCardShape)
            .background(SourcesCardBg)
            .border(1.dp, SourcesCardBorder, SourcesCardShape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = provider.name,
                        color = if (enabled || !provider.isAvailable) {
                            StreamFlowColors.OnBackground
                        } else {
                            StreamFlowColors.Muted
                        },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (provider.isPriority) {
                        ScraperBadge("Priority", StreamFlowColors.Primary)
                    }
                    if (provider.isAnimeOnly) {
                        ScraperBadge("Anime", StreamFlowColors.FavoriteGold)
                    }
                    if (provider.isLastResort) {
                        ScraperBadge("Last Resort", StreamFlowColors.FavoriteGold)
                    }
                    if (provider.requiresDebrid) {
                        ScraperBadge("Debrid", StreamFlowColors.Primary)
                    }
                }
                Text(
                    text = when {
                        provider.isAvailable && provider.requiresDebrid ->
                            "${provider.description} · debrid connected · timeout ${provider.budgetMs / 1000}s"
                        provider.isAvailable ->
                            "${provider.description} · timeout ${provider.budgetMs / 1000}s"
                        provider.requiresDebrid ->
                            "${provider.description} · add a Debrid API key above to unlock"
                        else -> "${provider.description} · currently unavailable"
                    },
                    color = StreamFlowColors.Muted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
            }
            if (provider.isAvailable) {
                UniversalActionButton(
                    label = if (enabled) "Disable" else "Enable",
                    icon = if (enabled) Icons.Filled.CheckCircle else Icons.Filled.Add,
                    isPrimary = !enabled,
                    isHighlighted = enabled,
                    compact = !isTv,
                    onClick = { onToggle(!enabled) },
                )
            } else {
                ScraperBadge("Key Needed", StreamFlowColors.Muted)
            }
        }
        // Full-width health row keeps the badge and failure reason readable on 360 dp phones.
        ScraperHealthRow(health, checkingTarget)
    }
}

@Composable
private fun ScraperHealthRow(health: ProviderDiagnostics?, checkingTarget: String? = null) {
    if (checkingTarget != null) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircularProgressIndicator(
                color = StreamFlowColors.Primary,
                strokeWidth = 1.5.dp,
                modifier = Modifier.size(12.dp),
            )
            ScraperBadge("Checking…", StreamFlowColors.Primary)
            if (checkingTarget.isNotBlank()) {
                Text(
                    text = checkingTarget,
                    color = StreamFlowColors.Muted,
                    fontSize = 11.sp,
                    maxLines = 2,
                    lineHeight = 15.sp,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        return
    }
    val label: String
    val color: Color
    when {
        health == null -> {
            label = "Not Tested"
            color = StreamFlowColors.Muted
        }
        health.isCircuitOpen -> {
            label = "Cooling Down"
            color = StreamFlowColors.Danger
        }
        health.lastOutcome == ProviderOutcomeKind.SUCCESS -> {
            label = "Healthy"
            color = ScraperHealthyColor
        }
        health.lastOutcome == ProviderOutcomeKind.EMPTY -> {
            label = "No Results"
            color = StreamFlowColors.FavoriteGold
        }
        health.lastOutcome == ProviderOutcomeKind.SKIPPED -> {
            label = "Skipped"
            color = StreamFlowColors.Muted
        }
        health.lastOutcome == ProviderOutcomeKind.TIMEOUT -> {
            label = "Timed Out"
            color = StreamFlowColors.Danger
        }
        health.lastOutcome == ProviderOutcomeKind.HTTP_ERROR -> {
            label = "HTTP Error"
            color = StreamFlowColors.Danger
        }
        health.lastOutcome == ProviderOutcomeKind.NETWORK_ERROR -> {
            label = "Network Error"
            color = StreamFlowColors.Danger
        }
        else -> {
            label = "Not Tested"
            color = StreamFlowColors.Muted
        }
    }
    val detail = health?.let { scraperHealthDetail(it) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ScraperBadge(label, color)
        if (!detail.isNullOrBlank()) {
            Text(
                text = detail,
                color = StreamFlowColors.Muted,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private fun scraperHealthDetail(health: ProviderDiagnostics): String? {
    val latency = formatScraperLatency(health.lastLatencyMs)
    fun cleanDetail(): String? = health.lastDetail
        ?.lineSequence()
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        ?.joinToString(" ")
        ?.takeIf { it.isNotBlank() }
    return when (health.lastOutcome) {
        ProviderOutcomeKind.SUCCESS -> {
            val unit = if (health.lastCandidateCount == 1) "link" else "links"
            "${health.lastCandidateCount} $unit · $latency"
        }
        ProviderOutcomeKind.EMPTY -> "0 links · $latency"
        ProviderOutcomeKind.SKIPPED -> cleanDetail()
            ?.replace('-', ' ')
            ?: "Not scheduled"
        ProviderOutcomeKind.TIMEOUT -> listOfNotNull(
            cleanDetail() ?: "No response",
            latency.takeIf { health.lastLatencyMs > 0L },
        ).joinToString(" · ")
        ProviderOutcomeKind.HTTP_ERROR, ProviderOutcomeKind.NETWORK_ERROR -> {
            listOfNotNull(
                cleanDetail(),
                latency.takeIf { health.lastLatencyMs > 0L },
            ).joinToString(" · ").takeIf { it.isNotBlank() }
        }
        null -> null
    }
}

private fun formatScraperLatency(ms: Long): String =
    if (ms < 1_000L) "${ms.coerceAtLeast(0L)}ms"
    else String.format(Locale.US, "%.1fs", ms / 1_000.0)

@Composable
private fun ScraperBadge(text: String, color: androidx.compose.ui.graphics.Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.18f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun InstalledSourceCard(
    icon: ImageVector,
    source: NativeSourceInfo,
    statusText: String,
    isHealthy: Boolean?,
    isTesting: Boolean,
    onTest: (() -> Unit)?,
    onRemove: () -> Unit,
) {
    val testBtnReq = remember(source.id) { FocusRequester() }
    val removeBtnReq = remember(source.id) { FocusRequester() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .clip(SourcesCardShape)
            .background(SourcesCardBg)
            .border(1.dp, SourcesCardBorder, SourcesCardShape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = StreamFlowColors.Primary,
                modifier = Modifier.size(24.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = source.name,
                    color = StreamFlowColors.OnBackground,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = source.playlistUrl,
                    color = StreamFlowColors.Muted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isTesting) {
                CircularProgressIndicator(
                    color = StreamFlowColors.Primary,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp),
                )
            } else if (isHealthy != null) {
                Icon(
                    imageVector = if (isHealthy) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                    contentDescription = null,
                    tint = if (isHealthy) StreamFlowColors.Primary else StreamFlowColors.Danger,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Text(
            text = statusText,
            color = if (isHealthy == false) StreamFlowColors.Danger else StreamFlowColors.Muted,
            fontSize = 12.sp,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onTest != null) {
                UniversalActionButton(
                    label = if (isTesting) "Testing…" else "Test",
                    icon = Icons.Filled.Refresh,
                    onClick = { if (!isTesting) onTest() },
                    modifier = Modifier
                        .focusRequester(testBtnReq)
                        .onPreviewKeyEvent { ev ->
                            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (ev.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                    runCatching { removeBtnReq.requestFocus() }
                                    true
                                }
                                else -> false
                            }
                        },
                )
            }
            UniversalActionButton(
                label = "Remove",
                icon = Icons.Filled.Delete,
                onClick = onRemove,
                modifier = Modifier
                    .focusRequester(removeBtnReq)
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (ev.nativeKeyEvent.keyCode) {
                            KeyEvent.KEYCODE_DPAD_LEFT -> {
                                if (onTest != null) {
                                    runCatching { testBtnReq.requestFocus() }
                                    true
                                } else {
                                    false
                                }
                            }
                            KeyEvent.KEYCODE_DPAD_RIGHT -> true
                            else -> false
                        }
                    },
            )
        }
    }
}

@Composable
private fun SourcesUrlDialog(
    title: String,
    description: String,
    urlLabel: String,
    allowStremioScheme: Boolean,
    confirmLabel: String,
    showNameField: Boolean = true,
    onDismiss: () -> Unit,
    onSave: (name: String, url: String) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .widthIn(min = 320.dp, max = 520.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF2B2B32), Color(0xFF17171C)),
                    ),
                )
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp))
                .padding(24.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = title,
                    color = StreamFlowColors.OnBackground,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = description,
                    color = StreamFlowColors.Muted,
                    fontSize = 13.sp,
                )
                if (showNameField) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Custom Name (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        url = it
                        error = null
                    },
                    label = { Text(urlLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let { message ->
                    Text(text = message, color = StreamFlowColors.Danger, fontSize = 12.sp)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                ) {
                    UniversalActionButton(label = "Cancel", onClick = onDismiss)
                    UniversalActionButton(
                        label = confirmLabel,
                        isPrimary = true,
                        onClick = {
                            val trimmed = url.trim()
                            val isStremio = allowStremioScheme && trimmed.startsWith("stremio://", ignoreCase = true)
                            val normalized = if (isStremio) {
                                trimmed
                            } else {
                                (UrlValidator.validateAndNormalize(trimmed) as? UrlValidationResult.Valid)?.normalizedUrl
                            }
                            if (normalized == null) {
                                error = if (allowStremioScheme) {
                                    "Enter a valid http://, https://, or stremio:// URL."
                                } else {
                                    "Enter a valid http:// or https:// URL."
                                }
                            } else {
                                onSave(name.trim(), normalized)
                            }
                        },
                    )
                }
            }
        }
    }
}
