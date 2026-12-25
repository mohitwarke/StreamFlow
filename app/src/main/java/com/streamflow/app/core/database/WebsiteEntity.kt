package com.streamflow.app.core.database

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.streamflow.app.data.model.UserAgentMode
import com.streamflow.app.data.model.WebsiteCategory
import com.streamflow.app.data.model.WebsiteItem
import com.streamflow.app.data.model.WebsiteRenderMode

@Entity(tableName = "websites")
data class WebsiteEntity(
    @PrimaryKey val id: String,
    val name: String,
    val url: String,
    val category: String,
    val isFavorite: Boolean,
    val lastVisitedAt: Long?,
    val accentColorHex: Long,
    val faviconUrl: String?,
    val isPreloaded: Boolean,
    val createdAt: Long,
    val preferredUserAgent: String? = null,
    val renderMode: String = WebsiteRenderMode.LITE_WEB.name,
)

fun WebsiteEntity.toModel(): WebsiteItem {
    val resolvedCategory = WebsiteCategory.entries.find { it.name == category } ?: WebsiteCategory.CUSTOM
    val resolvedUa = preferredUserAgent?.let { name ->
        UserAgentMode.entries.find { it.name == name }
    }
    val resolvedRenderMode = WebsiteRenderMode.entries.find { it.name == renderMode }
        ?: WebsiteRenderMode.LITE_WEB
    return WebsiteItem(
        id = id,
        name = name,
        url = url,
        category = resolvedCategory,
        isFavorite = isFavorite,
        lastVisitedAt = lastVisitedAt,
        accentColorHex = accentColorHex,
        faviconUrl = faviconUrl,
        isPreloaded = isPreloaded,
        preferredUserAgent = resolvedUa,
        renderMode = resolvedRenderMode,
    )
}

fun WebsiteItem.toEntity(createdAt: Long = System.currentTimeMillis()): WebsiteEntity {
    return WebsiteEntity(
        id = id,
        name = name,
        url = url,
        category = category.name,
        isFavorite = isFavorite,
        lastVisitedAt = lastVisitedAt,
        accentColorHex = accentColorHex,
        faviconUrl = faviconUrl,
        isPreloaded = isPreloaded,
        createdAt = createdAt,
        preferredUserAgent = preferredUserAgent?.name,
        renderMode = renderMode.name,
    )
}
