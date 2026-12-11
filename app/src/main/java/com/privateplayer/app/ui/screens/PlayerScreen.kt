package com.privateplayer.app.ui.screens

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.view.LayoutInflater
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.privateplayer.app.R
import com.privateplayer.app.player.EncryptedFileDataSource
import com.privateplayer.app.player.SubtitleCue
import com.privateplayer.app.player.SubtitleParser
import com.privateplayer.app.ui.MainViewModel
import com.privateplayer.app.ui.components.formatDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
private enum class AspectChoice(val label: String, val resizeMode: Int) {
    FIT("Fit", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    ZOOM("Zoom", AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    FILL("Fill", AspectRatioFrameLayout.RESIZE_MODE_FILL)
}

private enum class DragMode { NONE, HORIZONTAL_SEEK, BRIGHTNESS, VOLUME }

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    videoId: Long,
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val videoEntity by viewModel.repository.observeVideo(videoId).collectAsState(initial = null)

    var showControls by remember { mutableStateOf(true) }
    var controlsLocked by remember { mutableStateOf(false) }
    var isFullscreen by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(true) }
    var currentPosMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var aspectChoice by remember { mutableStateOf(AspectChoice.FIT) }
    var rotationDegrees by remember { mutableIntStateOf(0) }

    var subtitleCues by remember { mutableStateOf<List<SubtitleCue>>(emptyList()) }
    var subtitleOffsetMs by remember { mutableLongStateOf(0L) }
    var showSubtitleDialog by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var currentTracks by remember { mutableStateOf(Tracks.EMPTY) }

