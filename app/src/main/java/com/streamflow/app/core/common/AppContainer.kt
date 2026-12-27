package com.streamflow.app.core.common

import android.content.Context
import com.streamflow.app.core.database.StreamFlowDatabase
import com.streamflow.app.core.datastore.PreferencesDataStore
import com.streamflow.app.data.repository.LocalNativeCatalogRepository
import com.streamflow.app.data.repository.LocalPreferencesRepository
import com.streamflow.app.data.repository.LocalWebsiteRepository
import com.streamflow.app.data.repository.NativeCatalogRepository
import com.streamflow.app.data.repository.PreferencesRepository
import com.streamflow.app.data.repository.WebsiteRepository
import com.streamflow.app.playback.PlaybackManager

class AppContainer(context: Context) {

    private val appContext = context.applicationContext
    private val defaultFormFactor = detectDeviceFormFactor(appContext)

    val database: StreamFlowDatabase by lazy {
        StreamFlowDatabase.create(appContext)
    }

    val preferencesDataStore: PreferencesDataStore by lazy {
        PreferencesDataStore(
            context = appContext,
            defaultFormFactor = defaultFormFactor,
        )
    }

    val websiteRepository: WebsiteRepository by lazy {
        LocalWebsiteRepository(
            websiteDao = database.websiteDao(),
            historyDao = database.historyDao(),
            playbackProgressDao = database.playbackProgressDao(),
            seedStateStore = preferencesDataStore,
        )
    }

    val preferencesRepository: PreferencesRepository by lazy {
        LocalPreferencesRepository(preferencesDataStore)
    }

    val nativeCatalogRepository: NativeCatalogRepository by lazy {
        LocalNativeCatalogRepository(
            watchlistDao = database.watchlistDao(),
            nativeSourceDao = database.nativeSourceDao(),
        )
    }

    val playbackManager: PlaybackManager by lazy {
        PlaybackManager()
    }
}
