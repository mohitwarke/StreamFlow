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
    ],
    version = 3,
    exportSchema = false,
)
abstract class StreamFlowDatabase : RoomDatabase() {

    abstract fun websiteDao(): WebsiteDao
    abstract fun historyDao(): HistoryDao
    abstract fun playbackProgressDao(): PlaybackProgressDao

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

        fun create(context: Context): StreamFlowDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                StreamFlowDatabase::class.java,
                DATABASE_NAME,
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
        }
    }
}