    var gestureHudText by remember { mutableStateOf<String?>(null) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var initialSeekApplied by remember { mutableStateOf(false) }
    var playCountIncremented by remember { mutableStateOf(false) }

    val audioManager = remember {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }

    val exoPlayer = remember(videoId) {
        val dataSourceFactory = EncryptedFileDataSource.Factory(viewModel.keyProvider)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
    }

    val subtitlePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = viewModel.repository.importSubtitle(videoId, uri)
                gestureHudText = res.fold(
                    onSuccess = { "Subtitle dimuat: $it" },
                    onFailure = { it.message ?: "Gagal memuat subtitle" }
                )
            }
        }
    }

    // Muat video & subtitle saat entity tersedia
    LaunchedEffect(videoEntity?.id, videoEntity?.encryptedFilePath) {
        val video = videoEntity ?: return@LaunchedEffect
        if (!initialSeekApplied) {
            val mediaItem = MediaItem.fromUri(EncryptedFileDataSource.buildEncryptedUri(video.encryptedFilePath))
            exoPlayer.setMediaItem(mediaItem)
            exoPlayer.prepare()
            val resumePos = if (video.lastPositionMs > 1_000L &&
                (video.durationMs <= 0L || video.lastPositionMs < video.durationMs - 2_000L)
            ) {
                video.lastPositionMs
            } else {
                0L
            }
            if (resumePos > 0L) {
                exoPlayer.seekTo(resumePos)
            }
            exoPlayer.playWhenReady = true
            initialSeekApplied = true
        }
    }

    LaunchedEffect(videoEntity?.subtitlePath, videoEntity?.subtitleFormat) {
        val video = videoEntity ?: return@LaunchedEffect
        subtitleOffsetMs = video.subtitleOffsetMs
        subtitleCues = viewModel.repository.loadSubtitleCues(video)
    }

    // Listener ExoPlayer
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onTracksChanged(tracks: Tracks) {
                currentTracks = tracks
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY && exoPlayer.duration > 0L) {
                    durationMs = exoPlayer.duration
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
            val dur = exoPlayer.duration.coerceAtLeast(0L)
            viewModel.savePlaybackProgress(
                videoId = videoId,
                positionMs = pos,
                durationMs = dur,
                incrementPlayCount = !playCountIncremented && pos > 1_000L
            )
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Jeda pemutaran otomatis saat aplikasi ke background / terkunci
    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                exoPlayer.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Sinkronisasi posisi playback & simpan progress berkala
    LaunchedEffect(exoPlayer) {
        var tick = 0
        while (true) {
            currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            if (exoPlayer.duration > 0L) {
                durationMs = exoPlayer.duration
            }
            isPlaying = exoPlayer.isPlaying
            if (tick % 12 == 0 && initialSeekApplied) {
                viewModel.repository.savePlaybackProgress(
                    videoId = videoId,
                    positionMs = currentPosMs,
                    durationMs = durationMs,
                    incrementPlayCount = !playCountIncremented && currentPosMs > 1_000L
                )
                if (currentPosMs > 1_000L) playCountIncremented = true
            }
            tick++
            delay(250L)
        }
    }

    // Auto-sembunyikan HUD gestur
    LaunchedEffect(gestureHudText) {
        if (gestureHudText != null) {
            delay(1_200L)
            gestureHudText = null
        }
    }

    // Auto-sembunyikan kontrol pemutar
    LaunchedEffect(showControls, isPlaying) {
        if (showControls && isPlaying) {
            delay(4_000L)
            showControls = false
        }
    }

    // Mode layar penuh & orientasi
    DisposableEffect(isFullscreen, activity) {
        if (activity != null) {
            val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (isFullscreen) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
        onDispose { }
    }

    DisposableEffect(activity) {
        onDispose {
            if (activity != null) {
                val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                controller.show(WindowInsetsCompat.Type.systemBars())
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                val lp = activity.window.attributes
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                activity.window.attributes = lp
            }
        }
    }

    BackHandler {
        if (isFullscreen) {
            isFullscreen = false
        } else {
            onBack()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { containerSize = it }
    ) {
        // Surface ExoPlayer (TextureView agar mendukung rotasi 0/90/180/270)
        AndroidView(
            factory = { ctx ->
                val view = LayoutInflater.from(ctx).inflate(
                    R.layout.player_texture_view,
                    FrameLayout(ctx),
                    false
                ) as PlayerView
                view.player = exoPlayer
                view
            },
            update = { playerView ->
                playerView.resizeMode = aspectChoice.resizeMode
                playerView.videoSurfaceView?.let { surface ->
                    surface.rotation = rotationDegrees.toFloat()
                    if (rotationDegrees == 90 || rotationDegrees == 270) {
                        val w = playerView.width.toFloat()
                        val h = playerView.height.toFloat()
                        if (w > 0f && h > 0f) {
                            val scale = minOf(w / h, h / w)
                            surface.scaleX = scale
                            surface.scaleY = scale
                        }
                    } else {
                        surface.scaleX = 1f
                        surface.scaleY = 1f
                    }
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Lapisan gestur ketuk & geser
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(controlsLocked, containerSize) {
                    detectTapGestures(
                        onTap = {
                            showControls = !showControls
                        },
                        onDoubleTap = { offset ->
                            if (controlsLocked) return@detectTapGestures
                            val halfWidth = containerSize.width / 2f
                            if (offset.x < halfWidth) {
                                val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                exoPlayer.seekTo(target)
                                gestureHudText = "-10 detik"
                            } else {
                                val maxDur = exoPlayer.duration.coerceAtLeast(0L)
                                val target = if (maxDur > 0L) {
                                    (exoPlayer.currentPosition + 10_000L).coerceAtMost(maxDur)
                                } else {
                                    exoPlayer.currentPosition + 10_000L
                                }
                                exoPlayer.seekTo(target)
                                gestureHudText = "+10 detik"
                            }
                        }
                    )
                }
                .pointerInput(controlsLocked, containerSize) {
                    var dragMode = DragMode.NONE
                    var startPosMs = 0L
                    var accumulatedSeekDeltaMs = 0L
                    var startBrightness = 0.5f
                    var currentVolumeFloat = 0f

                    detectDragGestures(
                        onDragStart = { startOffset ->
                            dragMode = DragMode.NONE
                            accumulatedSeekDeltaMs = 0L
                            startPosMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                            startBrightness = activity?.window?.attributes?.screenBrightness?.takeIf { it >= 0f } ?: 0.5f
                            currentVolumeFloat = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
                            // Menentukan sisi kiri/kanan bila gestur vertikal
                            if (startOffset.x >= 0f) Unit
                        },
                        onDragEnd = {
                            if (dragMode == DragMode.HORIZONTAL_SEEK && !controlsLocked) {
                                val dur = exoPlayer.duration.coerceAtLeast(0L)
                                val target = (startPosMs + accumulatedSeekDeltaMs).let {
                                    if (dur > 0L) it.coerceIn(0L, dur) else it.coerceAtLeast(0L)
                                }
                                exoPlayer.seekTo(target)
                            }
                            dragMode = DragMode.NONE
                        },
                        onDragCancel = { dragMode = DragMode.NONE },
                        onDrag = { change, dragAmount ->
                            if (controlsLocked) return@detectDragGestures
                            change.consume()

                            if (dragMode == DragMode.NONE) {
                                dragMode = if (abs(dragAmount.x) > abs(dragAmount.y)) {
                                    DragMode.HORIZONTAL_SEEK
                                } else if (change.position.x < containerSize.width / 2f) {
                                    DragMode.BRIGHTNESS
                                } else {
                                    DragMode.VOLUME
                                }
                            }

                            when (dragMode) {
                                DragMode.HORIZONTAL_SEEK -> {
                                    val width = containerSize.width.coerceAtLeast(1)
                                    val deltaMs = ((dragAmount.x / width) * 90_000f).toLong()
                                    accumulatedSeekDeltaMs += deltaMs
                                    val previewPos = (startPosMs + accumulatedSeekDeltaMs).coerceAtLeast(0L)
                                    val sign = if (accumulatedSeekDeltaMs >= 0L) "+" else "-"
                                    gestureHudText = "${formatDuration(previewPos)} ($sign${abs(accumulatedSeekDeltaMs) / 1000L} dtk)"
                                }
                                DragMode.BRIGHTNESS -> {
                                    if (activity != null) {
                                        val height = containerSize.height.coerceAtLeast(1)
                                        val delta = -dragAmount.y / height
                                        startBrightness = (startBrightness + delta).coerceIn(0.05f, 1.0f)
                                        val lp = activity.window.attributes
                                        lp.screenBrightness = startBrightness
                                        activity.window.attributes = lp
                                        gestureHudText = "Kecerahan ${(startBrightness * 100).toInt()}%"
                                    }
                                }
                                DragMode.VOLUME -> {
                                    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                    val height = containerSize.height.coerceAtLeast(1)
                                    val steps = ((-dragAmount.y / height) * maxVol * 1.5f)
                                    currentVolumeFloat = (currentVolumeFloat + steps).coerceIn(0f, maxVol.toFloat())
                                    val nextVol = currentVolumeFloat.roundToInt()
                                    if (nextVol != audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)) {
                                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nextVol, 0)
                                    }
                                    val pct = ((nextVol.toFloat() / maxVol.toFloat()) * 100f).roundToInt()
                                    gestureHudText = "Volume $pct%"
                                }
                                DragMode.NONE -> Unit
                            }
                        }
                    )
                }
        )

        // Overlay Subtitle SRT/VTT tersinkronisasi secara real-time
        val activeSubtitleText = remember(subtitleCues, currentPosMs, subtitleOffsetMs) {
            SubtitleParser.findActiveText(subtitleCues, currentPosMs, subtitleOffsetMs)
        }
        if (!activeSubtitleText.isNullOrBlank()) {
            Text(
                text = activeSubtitleText,
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 24.dp, vertical = if (showControls) 128.dp else 36.dp)
                    .background(Color.Black.copy(alpha = 0.68f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }

        // HUD Gestur (Brightness / Volume / Seek)
        gestureHudText?.let { hud ->
            Row(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color.Black.copy(alpha = 0.78f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val icon = when {
                    hud.startsWith("Kecerahan") -> Icons.Default.BrightnessHigh
                    hud.startsWith("Volume") -> Icons.AutoMirrored.Filled.VolumeUp
                    else -> Icons.Default.Speed
                }
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text(hud, color = Color.White, style = MaterialTheme.typography.titleSmall)
            }
        }

        // Kontrol Pemutar
        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.35f))
            ) {
                if (controlsLocked) {
                    IconButton(
                        onClick = { controlsLocked = false },
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(20.dp)
                            .background(Color.Black.copy(alpha = 0.7f), CircleShape)
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = "Buka kunci kontrol", tint = Color.White)
                    }
                } else {
                    // Bar Atas
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .padding(horizontal = 12.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali", tint = Color.White)
                        }
                        Text(
                            text = videoEntity?.title ?: "Memutar Video...",
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { showAudioDialog = true }) {
                            Icon(Icons.Default.Audiotrack, contentDescription = "Track Audio", tint = Color.White)
                        }
                        IconButton(onClick = { showSubtitleDialog = true }) {
                            Icon(
                                Icons.Default.ClosedCaption,
                                contentDescription = "Subtitle",
                                tint = if (subtitleCues.isNotEmpty()) MaterialTheme.colorScheme.primary else Color.White
                            )
                        }
                        IconButton(onClick = { showSpeedDialog = true }) {
                            Icon(Icons.Default.Speed, contentDescription = "Kecepatan", tint = Color.White)
                        }
                    }

                    // Kontrol Tengah (Replay 10s, Play/Pause, Forward 10s)
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)) },
                            modifier = Modifier
                                .size(52.dp)
                                .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                        ) {
                            Icon(Icons.Default.Replay10, contentDescription = "Mundur 10 detik", tint = Color.White, modifier = Modifier.size(30.dp))
                        }

                        IconButton(
                            onClick = { if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() },
                            modifier = Modifier
                                .size(68.dp)
                                .background(MaterialTheme.colorScheme.primary, CircleShape)
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Jeda" else "Putar",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(38.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                val max = exoPlayer.duration.coerceAtLeast(0L)
                                val next = exoPlayer.currentPosition + 10_000L
                                exoPlayer.seekTo(if (max > 0L) next.coerceAtMost(max) else next)
                            },
                            modifier = Modifier
                                .size(52.dp)
                                .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                        ) {
                            Icon(Icons.Default.Forward10, contentDescription = "Maju 10 detik", tint = Color.White, modifier = Modifier.size(30.dp))
                        }
                    }

                    // Bar Bawah
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                    ) {
                        val safeDuration = durationMs.coerceAtLeast(1L)
                        Slider(
                            value = currentPosMs.coerceIn(0L, safeDuration).toFloat(),
                            onValueChange = { value ->
                                currentPosMs = value.toLong()
                            },
                            onValueChangeFinished = {
                                exoPlayer.seekTo(currentPosMs)
                            },
                            valueRange = 0f..safeDuration.toFloat(),
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary
                            )
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${formatDuration(currentPosMs)} / ${formatDuration(durationMs)}",
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium
                            )

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { showSpeedDialog = true }) {
                                    Text("${playbackSpeed}x", color = Color.White)
                                }
                                IconButton(onClick = {
                                    val nextIdx = (aspectChoice.ordinal + 1) % AspectChoice.entries.size
                                    aspectChoice = AspectChoice.entries[nextIdx]
                                    gestureHudText = "Mode Tampilan: ${aspectChoice.label}"
                                }) {
                                    Icon(Icons.Default.AspectRatio, contentDescription = "Rasio aspek", tint = Color.White)
                                }
                                IconButton(onClick = {
                                    rotationDegrees = (rotationDegrees + 90) % 360
                                    gestureHudText = "Rotasi ${rotationDegrees}°"
                                }) {
                                    Icon(Icons.Default.ScreenRotation, contentDescription = "Putar layar video", tint = Color.White)
                                }
                                IconButton(onClick = { controlsLocked = true }) {
                                    Icon(Icons.Default.LockOpen, contentDescription = "Kunci kontrol", tint = Color.White)
                                }
                                IconButton(onClick = { isFullscreen = !isFullscreen }) {
                                    Icon(
                                        imageVector = if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                        contentDescription = "Layar penuh",
                                        tint = Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Dialog Kecepatan Pemutaran 0.25x - 3.0x
    if (showSpeedDialog) {
        val speeds = listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 2.5f, 3.0f)
        AlertDialog(
            onDismissRequest = { showSpeedDialog = false },
            title = { Text("Kecepatan Pemutaran") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    speeds.forEach { spd ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    playbackSpeed = spd
                                    exoPlayer.setPlaybackSpeed(spd)
                                    showSpeedDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = playbackSpeed == spd, onClick = {
                                playbackSpeed = spd
                                exoPlayer.setPlaybackSpeed(spd)
                                showSpeedDialog = false
                            })
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("${spd}x")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSpeedDialog = false }) { Text("Tutup") }
            }
        )
    }

    // Dialog Pemilihan Audio Track
    if (showAudioDialog) {
        val audioGroups = currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        AlertDialog(
            onDismissRequest = { showAudioDialog = false },
            title = { Text("Pilih Track Audio") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    if (audioGroups.isEmpty()) {
                        Text("Tidak ada track audio tambahan pada video ini.")
                    } else {
                        audioGroups.forEachIndexed { gIdx, group ->
                            for (tIdx in 0 until group.length) {
                                val format = group.getTrackFormat(tIdx)
                                val label = buildString {
                                    append(format.label ?: "Audio ${gIdx + 1}.${tIdx + 1}")
                                    format.language?.let { append(" ($it)") }
                                    if (format.channelCount > 0) append(" • ${format.channelCount}ch")
                                }
                                val selected = group.isTrackSelected(tIdx)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                .buildUpon()
                                                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, tIdx))
                                                .build()
                                            showAudioDialog = false
                                        }
                                        .padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(selected = selected, onClick = {
                                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                            .buildUpon()
                                            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, tIdx))
                                            .build()
                                        showAudioDialog = false
                                    })
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(label)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAudioDialog = false }) { Text("Tutup") }
            }
        )
    }

    // Dialog Subtitle SRT/VTT & Sinkronisasi
    if (showSubtitleDialog) {
        AlertDialog(
            onDismissRequest = { showSubtitleDialog = false },
            title = { Text("Subtitle (SRT / VTT)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = {
                            subtitlePicker.launch(arrayOf("application/x-subrip", "text/vtt", "text/plain", "*/*"))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (subtitleCues.isEmpty()) "Pilih File Subtitle (.srt / .vtt)" else "Ganti File Subtitle")
                    }

                    if (subtitleCues.isNotEmpty()) {
                        Text(
                            text = "Subtitle aktif (${subtitleCues.size} baris cue)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )

                        Text(
                            text = String.format(
                                Locale.US,
                                "Sinkronisasi: %+.1f detik (%+d ms)",
                                subtitleOffsetMs / 1000f,
                                subtitleOffsetMs
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(-500L to "-0.5s", -100L to "-0.1s", 100L to "+0.1s", 500L to "+0.5s").forEach { (delta, lbl) ->
                                OutlinedButton(
                                    onClick = {
                                        val next = (subtitleOffsetMs + delta).coerceIn(-15_000L, 15_000L)
                                        subtitleOffsetMs = next
                                        scope.launch { viewModel.repository.updateSubtitleOffset(videoId, next) }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(lbl, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TextButton(onClick = {
                                subtitleOffsetMs = 0L
                                scope.launch { viewModel.repository.updateSubtitleOffset(videoId, 0L) }
                            }) {
                                Text("Reset Offset")
                            }
                            TextButton(onClick = {
                                scope.launch {
                                    viewModel.repository.clearSubtitle(videoId)
                                    subtitleCues = emptyList()
                                    subtitleOffsetMs = 0L
                                }
                            }) {
                                Text("Hapus Subtitle", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    } else {
                        Text(
                            text = "Pilih berkas .srt atau .vtt dari penyimpanan perangkat untuk ditampilkan secara terenkripsi.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSubtitleDialog = false }) { Text("Selesai") }
            }
        )
    }
}
