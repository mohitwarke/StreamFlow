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
    ],
    version = 2,
    exportSchema = false,
)
abstract class StreamFlowDatabase : RoomDatabase() {

    abstract fun websiteDao(): WebsiteDao
    abstract fun historyDao(): HistoryDao

    companion object {
        private const val DATABASE_NAME = "streamflow.db"

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE websites ADD COLUMN preferredUserAgent TEXT DEFAULT NULL")
            }
        }

        fun create(context: Context): StreamFlowDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                StreamFlowDatabase::class.java,
                DATABASE_NAME,
            )
                .addMigrations(MIGRATION_1_2)
                .build()
        }
    }
}
