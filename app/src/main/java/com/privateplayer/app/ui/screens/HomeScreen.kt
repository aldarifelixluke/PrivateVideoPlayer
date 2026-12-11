package com.privateplayer.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.privateplayer.app.data.db.VideoEntity
import com.privateplayer.app.ui.ImportUiState
import com.privateplayer.app.ui.MainViewModel
import com.privateplayer.app.ui.components.AddToPlaylistDialog
import com.privateplayer.app.ui.components.EncryptedThumbnail
import com.privateplayer.app.ui.components.RenameVideoDialog
import com.privateplayer.app.ui.components.VideoListCard
import com.privateplayer.app.ui.components.formatDuration
import com.privateplayer.app.ui.components.formatFileSize

@Composable
fun HomeScreen(
    viewModel: MainViewModel,
    onPlayVideo: (VideoEntity) -> Unit
) {
    val videos by viewModel.videos.collectAsState()
    val history by viewModel.history.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val importState by viewModel.importState.collectAsState()

    var renamingVideo by remember { mutableStateOf<VideoEntity?>(null) }
    var playlistTargetVideo by remember { mutableStateOf<VideoEntity?>(null) }
    var deleteConfirmVideo by remember { mutableStateOf<VideoEntity?>(null) }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importVideos(uris)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { videoPicker.launch(arrayOf("video/*")) },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("Impor Video") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "PrivateVideoPlayer",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${videos.size} video terenkripsi di brankas",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Anti-Screenshot",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { viewModel.setSearchQuery(it) },
                    placeholder = { Text("Cari video di brankas...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                Icon(Icons.Default.Close, contentDescription = "Bersihkan")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            val resumeList = history.filter { it.lastPositionMs > 1_000L }
            if (resumeList.isNotEmpty() && searchQuery.isBlank()) {
                item {
                    Column {
                        Text(
                            text = "Lanjutkan Menonton",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            items(resumeList, key = { "resume_${it.id}" }) { video ->
                                ResumeVideoCard(
                                    video = video,
                                    viewModel = viewModel,
                                    onClick = { onPlayVideo(video) }
                                )
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = if (searchQuery.isBlank()) "Semua Video Privat" else "Hasil Pencarian",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (videos.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = if (searchQuery.isBlank()) "Brankas Video Masih Kosong" else "Video Tidak Ditemukan",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (searchQuery.isBlank()) {
                                    "Tekan tombol 'Impor Video' untuk memindahkan video dari perangkat dan mengenkripsinya dengan AES-256-GCM."
                                } else {
                                    "Coba kata kunci pencarian lain."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(videos, key = { it.id }) { video ->
                    VideoListCard(
                        video = video,
                        viewModel = viewModel,
                        onPlay = onPlayVideo,
                        onToggleFavorite = { viewModel.toggleFavorite(it) },
                        onAddToPlaylist = { playlistTargetVideo = it },
                        onRename = { renamingVideo = it },
                        onDelete = { deleteConfirmVideo = it }
                    )
                }
            }
        }
    }

    // Dialog Progress Impor & Verifikasi
    when (val state = importState) {
        is ImportUiState.InProgress -> {
            AlertDialog(
                onDismissRequest = {},
                title = { Text("Mengenkripsi & Memverifikasi...") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Video ${state.currentIndex} dari ${state.totalCount}")
                        if (state.totalBytes > 0L) {
                            val pct = (state.bytesProcessed.toFloat() / state.totalBytes.toFloat()).coerceIn(0f, 1f)
                            LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth())
                            Text(
                                "${formatFileSize(state.bytesProcessed)} / ${formatFileSize(state.totalBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        Text(
                            "Mengenkripsi chunk AES-256-GCM & menghitung SHA-256...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {}
            )
        }
        is ImportUiState.Completed -> {
            val reports = state.reports
            val canDeleteAny = reports.any { it.canDeleteSource }
            AlertDialog(
                onDismissRequest = { viewModel.dismissImportResult() },
                icon = {
                    Icon(
                        imageVector = Icons.Default.VerifiedUser,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                title = { Text("Impor & Verifikasi Berhasil") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "${reports.size} video berhasil dienkripsi dan diverifikasi dengan ukuran file & SHA-256.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        reports.take(3).forEach { r ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .padding(8.dp)
                            ) {
                                Text(r.title, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "Ukuran: ${formatFileSize(r.sizeBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    "SHA-256: ${r.sha256.take(16)}...",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        if (canDeleteAny) {
                            Text(
                                "Apakah Anda ingin menghapus file asli dari penyimpanan perangkat?",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                confirmButton = {
                    if (canDeleteAny) {
                        Button(
                            onClick = { viewModel.deleteOriginalSources(reports) },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text("Hapus File Asli")
                        }
                    } else {
                        Button(onClick = { viewModel.dismissImportResult() }) {
                            Text("Selesai")
                        }
                    }
                },
                dismissButton = {
                    if (canDeleteAny) {
                        OutlinedButton(onClick = { viewModel.dismissImportResult() }) {
                            Text("Simpan File Asli")
                        }
                    }
                }
            )
        }
        is ImportUiState.Error -> {
            AlertDialog(
                onDismissRequest = { viewModel.dismissImportResult() },
                title = { Text("Impor Gagal") },
                text = { Text(state.message) },
                confirmButton = {
                    TextButton(onClick = { viewModel.dismissImportResult() }) {
                        Text("Tutup")
                    }
                }
            )
        }
        ImportUiState.Idle -> Unit
    }

    renamingVideo?.let { video ->
        RenameVideoDialog(
            video = video,
            onDismiss = { renamingVideo = null },
            onConfirm = { newTitle ->
                viewModel.renameVideo(video.id, newTitle)
                renamingVideo = null
            }
        )
    }

    playlistTargetVideo?.let { video ->
        AddToPlaylistDialog(
            playlists = playlists,
            onDismiss = { playlistTargetVideo = null },
            onSelectPlaylist = { pid ->
                viewModel.addVideoToPlaylist(pid, video.id)
                playlistTargetVideo = null
            },
            onCreatePlaylist = { name -> viewModel.createPlaylist(name) }
        )
    }

    deleteConfirmVideo?.let { video ->
        AlertDialog(
            onDismissRequest = { deleteConfirmVideo = null },
            title = { Text("Hapus Video dari Brankas?") },
            text = { Text("Video \"${video.title}\" dan file terenkripsinya akan dihapus permanen dari aplikasi.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteVaultVideo(video)
                        deleteConfirmVideo = null
                    }
                ) {
                    Text("Hapus", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmVideo = null }) {
                    Text("Batal")
                }
            }
        )
    }
}

@Composable
private fun ResumeVideoCard(
    video: VideoEntity,
    viewModel: MainViewModel,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .width(172.dp)
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
            ) {
                EncryptedThumbnail(
                    thumbnailPath = video.thumbnailPath,
                    viewModel = viewModel,
                    modifier = Modifier.fillMaxSize()
                )
                Text(
                    text = "${formatDuration(video.lastPositionMs)} / ${formatDuration(video.durationMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
            if (video.durationMs > 0L) {
                val progress = (video.lastPositionMs.toFloat() / video.durationMs.toFloat()).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                )
            }
            Text(
                text = video.title,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(10.dp)
            )
        }
    }
}
