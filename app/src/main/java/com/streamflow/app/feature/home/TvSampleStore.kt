package com.streamflow.app.feature.home

import com.streamflow.app.core.common.UrlValidator
import com.streamflow.app.data.model.BrowserPreferences
import com.streamflow.app.data.model.HistoryEntry
import com.streamflow.app.data.model.UserAgentMode
import com.streamflow.app.data.model.WebsiteCategory
import com.streamflow.app.data.model.WebsiteItem
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class TvUiState(
    val websites: List<WebsiteItem> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
    val preferences: BrowserPreferences = BrowserPreferences(),
    val statusMessage: String? = null,
) {
    val recentlyVisited: List<WebsiteItem>
        get() = websites
            .filter { it.lastVisitedAt != null }
            .sortedByDescending { it.lastVisitedAt }

    val favorites: List<WebsiteItem>
        get() = websites.filter { it.isFavorite }

    val streamingWebsites: List<WebsiteItem>
        get() = websites.filter {
            it.category == WebsiteCategory.STREAMING || it.category == WebsiteCategory.LIVE_TV
        }
}

/**
 * In-memory state holder for Phase 2 Android TV UI prototyping.
 * Replaced by Room + DataStore repositories in Phase 3 without changing TV screen contracts.
 */
class TvSampleStore {

    private val _uiState = MutableStateFlow(createInitialState())
    val uiState: StateFlow<TvUiState> = _uiState.asStateFlow()

    fun addWebsite(
        name: String,
        normalizedUrl: String,
        category: WebsiteCategory,
        isFavorite: Boolean,
    ) {
        val accentPalette = listOf(
            0xFF1E3A5F,
            0xFF3B1D5E,
            0xFF14453D,
            0xFF5C2D16,
            0xFF1E3A8A,
            0xFF4C1D3D,
        )
        val item = WebsiteItem(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { UrlValidator.extractDisplayHost(normalizedUrl) },
            url = normalizedUrl,
            category = category,
            isFavorite = isFavorite,
            accentColorHex = accentPalette[(_uiState.value.websites.size) % accentPalette.size],
            faviconUrl = UrlValidator.buildFaviconUrl(normalizedUrl),
            isPreloaded = false,
        )
        _uiState.update { state ->
            state.copy(
                websites = listOf(item) + state.websites,
                statusMessage = "Added ${item.name}",
            )
        }
    }

    fun updateWebsite(
        id: String,
        name: String,
        normalizedUrl: String,
        category: WebsiteCategory,
        isFavorite: Boolean,
    ) {
        _uiState.update { state ->
            state.copy(
                websites = state.websites.map { site ->
                    if (site.id == id) {
                        site.copy(
                            name = name.trim().ifEmpty { UrlValidator.extractDisplayHost(normalizedUrl) },
                            url = normalizedUrl,
                            category = category,
                            isFavorite = isFavorite,
                            faviconUrl = UrlValidator.buildFaviconUrl(normalizedUrl),
                        )
                    } else {
                        site
                    }
                },
                statusMessage = "Updated ${name.trim()}",
            )
        }
    }

    fun deleteWebsite(id: String) {
        _uiState.update { state ->
            val target = state.websites.find { it.id == id }
            state.copy(
                websites = state.websites.filterNot { it.id == id },
                statusMessage = target?.let { "Removed ${it.name}" },
            )
        }
    }

    fun toggleFavorite(id: String) {
        _uiState.update { state ->
            var message: String? = null
            val updated = state.websites.map { site ->
                if (site.id == id) {
                    val nextFav = !site.isFavorite
                    message = if (nextFav) "Added ${site.name} to Favorites" else "Removed ${site.name} from Favorites"
                    site.copy(isFavorite = nextFav)
                } else {
                    site
                }
            }
            state.copy(websites = updated, statusMessage = message)
        }
    }

    fun recordVisit(website: WebsiteItem) {
        val now = System.currentTimeMillis()
        val entry = HistoryEntry(
            id = UUID.randomUUID().toString(),
            websiteId = website.id,
            title = website.name,
            url = website.url,
            visitedAt = now,
        )
        _uiState.update { state ->
            state.copy(
                websites = state.websites.map { site ->
                    if (site.id == website.id) site.copy(lastVisitedAt = now) else site
                },
                history = listOf(entry) + state.history,
                statusMessage = "Browser launches ${website.name} in Phase 4",
            )
        }
    }

    fun clearHistory() {
        _uiState.update { state ->
            state.copy(
                websites = state.websites.map { it.copy(lastVisitedAt = null) },
                history = emptyList(),
                statusMessage = "Browsing history cleared",
            )
        }
    }

    fun toggleUserAgentMode() {
        _uiState.update { state ->
            val next = when (state.preferences.userAgentMode) {
                UserAgentMode.DESKTOP -> UserAgentMode.MOBILE
                UserAgentMode.MOBILE -> UserAgentMode.DESKTOP
            }
            state.copy(
                preferences = state.preferences.copy(userAgentMode = next),
                statusMessage = "User-Agent set to ${next.label}",
            )
        }
    }

