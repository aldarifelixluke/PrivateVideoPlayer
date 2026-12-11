package com.privateplayer.app.data.repository

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.privateplayer.app.data.db.AppDatabase
import com.privateplayer.app.data.db.PlaylistEntity
import com.privateplayer.app.data.db.PlaylistVideoCrossRef
import com.privateplayer.app.data.db.PlaylistWithVideos
import com.privateplayer.app.data.db.VideoEntity
import com.privateplayer.app.player.SubtitleCue
import com.privateplayer.app.player.SubtitleParser
import com.privateplayer.app.security.ChunkedAesGcmCipher
import com.privateplayer.app.security.KeystoreKeyProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

data class ImportedVideoReport(
    val videoId: Long,
    val title: String,
    val sizeBytes: Long,
    val sha256: String,
    val verified: Boolean,
    val sourceUri: Uri,
    val canDeleteSource: Boolean
)

/**
 * Repositori utama brankas video terenkripsi:
 * - Impor video dari file manager ke penyimpanan internal privat terenkripsi AES-256-GCM
 * - Verifikasi ukuran dan SHA-256 sebelum menawarkan penghapusan file asli
 * - Ekstraksi thumbnail & durasi langsung di RAM dari file terenkripsi
 * - Pengelolaan subtitle terenkripsi, favorit, riwayat, dan playlist
 */
