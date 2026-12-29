package com.streamflow.app

import android.app.Application
import android.content.ComponentCallbacks2
import coil.Coil
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.streamflow.app.core.common.AppContainer
import com.streamflow.app.core.common.DevicePerformanceDetector
import com.streamflow.app.core.common.DevicePerformanceProfile

class StreamFlowApp : Application(), ImageLoaderFactory {

    val performanceProfile: DevicePerformanceProfile by lazy {
        DevicePerformanceDetector.detect(this)
    }

    val appContainer: AppContainer by lazy { AppContainer(this) }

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