    fun toggleBlockPopups() {
        _uiState.update { state ->
            val next = !state.preferences.blockPopups
            state.copy(
                preferences = state.preferences.copy(blockPopups = next),
                statusMessage = if (next) "Pop-up & redirect blocking enabled" else "Pop-up blocking disabled",
            )
        }
    }

    fun toggleClearCacheOnExit() {
        _uiState.update { state ->
            val next = !state.preferences.clearCacheOnExit
            state.copy(
                preferences = state.preferences.copy(clearCacheOnExit = next),
                statusMessage = if (next) "Clear cache on exit enabled" else "Clear cache on exit disabled",
            )
        }
    }

    fun postStatusMessage(message: String) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    companion object {
        private fun createInitialState(): TvUiState {
            val now = System.currentTimeMillis()
            val sampleWebsites = listOf(
                WebsiteItem(
                    id = "site-cinejoy",
                    name = "CineJoy",
                    url = "https://cinejoy.pk/",
                    category = WebsiteCategory.STREAMING,
                    isFavorite = true,
                    lastVisitedAt = now - 10 * 60_000L,
                    accentColorHex = 0xFF1D4ED8,
                    isPreloaded = true,
                ),
                WebsiteItem(
                    id = "site-youtube",
                    name = "YouTube",
                    url = "https://www.youtube.com/",
                    category = WebsiteCategory.STREAMING,
                    isFavorite = true,
                    lastVisitedAt = now - 45 * 60_000L,
                    accentColorHex = 0xFF7F1D1D,
                    isPreloaded = true,
                ),
                WebsiteItem(
                    id = "site-tubi",
                    name = "Tubi",
                    url = "https://tubitv.com/",
                    category = WebsiteCategory.STREAMING,
                    isFavorite = true,
                    lastVisitedAt = now - 3 * 3_600_000L,
                    accentColorHex = 0xFF581C87,
                    isPreloaded = true,
                ),
                WebsiteItem(
                    id = "site-pluto",
                    name = "Pluto TV",
                    url = "https://pluto.tv/",
                    category = WebsiteCategory.LIVE_TV,
                    isFavorite = false,
                    lastVisitedAt = now - 8 * 3_600_000L,
                    accentColorHex = 0xFF1E3A5F,
                    isPreloaded = true,
                ),
                WebsiteItem(
                    id = "site-plex",
                    name = "Plex Watch Free",
                    url = "https://watch.plex.tv/",
                    category = WebsiteCategory.STREAMING,
                    isFavorite = false,
                    lastVisitedAt = null,
                    accentColorHex = 0xFF713F12,
                    isPreloaded = true,
                ),
                WebsiteItem(
                    id = "site-twitch",
                    name = "Twitch",
                    url = "https://www.twitch.tv/",
                    category = WebsiteCategory.LIVE_TV,
                    isFavorite = false,
                    lastVisitedAt = null,
                    accentColorHex = 0xFF4C1D95,
                    isPreloaded = true,
                ),
                WebsiteItem(
                    id = "site-crunchyroll",
                    name = "Crunchyroll",
                    url = "https://www.crunchyroll.com/",
                    category = WebsiteCategory.ANIME,
                    isFavorite = false,
                    lastVisitedAt = null,
                    accentColorHex = 0xFF7C2D12,
                    isPreloaded = true,
                ),
                WebsiteItem(
                    id = "site-vimeo",
                    name = "Vimeo",
                    url = "https://vimeo.com/",
                    category = WebsiteCategory.STREAMING,
                    isFavorite = false,
                    lastVisitedAt = null,
                    accentColorHex = 0xFF0C4A6E,
                    isPreloaded = true,
                ),
            )

            val sampleHistory = listOf(
                HistoryEntry(
                    id = "hist-1",
                    websiteId = "site-cinejoy",
                    title = "CineJoy",
                    url = "https://cinejoy.pk/",
                    visitedAt = now - 10 * 60_000L,
                ),
                HistoryEntry(
                    id = "hist-2",
                    websiteId = "site-youtube",
                    title = "YouTube",
                    url = "https://www.youtube.com/",
                    visitedAt = now - 45 * 60_000L,
                ),
                HistoryEntry(
                    id = "hist-3",
                    websiteId = "site-tubi",
                    title = "Tubi",
                    url = "https://tubitv.com/",
                    visitedAt = now - 3 * 3_600_000L,
                ),
                HistoryEntry(
                    id = "hist-4",
                    websiteId = "site-pluto",
                    title = "Pluto TV",
                    url = "https://pluto.tv/",
                    visitedAt = now - 8 * 3_600_000L,
                ),
            )

            return TvUiState(
                websites = sampleWebsites,
                history = sampleHistory,
            )
        }
    }
}
