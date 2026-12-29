package com.streamflow.app.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        WebsiteEntity::class,
        HistoryEntity::class,
        PlaybackProgressEntity::class,
        WatchlistEntity::class,
        NativeSourceEntity::class,
    ],
    version = 5,
    exportSchema = false,
)
abstract class StreamFlowDatabase : RoomDatabase() {

    abstract fun websiteDao(): WebsiteDao
    abstract fun historyDao(): HistoryDao
    abstract fun playbackProgressDao(): PlaybackProgressDao
    abstract fun watchlistDao(): WatchlistDao
    abstract fun nativeSourceDao(): NativeSourceDao

    companion object {
        private const val DATABASE_NAME = "streamflow.db"

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE websites ADD COLUMN preferredUserAgent TEXT DEFAULT NULL")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE websites ADD COLUMN renderMode TEXT NOT NULL DEFAULT 'LITE_WEB'",
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `playback_progress` (
                        `mediaKey` TEXT NOT NULL,
                        `websiteId` TEXT,
                        `title` TEXT NOT NULL,
                        `pageUrl` TEXT NOT NULL,
                        `streamUrl` TEXT,
                        `positionMs` INTEGER NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`mediaKey`)
                    )
                    """.trimIndent(),
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `watchlist` (
                        `contentId` TEXT NOT NULL,
                        `sourceId` TEXT NOT NULL,
                        `sourceName` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `posterUrl` TEXT,
                        `description` TEXT,
                        `contentType` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `releaseYear` INTEGER,
                        `streamUrl` TEXT,
                        `addedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`contentId`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `native_sources` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `playlistUrl` TEXT NOT NULL,
                        `addedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE playback_progress ADD COLUMN isNextEpisode INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE playback_progress ADD COLUMN tmdbId INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE playback_progress ADD COLUMN seasonNumber INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE playback_progress ADD COLUMN episodeNumber INTEGER DEFAULT NULL")
            }
        }

        fun create(context: Context): StreamFlowDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                StreamFlowDatabase::class.java,
                DATABASE_NAME,
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                .build()
        }
    }
}
