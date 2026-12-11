package com.privateplayer.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.privateplayer.app.data.db.VideoEntity
import com.privateplayer.app.ui.MainViewModel
import com.privateplayer.app.ui.components.AddToPlaylistDialog
import com.privateplayer.app.ui.components.RenameVideoDialog
import com.privateplayer.app.ui.components.VideoListCard
import com.privateplayer.app.ui.components.formatDuration

@Composable
fun CollectionScreen(
    viewModel: MainViewModel,
    onPlayVideo: (VideoEntity) -> Unit
) {
    val favorites by viewModel.favorites.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val history by viewModel.history.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) }
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var expandedPlaylistId by remember { mutableStateOf<Long?>(null) }
    var renamingVideo by remember { mutableStateOf<VideoEntity?>(null) }
    var playlistTargetVideo by remember { mutableStateOf<VideoEntity?>(null) }

    val tabs = listOf("Favorit", "Playlist", "Riwayat")

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Text(
                text = "Koleksi Video",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
            )

            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.background
            ) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { Text(title) }
                    )
                }
            }

            when (selectedTab) {
                0 -> VideoCollectionList(
                    videos = favorites,
                    emptyText = "Belum ada video favorit. Ketuk ikon hati pada video untuk menambahkannya.",
                    viewModel = viewModel,
                    onPlayVideo = onPlayVideo,
                    onAddToPlaylist = { playlistTargetVideo = it },
                    onRename = { renamingVideo = it }
                )
                1 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Button(
                                onClick = { showCreatePlaylist = true },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Buat Playlist Baru")
                            }
                        }
                        if (playlists.isEmpty()) {
                            item {
                                Text(
                                    text = "Belum ada playlist. Buat playlist untuk mengelompokkan video Anda.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 12.dp)
                                )
                            }
                        } else {
                            items(playlists, key = { it.playlist.id }) { item ->
                                val isExpanded = expandedPlaylistId == item.playlist.id
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    expandedPlaylistId = if (isExpanded) null else item.playlist.id
                                                },
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = item.playlist.name,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = "${item.videos.size} video",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            IconButton(onClick = { viewModel.deletePlaylist(item.playlist) }) {
                                                Icon(
                                                    Icons.Default.Delete,
                                                    contentDescription = "Hapus playlist",
                                                    tint = MaterialTheme.colorScheme.error
                                                )
                                            }
                                            Icon(
                                                imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                                contentDescription = null
                                            )
                                        }
                                        if (isExpanded) {
                                            Spacer(modifier = Modifier.height(8.dp))
                                            if (item.videos.isEmpty()) {
                                                Text(
                                                    text = "Playlist kosong. Tambahkan video melalui menu opsi video di Beranda.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            } else {
                                                item.videos.forEach { video ->
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clickable { onPlayVideo(video) }
                                                            .padding(vertical = 6.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Icon(
                                                            Icons.Default.PlayArrow,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary
                                                        )
                                                        Spacer(modifier = Modifier.width(8.dp))
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                video.title,
                                                                style = MaterialTheme.typography.bodyMedium,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            Text(
                                                                formatDuration(video.durationMs),
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                        IconButton(
                                                            onClick = {
                                                                viewModel.removeVideoFromPlaylist(item.playlist.id, video.id)
                                                            }
                                                        ) {
                                                            Icon(
                                                                Icons.Default.RemoveCircleOutline,
                                                                contentDescription = "Keluarkan dari playlist",
                                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                2 -> VideoCollectionList(
                    videos = history,
                    emptyText = "Belum ada riwayat pemutaran video.",
                    viewModel = viewModel,
                    onPlayVideo = onPlayVideo,
                    onAddToPlaylist = { playlistTargetVideo = it },
                    onRename = { renamingVideo = it }
                )
            }
        }
    }

    if (showCreatePlaylist) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreatePlaylist = false },
            title = { Text("Playlist Baru") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nama playlist") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.createPlaylist(name)
                        showCreatePlaylist = false
                    },
                    enabled = name.isNotBlank()
                ) {
                    Text("Buat")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylist = false }) {
                    Text("Batal")
                }
            }
        )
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
}

@Composable
private fun VideoCollectionList(
    videos: List<VideoEntity>,
    emptyText: String,
    viewModel: MainViewModel,
    onPlayVideo: (VideoEntity) -> Unit,
    onAddToPlaylist: (VideoEntity) -> Unit,
    onRename: (VideoEntity) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (videos.isEmpty()) {
            item {
                Text(
                    text = emptyText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(videos, key = { it.id }) { video ->
                VideoListCard(
                    video = video,
                    viewModel = viewModel,
                    onPlay = onPlayVideo,
                    onToggleFavorite = { viewModel.toggleFavorite(it) },
                    onAddToPlaylist = onAddToPlaylist,
                    onRename = onRename,
                    onDelete = { viewModel.deleteVaultVideo(it) }
                )
            }
        }
    }
}
