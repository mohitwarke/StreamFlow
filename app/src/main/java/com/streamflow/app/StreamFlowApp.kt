package com.streamflow.app

import android.app.Application
import android.content.ComponentCallbacks2

class StreamFlowApp : Application() {

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            // Phase 2/4: Trim Coil image cache and non-essential browser caches under 2 GB RAM pressure.
        }
    }
}
