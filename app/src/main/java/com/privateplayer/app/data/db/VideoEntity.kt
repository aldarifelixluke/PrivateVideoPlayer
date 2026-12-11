package com.privateplayer.app.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "videos")
data class VideoEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val originalFileName: String,
    val encryptedFilePath: String,
    val thumbnailPath: String? = null,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String,
    val durationMs: Long = 0L,
    val lastPositionMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val subtitlePath: String? = null,
    val subtitleFormat: String? = null,
    val subtitleOffsetMs: Long = 0L,
    val isFavorite: Boolean = false,
    val playCount: Int = 0,
    val importedAt: Long = System.currentTimeMillis(),
    val lastPlayedAt: Long? = null
)
