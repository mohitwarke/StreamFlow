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
            // Lean decoded-poster cache on <= 2.5 GB RAM TVs (Hisense A71F) to reduce memory pressure
            // while still keeping visible carousels hot with zero re-decode stutter.
            DeviceMemoryTier.LOW_RAM -> 16 * 1024 * 1024
            DeviceMemoryTier.STANDARD -> 36 * 1024 * 1024
        }

    val coilDiskCacheBytes: Long
        get() = when (tier) {
            DeviceMemoryTier.LOW_RAM -> 48L * 1024 * 1024
            DeviceMemoryTier.STANDARD -> 128L * 1024 * 1024
        }

    val aggressiveGpuSaver: Boolean
        get() = tier == DeviceMemoryTier.LOW_RAM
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
