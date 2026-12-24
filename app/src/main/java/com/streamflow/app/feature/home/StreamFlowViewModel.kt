package com.streamflow.app.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.streamflow.app.core.common.AppContainer
import com.streamflow.app.data.model.AppThemeMode
import com.streamflow.app.data.model.BrowserPreferences
import com.streamflow.app.data.model.HistoryEntry
import com.streamflow.app.data.model.UserAgentMode
import com.streamflow.app.data.model.WebsiteCategory
import com.streamflow.app.data.model.WebsiteItem
import com.streamflow.app.data.repository.PreferencesRepository
import com.streamflow.app.data.repository.WebsiteRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class StreamFlowUiState(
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

class StreamFlowViewModel(
    private val websiteRepository: WebsiteRepository,
    private val preferencesRepository: PreferencesRepository,
) : ViewModel() {

    private val statusMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<StreamFlowUiState> = combine(
        websiteRepository.observeWebsites(),
        websiteRepository.observeHistory(),
        preferencesRepository.observePreferences(),
        statusMessage,
    ) { websites, history, preferences, message ->
        StreamFlowUiState(
            websites = websites,
            history = history,
            preferences = preferences,
            statusMessage = message,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = StreamFlowUiState(),
    )

    init {
        viewModelScope.launch {
            websiteRepository.ensurePreloadedWebsites()
        }
    }

    fun addWebsite(
        name: String,
        rawUrl: String,
        category: WebsiteCategory,
        isFavorite: Boolean,
        preferredUserAgent: UserAgentMode? = null,
    ) {
        viewModelScope.launch {
            websiteRepository.addWebsite(
                name = name,
                rawUrl = rawUrl,
                category = category,
                isFavorite = isFavorite,
                preferredUserAgent = preferredUserAgent,
            ).onSuccess { added ->
                statusMessage.value = "Added ${added.name}"
            }.onFailure { error ->
                statusMessage.value = error.message ?: "Unable to add website"
            }
        }
    }

    fun updateWebsite(
        id: String,
        name: String,
        rawUrl: String,
        category: WebsiteCategory,
        isFavorite: Boolean,
        preferredUserAgent: UserAgentMode? = null,
    ) {
        viewModelScope.launch {
            websiteRepository.updateWebsite(
                id = id,
                name = name,
                rawUrl = rawUrl,
                category = category,
                isFavorite = isFavorite,
                preferredUserAgent = preferredUserAgent,
            ).onSuccess { updated ->
                statusMessage.value = "Updated ${updated.name}"
            }.onFailure { error ->
                statusMessage.value = error.message ?: "Unable to update website"
            }
        }
    }

    fun deleteWebsite(website: WebsiteItem) {
        viewModelScope.launch {
            websiteRepository.deleteWebsite(website.id)
            statusMessage.value = "Removed ${website.name}"
        }
    }

    fun toggleFavorite(website: WebsiteItem) {
        viewModelScope.launch {
            val nextFav = !website.isFavorite
            websiteRepository.setFavorite(website.id, nextFav)
            statusMessage.value = if (nextFav) {
                "Added ${website.name} to Favorites"
            } else {
                "Removed ${website.name} from Favorites"
            }
        }
    }

    fun recordVisit(website: WebsiteItem) {
        viewModelScope.launch {
            websiteRepository.recordVisit(
                websiteId = website.id,
                title = website.name,
                url = website.url,
            )
        }
    }

    fun recordPageVisit(websiteId: String?, title: String, url: String) {
        viewModelScope.launch {
            websiteRepository.recordVisit(
                websiteId = websiteId,
                title = title,
                url = url,
            )
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            websiteRepository.clearHistory()
            statusMessage.value = "Browsing history cleared"
        }
    }

    fun toggleUserAgentMode() {
        viewModelScope.launch {
            val next = when (uiState.value.preferences.userAgentMode) {
                UserAgentMode.DESKTOP -> UserAgentMode.MOBILE
                UserAgentMode.MOBILE -> UserAgentMode.DESKTOP
            }
            preferencesRepository.setUserAgentMode(next)
            statusMessage.value = "User-Agent set to ${next.label}"
        }
    }

    fun toggleBlockPopups() {
        viewModelScope.launch {
            val next = !uiState.value.preferences.blockPopups
            preferencesRepository.setBlockPopups(next)
            statusMessage.value = if (next) {
                "Pop-up & redirect blocking enabled"
            } else {
                "Pop-up blocking disabled"
            }
        }
    }

    fun toggleClearCacheOnExit() {
        viewModelScope.launch {
            val next = !uiState.value.preferences.clearCacheOnExit
            preferencesRepository.setClearCacheOnExit(next)
            statusMessage.value = if (next) {
                "Clear cache on exit enabled"
            } else {
                "Clear cache on exit disabled"
            }
        }
    }

    fun toggleTvPerformanceMode() {
        viewModelScope.launch {
            val next = !uiState.value.preferences.tvPerformanceMode
            preferencesRepository.setTvPerformanceMode(next)
            statusMessage.value = if (next) {
                "TV Performance Mode enabled (reduces GPU blur/animation load)"
            } else {
                "TV Performance Mode disabled"
            }
        }
    }

    fun toggleThemeMode() {
        viewModelScope.launch {
            val next = when (uiState.value.preferences.themeMode) {
                AppThemeMode.AMOLED_BLACK -> AppThemeMode.DARK_SLATE
                AppThemeMode.DARK_SLATE -> AppThemeMode.AMOLED_BLACK
            }
            preferencesRepository.setThemeMode(next)
            statusMessage.value = "Theme set to ${next.label}"
        }
    }

    fun postStatusMessage(message: String) {
        statusMessage.value = message
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    class Factory(private val appContainer: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return StreamFlowViewModel(
                websiteRepository = appContainer.websiteRepository,
                preferencesRepository = appContainer.preferencesRepository,
            ) as T
        }
    }
}
