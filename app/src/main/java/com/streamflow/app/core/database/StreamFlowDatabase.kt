package com.streamflow.app.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        WebsiteEntity::class,
        HistoryEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class StreamFlowDatabase : RoomDatabase() {

    abstract fun websiteDao(): WebsiteDao
    abstract fun historyDao(): HistoryDao

    companion object {
        private const val DATABASE_NAME = "streamflow.db"

        fun create(context: Context): StreamFlowDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                StreamFlowDatabase::class.java,
                DATABASE_NAME,
            ).build()
        }
    }
}
