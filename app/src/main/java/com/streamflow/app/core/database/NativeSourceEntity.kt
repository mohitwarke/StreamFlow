package com.streamflow.app.core.database

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "native_sources")
data class NativeSourceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val playlistUrl: String,
    val addedAt: Long,
)
