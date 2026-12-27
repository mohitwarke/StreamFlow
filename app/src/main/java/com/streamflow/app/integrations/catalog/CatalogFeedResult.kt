package com.streamflow.app.integrations.catalog

import com.streamflow.app.integrations.core.StreamContent

data class CatalogFeedResult(
    val items: List<StreamContent>,
    val page: Int = 1,
    val hasNextPage: Boolean = false,
    val sourceId: String,
    val errorMessage: String? = null,
)