class VaultVideoRepository(
    private val context: Context,
    private val database: AppDatabase,
    private val keyProvider: KeystoreKeyProvider
) {
    private val videoDao = database.videoDao()
    private val playlistDao = database.playlistDao()

    private val videosDir: File
        get() = File(context.filesDir, "vault/videos").apply { mkdirs() }

    private val thumbsDir: File
        get() = File(context.filesDir, "vault/thumbs").apply { mkdirs() }

    private val subsDir: File
        get() = File(context.filesDir, "vault/subs").apply { mkdirs() }

    fun observeAllVideos(): Flow<List<VideoEntity>> = videoDao.observeAll()
    fun observeFavorites(): Flow<List<VideoEntity>> = videoDao.observeFavorites()
    fun observeHistory(): Flow<List<VideoEntity>> = videoDao.observeHistory()
    fun searchVideos(query: String): Flow<List<VideoEntity>> = videoDao.search(query)
    fun observeVideo(id: Long): Flow<VideoEntity?> = videoDao.observeById(id)
    fun observePlaylists(): Flow<List<PlaylistWithVideos>> = playlistDao.observePlaylistsWithVideos()

    suspend fun getVideo(id: Long): VideoEntity? = withContext(Dispatchers.IO) {
        videoDao.getById(id)
    }

    suspend fun importVideo(
        sourceUri: Uri,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): Result<ImportedVideoReport> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val metadata = queryDocumentInfo(resolver, sourceUri)
        val uuid = UUID.randomUUID().toString()
        val encryptedFile = File(videosDir, "$uuid.pvp")

        try {
            val dek = keyProvider.getOrCreateVaultDek()
            val encryptResult = resolver.openInputStream(sourceUri)?.use { input ->
                ChunkedAesGcmCipher.encryptStream(
                    input = input,
                    outputFile = encryptedFile,
                    key = dek,
                    onBytesProcessed = { processed ->
                        onProgress(processed, metadata.sizeBytes)
                    }
                )
            } ?: return@withContext Result.failure(IllegalStateException("Gagal membuka berkas sumber"))

            if (metadata.sizeBytes > 0L && encryptResult.plaintextSize != metadata.sizeBytes) {
                encryptedFile.delete()
                return@withContext Result.failure(
                    IllegalStateException("Ukuran hasil enkripsi (${encryptResult.plaintextSize}) tidak cocok dengan sumber (${metadata.sizeBytes})")
                )
            }

            // Verifikasi kriptografis + SHA-256 penuh sebelum mengonfirmasi keberhasilan
            val verified = ChunkedAesGcmCipher.verifyEncryptedFile(
                encryptedFile = encryptedFile,
                key = dek,
                expectedSize = encryptResult.plaintextSize,
                expectedSha256Hex = encryptResult.sha256Hex
            )
            if (!verified) {
                encryptedFile.delete()
                return@withContext Result.failure(
                    IllegalStateException("Verifikasi SHA-256 gagal setelah enkripsi")
                )
            }

            val mediaInfo = extractEncryptedVideoMetadata(encryptedFile, uuid)
            val cleanTitle = metadata.displayName
                .substringBeforeLast('.')
                .ifBlank { "Video Privat" }

            val entity = VideoEntity(
                title = cleanTitle,
                originalFileName = metadata.displayName,
                encryptedFilePath = encryptedFile.absolutePath,
                thumbnailPath = mediaInfo.encryptedThumbPath,
                mimeType = metadata.mimeType,
                sizeBytes = encryptResult.plaintextSize,
                sha256 = encryptResult.sha256Hex,
                durationMs = mediaInfo.durationMs
            )

            val insertedId = videoDao.insert(entity)
            Result.success(
                ImportedVideoReport(
                    videoId = insertedId,
                    title = cleanTitle,
                    sizeBytes = encryptResult.plaintextSize,
                    sha256 = encryptResult.sha256Hex,
                    verified = true,
                    sourceUri = sourceUri,
                    canDeleteSource = canDeleteDocument(sourceUri)
                )
            )
        } catch (t: Throwable) {
            encryptedFile.delete()
            Result.failure(t)
        }
    }

    /**
     * Menghapus berkas asli HANYA setelah pengguna secara eksplisit memilih opsi hapus.
     */
    suspend fun deleteOriginalFile(sourceUri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            if (DocumentsContract.isDocumentUri(context, sourceUri)) {
                DocumentsContract.deleteDocument(context.contentResolver, sourceUri)
            } else {
                context.contentResolver.delete(sourceUri, null, null) > 0
            }
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun loadDecryptedThumbnail(thumbnailPath: String?): ByteArray? = withContext(Dispatchers.IO) {
        if (thumbnailPath.isNullOrBlank()) return@withContext null
        val file = File(thumbnailPath)
        if (!file.exists()) return@withContext null
        return@withContext try {
            ChunkedAesGcmCipher.decryptBytes(file.readBytes(), keyProvider.getOrCreateVaultDek())
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun importSubtitle(videoId: Long, subtitleUri: Uri): Result<String> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val info = queryDocumentInfo(resolver, subtitleUri)
            val ext = info.displayName.substringAfterLast('.', "").lowercase()
            val format = when (ext) {
                "vtt" -> "VTT"
                "srt" -> "SRT"
                else -> {
                    val sample = resolver.openInputStream(subtitleUri)?.bufferedReader()?.use { it.readText() }
                        ?: return@withContext Result.failure(IllegalStateException("Gagal membaca subtitle"))
                    if (sample.trimStart().startsWith("WEBVTT", ignoreCase = true)) "VTT" else "SRT"
                }
            }

            val rawBytes = resolver.openInputStream(subtitleUri)?.use { it.readBytes() }
                ?: return@withContext Result.failure(IllegalStateException("Berkas subtitle kosong"))

            val dek = keyProvider.getOrCreateVaultDek()
            val subFile = File(subsDir, "sub_${videoId}_${UUID.randomUUID()}.pvps")
            subFile.writeBytes(ChunkedAesGcmCipher.encryptBytes(rawBytes, dek))

            // Hapus file subtitle lama jika ada
            videoDao.getById(videoId)?.subtitlePath?.let { oldPath ->
                File(oldPath).delete()
            }

            videoDao.updateSubtitle(videoId, subFile.absolutePath, format, 0L)
            Result.success(info.displayName)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun loadSubtitleCues(video: VideoEntity): List<SubtitleCue> = withContext(Dispatchers.IO) {
        val path = video.subtitlePath ?: return@withContext emptyList()
        val file = File(path)
        if (!file.exists()) return@withContext emptyList()
        return@withContext try {
            val raw = ChunkedAesGcmCipher.decryptBytes(file.readBytes(), keyProvider.getOrCreateVaultDek())
            SubtitleParser.parse(raw.toString(Charsets.UTF_8), video.subtitleFormat)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    suspend fun updateSubtitleOffset(videoId: Long, offsetMs: Long) = withContext(Dispatchers.IO) {
        videoDao.updateSubtitleOffset(videoId, offsetMs)
    }

    suspend fun clearSubtitle(videoId: Long) = withContext(Dispatchers.IO) {
        videoDao.getById(videoId)?.subtitlePath?.let { File(it).delete() }
        videoDao.updateSubtitle(videoId, null, null, 0L)
    }

    suspend fun savePlaybackProgress(
        videoId: Long,
        positionMs: Long,
        durationMs: Long,
        incrementPlayCount: Boolean
    ) = withContext(Dispatchers.IO) {
        videoDao.updatePlaybackProgress(
            videoId = videoId,
            positionMs = positionMs.coerceAtLeast(0L),
            durationMs = durationMs.coerceAtLeast(0L),
            playedAt = System.currentTimeMillis(),
            incrementCount = if (incrementPlayCount) 1 else 0
        )
    }

    suspend fun toggleFavorite(video: VideoEntity) = withContext(Dispatchers.IO) {
        videoDao.setFavorite(video.id, !video.isFavorite)
    }

    suspend fun renameVideo(videoId: Long, newTitle: String) = withContext(Dispatchers.IO) {
        if (newTitle.isNotBlank()) {
            videoDao.renameVideo(videoId, newTitle.trim())
        }
    }

    suspend fun deleteVaultVideo(video: VideoEntity) = withContext(Dispatchers.IO) {
        File(video.encryptedFilePath).delete()
        video.thumbnailPath?.let { File(it).delete() }
        video.subtitlePath?.let { File(it).delete() }
        videoDao.delete(video)
    }

    suspend fun createPlaylist(name: String): Long = withContext(Dispatchers.IO) {
        playlistDao.insertPlaylist(PlaylistEntity(name = name.trim()))
    }

    suspend fun deletePlaylist(playlist: PlaylistEntity) = withContext(Dispatchers.IO) {
        playlistDao.deletePlaylist(playlist)
    }

    suspend fun addVideoToPlaylist(playlistId: Long, videoId: Long) = withContext(Dispatchers.IO) {
        playlistDao.addVideoToPlaylist(PlaylistVideoCrossRef(playlistId = playlistId, videoId = videoId))
    }

    suspend fun removeVideoFromPlaylist(playlistId: Long, videoId: Long) = withContext(Dispatchers.IO) {
        playlistDao.removeVideoFromPlaylist(playlistId = playlistId, videoId = videoId)
    }

    private fun extractEncryptedVideoMetadata(encryptedFile: File, uuid: String): ExtractedMeta {
        val dek = keyProvider.getOrCreateVaultDek()
        val retriever = MediaMetadataRetriever()
        val reader = ChunkedAesGcmCipher.ChunkedReader(encryptedFile, dek)
        return try {
            val dataSource = object : MediaDataSource() {
                override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
                    return reader.read(position, buffer, offset, size)
                }
                override fun getSize(): Long = reader.plaintextSize
                override fun close() = reader.close()
            }
            retriever.setDataSource(dataSource)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L

            val frameTimeUs = if (durationMs > 2_000L) 1_500_000L else 0L
            val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    frameTimeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    480,
                    270
                )
            } else {
                retriever.getFrameAtTime(frameTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?.let { raw ->
                        if (raw.width > 480 && raw.height > 0) {
                            val targetH = ((480f / raw.width) * raw.height).toInt().coerceAtLeast(1)
                            Bitmap.createScaledBitmap(raw, 480, targetH, true).also {
                                if (it !== raw) raw.recycle()
                            }
                        } else {
                            raw
                        }
                    }
            } ?: retriever.getFrameAtTime(frameTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)

            val thumbPath = bitmap?.let { bmp ->
                val baos = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.JPEG, 78, baos)
                bmp.recycle()
                val encryptedThumb = ChunkedAesGcmCipher.encryptBytes(baos.toByteArray(), dek)
                val outThumb = File(thumbsDir, "$uuid.pvpt")
                outThumb.writeBytes(encryptedThumb)
                outThumb.absolutePath
            }
            ExtractedMeta(durationMs = durationMs, encryptedThumbPath = thumbPath)
        } catch (_: Throwable) {
            ExtractedMeta(durationMs = 0L, encryptedThumbPath = null)
        } finally {
            runCatching { retriever.release() }
            runCatching { reader.close() }
        }
    }

    private fun queryDocumentInfo(resolver: ContentResolver, uri: Uri): DocumentInfo {
        var displayName = "video_${System.currentTimeMillis()}.mp4"
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) cursor.getString(nameIdx)?.let { displayName = it }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        val mime = resolver.getType(uri) ?: "video/mp4"
        return DocumentInfo(displayName = displayName, sizeBytes = size, mimeType = mime)
    }

    private fun canDeleteDocument(uri: Uri): Boolean {
        if (!DocumentsContract.isDocumentUri(context, uri)) return false
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(DocumentsContract.Document.COLUMN_FLAGS),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val flags = cursor.getInt(0)
                    (flags and DocumentsContract.Document.FLAG_SUPPORTS_DELETE) != 0
                } else {
                    false
                }
            } ?: false
        } catch (_: Throwable) {
            false
        }
    }

    private data class DocumentInfo(
        val displayName: String,
        val sizeBytes: Long,
        val mimeType: String
    )

    private data class ExtractedMeta(
        val durationMs: Long,
        val encryptedThumbPath: String?
    )
}
