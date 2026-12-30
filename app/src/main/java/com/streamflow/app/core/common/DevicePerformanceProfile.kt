package com.streamflow.app.core.common

import android.app.ActivityManager
import android.content.Context

enum class DeviceMemoryTier(val label: String) {
    LOW_RAM("Low-RAM Optimized"),
    STANDARD("Standard"),
}

data class DevicePerformanceProfile(
    val totalRamMb: Long,
    val tier: DeviceMemoryTier,
) {
    val coilMemoryCacheBytes: Int
        get() = when (tier) {
            // Live Hisense A71F profiling showed total PSS at ~52 MB, while 3 Hero w1280 ARGB_8888
            // backdrops (~11 MB) previously left <5 MB for posters and caused frequent re-decode thrashing.
            DeviceMemoryTier.LOW_RAM -> 32 * 1024 * 1024
            DeviceMemoryTier.STANDARD -> 48 * 1024 * 1024
        }

    val coilDiskCacheBytes: Long
        get() = when (tier) {
            DeviceMemoryTier.LOW_RAM -> 64L * 1024 * 1024
            DeviceMemoryTier.STANDARD -> 128L * 1024 * 1024
        }

    val aggressiveGpuSaver: Boolean
        get() = tier == DeviceMemoryTier.LOW_RAM

    val scraperConcurrency: Int
        get() = when (tier) {
            // Paired with fast-first/priority ordering in SourceResolver to avoid heavy-provider starvation.
            DeviceMemoryTier.LOW_RAM -> 6
            DeviceMemoryTier.STANDARD -> 10
        }

    val pluginConcurrency: Int
        get() = when (tier) {
            DeviceMemoryTier.LOW_RAM -> 1
            DeviceMemoryTier.STANDARD -> 2
        }
}

object DevicePerformanceDetector {

    private const val LOW_RAM_THRESHOLD_MB = 2560L

    fun detect(context: Context): DevicePerformanceProfile {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memoryInfo)

        val totalRamMb = (memoryInfo.totalMem / (1024L * 1024L)).coerceAtLeast(0L)
        val isLowRam = (activityManager?.isLowRamDevice == true) ||
            (totalRamMb in 1..LOW_RAM_THRESHOLD_MB)

        return DevicePerformanceProfile(
            totalRamMb = totalRamMb,
            tier = if (isLowRam) DeviceMemoryTier.LOW_RAM else DeviceMemoryTier.STANDARD,
        )
    }
}
