package com.streamflow.app.data.model

import com.streamflow.app.core.common.UrlValidator

data class HistoryEntry(
    val id: String,
    val websiteId: String?,
    val title: String,
    val url: String,
    val visitedAt: Long,
) {
    val displayHost: String
        get() = UrlValidator.extractDisplayHost(url)
}
