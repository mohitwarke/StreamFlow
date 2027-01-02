package com.streamflow.app.core.common

import android.content.Context
import com.streamflow.app.BuildConfig
import com.streamflow.app.core.backup.BackupRepository
import com.streamflow.app.core.backup.LocalBackupRepository
import com.streamflow.app.core.database.StreamFlowDatabase
import com.streamflow.app.core.datastore.PreferencesDataStore
import com.streamflow.app.data.repository.LocalNativeCatalogRepository
import com.streamflow.app.data.repository.LocalPreferencesRepository
import com.streamflow.app.data.repository.LocalWebsiteRepository
import com.streamflow.app.data.repository.NativeCatalogRepository
import com.streamflow.app.data.repository.PreferencesRepository
import com.streamflow.app.data.repository.WebsiteRepository
import com.streamflow.app.integrations.plugins.CloudStreamPluginRuntime
import com.streamflow.app.integrations.plugins.PluginKind
import com.streamflow.app.integrations.plugins.PluginManager
import com.streamflow.app.integrations.plugins.PluginRuntime
import com.streamflow.app.integrations.plugins.QuickJsPluginRuntime
import com.streamflow.app.integrations.trakt.TraktManager
import com.streamflow.app.playback.PlaybackManager
import com.streamflow.app.playback.ProviderHealthTracker
import com.streamflow.app.playback.SourceResolver
import java.io.File

class AppContainer(context: Context) {

    val appContext: Context = context.applicationContext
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

    val pluginManager: PluginManager by lazy {
        val runtimes: Map<PluginKind, PluginRuntime> = mapOf(
            PluginKind.QUICKJS to QuickJsPluginRuntime(),
            PluginKind.CLOUDSTREAM to CloudStreamPluginRuntime(appContext),
        )
        PluginManager(
            storageDir = File(appContext.filesDir, "plugins"),
            runtimes = runtimes,
            readPersistedState = { preferencesDataStore.getPluginStateJson() },
            writePersistedState = { raw -> preferencesDataStore.setPluginStateJson(raw) },
        )
    }

    val performanceProfile: DevicePerformanceProfile by lazy {
        DevicePerformanceDetector.detect(appContext)
    }

    val nativeCatalogRepository: NativeCatalogRepository by lazy {
        val profile = performanceProfile
        LocalNativeCatalogRepository(
            watchlistDao = database.watchlistDao(),
            nativeSourceDao = database.nativeSourceDao(),
            pluginManager = pluginManager,
            scraperConcurrency = profile.scraperConcurrency,
            pluginConcurrency = profile.pluginConcurrency,
            sourceResolver = SourceResolver(
                maxConcurrency = profile.scraperConcurrency,
                maxPluginConcurrency = profile.pluginConcurrency,
                health = ProviderHealthTracker.shared,
            ),
        )
    }

    val playbackManager: PlaybackManager by lazy {
        PlaybackManager()
    }

    val networkConnectivityObserver: NetworkConnectivityObserver by lazy {
        NetworkConnectivityObserver(appContext)
    }

    val traktManager: TraktManager by lazy {
        TraktManager(preferencesRepository = preferencesRepository)
    }

    val backupRepository: BackupRepository by lazy {
        LocalBackupRepository(
            websiteDao = database.websiteDao(),
            historyDao = database.historyDao(),
            playbackProgressDao = database.playbackProgressDao(),
            watchlistDao = database.watchlistDao(),
            nativeSourceDao = database.nativeSourceDao(),
            preferencesDataStore = preferencesDataStore,
            appVersion = BuildConfig.VERSION_NAME,
        )
    }
}
