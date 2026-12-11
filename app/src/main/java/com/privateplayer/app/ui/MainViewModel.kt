package com.privateplayer.app.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.privateplayer.app.PrivatePlayerApp
import com.privateplayer.app.data.db.PlaylistEntity
import com.privateplayer.app.data.db.PlaylistWithVideos
import com.privateplayer.app.data.db.VideoEntity
import com.privateplayer.app.data.repository.ImportedVideoReport
import com.privateplayer.app.security.AuthMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ImportUiState {
    data object Idle : ImportUiState
    data class InProgress(val currentIndex: Int, val totalCount: Int, val bytesProcessed: Long, val totalBytes: Long) : ImportUiState
    data class Completed(val reports: List<ImportedVideoReport>) : ImportUiState
    data class Error(val message: String) : ImportUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as PrivatePlayerApp
    val authManager = app.authManager
    val repository = app.repository
    val keyProvider = app.keyProvider

    private val thumbnailCache = object : LruCache<String, Bitmap>(24) {}

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val videos: StateFlow<List<VideoEntity>> = _searchQuery
        .flatMapLatest { q ->
            if (q.isBlank()) repository.observeAllVideos() else repository.searchVideos(q.trim())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val favorites: StateFlow<List<VideoEntity>> = repository.observeFavorites()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val history: StateFlow<List<VideoEntity>> = repository.observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playlists: StateFlow<List<PlaylistWithVideos>> = repository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _importState = MutableStateFlow<ImportUiState>(ImportUiState.Idle)
    val importState: StateFlow<ImportUiState> = _importState.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun importVideos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val completed = mutableListOf<ImportedVideoReport>()
            for ((idx, uri) in uris.withIndex()) {
                _importState.value = ImportUiState.InProgress(idx + 1, uris.size, 0L, 0L)
                val result = repository.importVideo(uri) { processed, total ->
                    _importState.value = ImportUiState.InProgress(idx + 1, uris.size, processed, total)
                }
                result.onSuccess { report ->
                    completed.add(report)
                }.onFailure { err ->
                    _importState.value = ImportUiState.Error(err.message ?: "Gagal mengimpor video")
                    return@launch
                }
            }
            _importState.value = ImportUiState.Completed(completed)
        }
    }

    fun deleteOriginalSources(reports: List<ImportedVideoReport>) {
        viewModelScope.launch {
            var deleted = 0
            for (report in reports) {
                if (repository.deleteOriginalFile(report.sourceUri)) {
                    deleted++
                }
            }
            _importState.value = ImportUiState.Idle
            _statusMessage.value = if (deleted == reports.size) {
                "$deleted file asli berhasil dihapus."
            } else {
                "$deleted dari ${reports.size} file asli dihapus (sebagian penyedia penyimpanan tidak mengizinkan hapus otomatis)."
            }
        }
    }

    fun dismissImportResult() {
        _importState.value = ImportUiState.Idle
    }

    suspend fun getThumbnailBitmap(path: String?): Bitmap? {
        if (path.isNullOrBlank()) return null
        thumbnailCache.get(path)?.let { return it }
        val bytes = repository.loadDecryptedThumbnail(path) ?: return null
        return withContext(Dispatchers.Default) {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.also { bmp ->
                thumbnailCache.put(path, bmp)
            }
        }
    }

    fun toggleFavorite(video: VideoEntity) {
        viewModelScope.launch { repository.toggleFavorite(video) }
    }

    fun renameVideo(videoId: Long, newTitle: String) {
        viewModelScope.launch { repository.renameVideo(videoId, newTitle) }
    }

    fun deleteVaultVideo(video: VideoEntity) {
        viewModelScope.launch {
            repository.deleteVaultVideo(video)
            _statusMessage.value = "Video dihapus dari brankas."
        }
    }

    fun createPlaylist(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { repository.createPlaylist(name) }
    }

    fun deletePlaylist(playlist: PlaylistEntity) {
        viewModelScope.launch { repository.deletePlaylist(playlist) }
    }

    fun addVideoToPlaylist(playlistId: Long, videoId: Long) {
        viewModelScope.launch {
            repository.addVideoToPlaylist(playlistId, videoId)
            _statusMessage.value = "Video ditambahkan ke playlist."
        }
    }

    fun removeVideoFromPlaylist(playlistId: Long, videoId: Long) {
        viewModelScope.launch { repository.removeVideoFromPlaylist(playlistId, videoId) }
    }

    fun savePlaybackProgress(
        videoId: Long,
        positionMs: Long,
        durationMs: Long,
        incrementPlayCount: Boolean
    ) {
        viewModelScope.launch {
            repository.savePlaybackProgress(
                videoId = videoId,
                positionMs = positionMs,
                durationMs = durationMs,
                incrementPlayCount = incrementPlayCount
            )
        }
    }

    fun configurePinAndMode(pin: String, mode: AuthMode) {
        val pinRes = authManager.setPin(pin)
        pinRes.onFailure {
            _statusMessage.value = it.message ?: "Gagal menyimpan PIN"
            return
        }
        val modeRes = authManager.setAuthMode(mode)
        modeRes.onFailure {
            _statusMessage.value = it.message ?: "Gagal mengubah mode kunci"
            return
        }
        _statusMessage.value = "Autentikasi diperbarui: ${mode.label}"
    }

    fun updateAuthMode(mode: AuthMode) {
        authManager.setAuthMode(mode).onSuccess {
            _statusMessage.value = "Mode kunci diubah ke ${mode.label}"
        }.onFailure {
            _statusMessage.value = it.message ?: "Gagal mengubah mode kunci"
        }
    }
}
