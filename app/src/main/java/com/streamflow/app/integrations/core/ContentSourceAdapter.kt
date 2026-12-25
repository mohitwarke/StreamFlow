package com.streamflow.app.integrations.core

/**
 * Modular adapter contract for legitimate native content sources (open APIs, documented feeds,
 * personal media servers, or user-supplied M3U/JSON catalogs).
 * Unsupported operations return empty/null gracefully and fall back to WebView mode.
 */
interface ContentSourceAdapter {
    val sourceId: String
    val displayName: String
    val capabilities: SourceCapabilities

    suspend fun initialize(): Result<Unit> = Result.success(Unit)
    suspend fun getMovies(page: Int = 1): Result<List<StreamContent>> = Result.success(emptyList())
    suspend fun getSeries(page: Int = 1): Result<List<StreamContent>> = Result.success(emptyList())
    suspend fun search(query: String, page: Int = 1): Result<List<StreamContent>> = Result.success(emptyList())
    suspend fun getDetails(contentId: String): Result<StreamContent?> = Result.success(null)
    suspend fun resolvePlayback(contentId: String): Result<PlaybackSource?> = Result.success(null)
}
