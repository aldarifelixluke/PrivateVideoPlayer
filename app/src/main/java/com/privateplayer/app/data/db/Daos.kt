package com.privateplayer.app.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface VideoDao {
    @Query("SELECT * FROM videos ORDER BY importedAt DESC")
    fun observeAll(): Flow<List<VideoEntity>>

    @Query("SELECT * FROM videos WHERE isFavorite = 1 ORDER BY importedAt DESC")
    fun observeFavorites(): Flow<List<VideoEntity>>

    @Query("SELECT * FROM videos WHERE lastPlayedAt IS NOT NULL ORDER BY lastPlayedAt DESC LIMIT 20")
    fun observeHistory(): Flow<List<VideoEntity>>

    @Query("SELECT * FROM videos WHERE title LIKE '%' || :query || '%' OR originalFileName LIKE '%' || :query || '%' ORDER BY importedAt DESC")
    fun search(query: String): Flow<List<VideoEntity>>

    @Query("SELECT * FROM videos WHERE id = :id")
    suspend fun getById(id: Long): VideoEntity?

    @Query("SELECT * FROM videos WHERE id = :id")
    fun observeById(id: Long): Flow<VideoEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(video: VideoEntity): Long

    @Query("UPDATE videos SET lastPositionMs = :positionMs, durationMs = :durationMs, lastPlayedAt = :playedAt, playCount = playCount + :incrementCount WHERE id = :videoId")
    suspend fun updatePlaybackProgress(
        videoId: Long,
        positionMs: Long,
        durationMs: Long,
        playedAt: Long,
        incrementCount: Int
    )

    @Query("UPDATE videos SET isFavorite = :isFavorite WHERE id = :videoId")
    suspend fun setFavorite(videoId: Long, isFavorite: Boolean)

    @Query("UPDATE videos SET subtitlePath = :path, subtitleFormat = :format, subtitleOffsetMs = :offsetMs WHERE id = :videoId")
    suspend fun updateSubtitle(videoId: Long, path: String?, format: String?, offsetMs: Long)

    @Query("UPDATE videos SET subtitleOffsetMs = :offsetMs WHERE id = :videoId")
    suspend fun updateSubtitleOffset(videoId: Long, offsetMs: Long)

    @Query("UPDATE videos SET title = :title WHERE id = :videoId")
    suspend fun renameVideo(videoId: Long, title: String)

    @Delete
    suspend fun delete(video: VideoEntity)
}

@Dao
interface PlaylistDao {
    @Transaction
    @Query("SELECT * FROM playlists ORDER BY createdAt DESC")
    fun observePlaylistsWithVideos(): Flow<List<PlaylistWithVideos>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Delete
    suspend fun deletePlaylist(playlist: PlaylistEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addVideoToPlaylist(crossRef: PlaylistVideoCrossRef)

    @Query("DELETE FROM playlist_videos WHERE playlistId = :playlistId AND videoId = :videoId")
    suspend fun removeVideoFromPlaylist(playlistId: Long, videoId: Long)
}
