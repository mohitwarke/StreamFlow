package com.streamflow.app

import android.app.Application
import android.content.ComponentCallbacks2
import androidx.core.content.edit
import coil.Coil
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.streamflow.app.core.common.AppContainer
import com.streamflow.app.core.common.DevicePerformanceDetector
import com.streamflow.app.core.common.DevicePerformanceProfile
import com.streamflow.app.integrations.providers.TmdbCatalogClient

class StreamFlowApp : Application(), ImageLoaderFactory {

    val performanceProfile: DevicePerformanceProfile by lazy {
        DevicePerformanceDetector.detect(this)
    }

    val appContainer: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        val prefs = getSharedPreferences("streamflow_artwork_cache", MODE_PRIVATE)
        TmdbCatalogClient.bindArtworkCachePersistence(
            initialJson = prefs.getString("tmdb_artwork_v1", null),
            debounceMs = 1_500L,
            onSaveJson = { serialized ->
                prefs.edit { putString("tmdb_artwork_v1", serialized) }
            },
        )
    }

    override fun newImageLoader(): ImageLoader {
        val profile = performanceProfile
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    // Scales down automatically on <= 2.5 GB RAM TVs (Hisense A71F)
                    .maxSizeBytes(profile.coilMemoryCacheBytes)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(profile.coilDiskCacheBytes)
                    .build()
            }
            .allowHardware(true)
            // Decode in full ARGB_8888: RGB565 caused visible banding/softness on low-RAM TVs.
            .respectCacheHeaders(false)
            .crossfade(false)
            .build()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            Coil.imageLoader(this).memoryCache?.clear()
        }
    }
}

