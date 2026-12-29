package com.streamflow.app.playback

import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import androidx.tvprovider.media.tv.TvContractCompat
import androidx.tvprovider.media.tv.WatchNextProgram
import com.streamflow.app.MainActivity
import com.streamflow.app.core.common.DeviceFormFactor
import com.streamflow.app.core.common.detectDeviceFormFactor
import com.streamflow.app.data.model.PlaybackProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Publishes Continue Watching entries to the Android TV system Watch Next row via
 * [TvContractCompat.WatchNextPrograms]. Every system call is best-effort and guarded so
 * devices/launchers without a TV provider can never crash playback or app startup.
 */
object WatchNextPublisher {
    private const val MAX_PROGRAMS = 12

    data class Entry(
        val mediaKey: String,
        val title: String,
        val description: String,
        val posterUrl: String?,
        val positionMs: Long,
        val durationMs: Long,
        val updatedAt: Long,
        val isNextEpisode: Boolean,
        val isSeries: Boolean,
    )

    fun fromProgress(items: List<PlaybackProgress>): List<Entry> {
        return items
            .filter { it.mediaKey.isNotBlank() && it.title.isNotBlank() }
            .take(MAX_PROGRAMS)
            .map { item ->
                Entry(
                    mediaKey = item.mediaKey,
                    title = item.title,
                    description = if (item.isNextEpisode) "Up Next" else "Continue Watching",
                    posterUrl = null,
                    positionMs = item.positionMs,
                    durationMs = item.durationMs,
                    updatedAt = item.updatedAt,
                    isNextEpisode = item.isNextEpisode,
                    isSeries = item.isNextEpisode || item.seasonNumber != null || item.episodeNumber != null,
                )
            }
    }

    suspend fun sync(context: Context, entries: List<Entry>) {
        if (detectDeviceFormFactor(context) != DeviceFormFactor.TV) return
        withContext(Dispatchers.IO) {
            runCatching { syncInternal(context.applicationContext, entries.take(MAX_PROGRAMS)) }
        }
    }

    @SuppressLint("RestrictedApi")
    private fun syncInternal(context: Context, entries: List<Entry>) {
        val resolver = context.contentResolver
        val collection = TvContractCompat.WatchNextPrograms.CONTENT_URI
        val packageColumn = TvContractCompat.WatchNextPrograms.COLUMN_PACKAGE_NAME
        val providerIdColumn = TvContractCompat.WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID

        val existing = HashMap<String, Long>()
        val staleIds = ArrayList<Long>()
        resolver.query(
            collection,
            arrayOf(TvContractCompat.WatchNextPrograms._ID, providerIdColumn),
            "$packageColumn = ?",
            arrayOf(context.packageName),
            null,
        )?.use { cursor ->
            val idIndex = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms._ID)
            val providerIndex = cursor.getColumnIndex(providerIdColumn)
            if (idIndex >= 0 && providerIndex >= 0) {
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idIndex)
                    val providerId = cursor.getString(providerIndex)
                    if (providerId.isNullOrBlank()) staleIds.add(id) else existing[providerId] = id
                }
            }
        }

        val wantedKeys = entries.mapTo(HashSet()) { it.mediaKey }
        existing.forEach { (key, id) ->
            if (key !in wantedKeys) staleIds.add(id)
        }
        staleIds.forEach { id ->
            runCatching {
                resolver.delete(ContentUris.withAppendedId(collection, id), null, null)
            }
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        entries.forEach { entry ->
            val program = WatchNextProgram.Builder()
                .setWatchNextType(
                    if (entry.isNextEpisode) {
                        TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_NEXT
                    } else {
                        TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE
                    },
                )
                .setLastEngagementTimeUtcMillis(entry.updatedAt.takeIf { it > 0L } ?: System.currentTimeMillis())
                .setInternalProviderId(entry.mediaKey)
                .setTitle(entry.title.take(120))
                .setDescription(entry.description)
                .setType(
                    if (entry.isSeries) {
                        TvContractCompat.WatchNextPrograms.TYPE_TV_EPISODE
                    } else {
                        TvContractCompat.WatchNextPrograms.TYPE_MOVIE
                    },
                )
                .setPosterArtAspectRatio(TvContractCompat.WatchNextPrograms.ASPECT_RATIO_MOVIE_POSTER)
                .setDurationMillis(entry.durationMs.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt())
                .setLastPlaybackPositionMillis(entry.positionMs.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt())
                .setIntent(launchIntent)
                .build()
            val values = program.toContentValues()
            values.put(packageColumn, context.packageName)
            entry.posterUrl?.takeIf { it.startsWith("http") }?.let { url ->
                runCatching { values.put(TvContractCompat.WatchNextPrograms.COLUMN_POSTER_ART_URI, url.toUri().toString()) }
            }
            runCatching {
                val existingId = existing[entry.mediaKey]
                if (existingId != null) {
                    resolver.update(ContentUris.withAppendedId(collection, existingId), values, null, null)
                } else {
                    resolver.insert(collection, values)
                }
            }
        }
    }
}
