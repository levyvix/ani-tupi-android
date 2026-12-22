package dev.levyvix.anitupi.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.os.SystemClock
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import dev.levyvix.anitupi.data.model.RelatedAnime
import dev.levyvix.anitupi.domain.IntroSkip
import dev.levyvix.anitupi.domain.PlaybackProgress
import dev.levyvix.anitupi.domain.SettingsRules
import dev.levyvix.anitupi.domain.SleepTimer
import dev.levyvix.anitupi.domain.TextUtils
import dev.levyvix.anitupi.download.Downloads
import dev.levyvix.anitupi.ui.PlayerViewModel
import dev.levyvix.anitupi.ui.components.HairlineCard
import dev.levyvix.anitupi.ui.components.PrimaryButton
import dev.levyvix.anitupi.ui.components.SecondaryButton
import dev.levyvix.anitupi.ui.theme.Dimens
import dev.levyvix.anitupi.ui.theme.LocalAniColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

private tailrec fun Context.playerActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.playerActivity()
        else -> null
    }

@Composable
@OptIn(UnstableApi::class)
fun PlayerScreen(
    viewModel: PlayerViewModel,
    onBack: () -> Unit,
    onOpenAnime: (Int) -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val skipIntroSeconds = IntroSkip.sanitize(settings.introSkipSeconds)
    val colors = LocalAniColors.current
    val context = LocalContext.current
    val view = LocalView.current
    val configuration = LocalConfiguration.current
    val source = state.currentSource

    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableStateOf(0) }
    var showEpisodes by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var positionMs by remember { mutableStateOf(0L) }
    var durationMs by remember { mutableStateOf(0L) }
    var scrubPosition by remember { mutableStateOf<Float?>(null) }
    var pendingResumeMs by remember { mutableStateOf(0L) }
    var sleepDeadlineMs by rememberSaveable { mutableLongStateOf(0L) }
    var sleepRemainingMs by remember { mutableStateOf(0L) }
    var showSleepDialog by remember { mutableStateOf(false) }

    fun bumpControls() {
        controlsVisible = true
        interactionTick++
    }

    // Immersive fullscreen while this screen is on top; system bars show temporarily on swipe.
    DisposableEffect(Unit) {
        val activity = context.playerActivity()
        val controller = activity?.let { WindowCompat.getInsetsController(it.window, view) }
        controller?.apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        activity?.requestedOrientation =
            when (settings.playerOrientation) {
                SettingsRules.ORIENTATION_PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                SettingsRules.ORIENTATION_LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            controller?.apply {
                isAppearanceLightStatusBars = !colors.isDark
                isAppearanceLightNavigationBars = !colors.isDark
            }
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    LaunchedEffect(state.notice) {
        if (state.notice != null) {
            kotlinx.coroutines.delay(2200)
            viewModel.clearNotice()
        }
    }

    LaunchedEffect(state.error) {
        if (state.error != null) controlsVisible = true
    }

    // Auto-hide the overlay controls a few seconds after the last interaction while playing.
    LaunchedEffect(
        controlsVisible,
        interactionTick,
        isPlaying,
        showSpeedMenu,
        showEpisodes,
        showSleepDialog,
        state.error,
    ) {
        if (controlsVisible && !showSpeedMenu && !showEpisodes && !showSleepDialog && state.error == null) {
            delay(3500)
            if (isPlaying) controlsVisible = false
        }
    }

    // One player and one PlayerView live for the whole screen so changing episodes/sources
    // never tears down the video surface.
    val player =
        remember {
            ExoPlayer.Builder(context).build()
        }

    DisposableEffect(player) {
        val listener =
            object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    isBuffering = playbackState == Player.STATE_BUFFERING
                    if (playbackState == Player.STATE_READY) {
                        isPlaying = player.playWhenReady
                        val knownDuration =
                            player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L
                        if (knownDuration > 0) durationMs = knownDuration
                        if (pendingResumeMs > 0L) {
                            val target =
                                PlaybackProgress.resumePositionMs(
                                    pendingResumeMs,
                                    knownDuration,
                                )
                            pendingResumeMs = 0L
                            if (target > 0L) {
                                player.seekTo(target)
                                if (scrubPosition == null) positionMs = target
                            }
                        }
                    }
                    if (playbackState == Player.STATE_ENDED) {
                        val knownDuration =
                            player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: durationMs
                        viewModel.saveCurrentPlaybackPosition(
                            player.currentPosition.coerceAtLeast(0L),
                            knownDuration,
                        )
                        viewModel.onPlaybackEnded()
                    }
                }

                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    viewModel.onPlayerError(error.message ?: "Erro ao reproduzir o vídeo")
                }
            }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            val latest = viewModel.state.value
            if (latest.currentSource != null) {
                val currentDuration =
                    player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: durationMs
                viewModel.savePlaybackPosition(
                    latest.request,
                    latest.episode,
                    player.currentPosition,
                    currentDuration,
                )
            }
            player.release()
        }
    }

    LaunchedEffect(source, state.attempt) {
        if (source == null) {
            player.pause()
            isBuffering = true
            return@LaunchedEffect
        }
        val dataSource =
            withContext(Dispatchers.IO) {
                Downloads.playbackDataSourceFactory(context, source.headers)
            }
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSource)
        val builder = MediaItem.Builder().setUri(source.url)
        val mime = source.mimeType
        when {
            mime != null &&
                dev.levyvix.anitupi.data.net.Http
                    .isHlsMime(mime) ->
                builder.setMimeType(MimeTypes.APPLICATION_M3U8)
            source.url.contains(".m3u8") || source.url.contains("m3u8") ->
                builder.setMimeType(MimeTypes.APPLICATION_M3U8)
            mime != null && "mp4" in mime -> builder.setMimeType(MimeTypes.VIDEO_MP4)
        }
        pendingResumeMs = state.resumePositionMs.coerceAtLeast(0L)
        player.setMediaSource(mediaSourceFactory.createMediaSource(builder.build()))
        player.prepare()
        player.playWhenReady = true
        player.setPlaybackSpeed(state.playbackSpeed)
    }

    LaunchedEffect(player, state.playbackSpeed) {
        player.setPlaybackSpeed(state.playbackSpeed)
    }

    // Sleep timer runs at screen level so hiding the overlay controls never cancels it.
    LaunchedEffect(sleepDeadlineMs) {
        val deadline = sleepDeadlineMs
        if (deadline <= 0L) {
            sleepRemainingMs = 0L
            return@LaunchedEffect
        }
        while (true) {
            val remaining = SleepTimer.remainingMs(deadline, SystemClock.elapsedRealtime())
            sleepRemainingMs = remaining
            if (remaining <= 0L) {
                if (player.playbackState != Player.STATE_IDLE && player.playbackState != Player.STATE_ENDED) {
                    player.pause()
                }
                viewModel.showNotice("Timer de sono encerrado")
                bumpControls()
                sleepDeadlineMs = 0L
                break
            }
            delay(1000)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, player) {
        val observer =
            LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                    if (viewModel.state.value.currentSource != null) {
                        val currentDuration =
                            player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: durationMs
                        viewModel.saveCurrentPlaybackPosition(player.currentPosition, currentDuration)
                    }
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(player, source, lifecycleOwner) {
        if (source == null) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val currentPosition = player.currentPosition.coerceAtLeast(0)
                if (scrubPosition == null) {
                    positionMs = currentPosition
                }
                durationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: durationMs
                viewModel.onPlaybackProgress(currentPosition, durationMs)
                delay(400)
            }
        }
    }

    fun saveCurrentPosition() {
        val currentDuration = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: durationMs
        viewModel.saveCurrentPlaybackPosition(player.currentPosition, currentDuration)
    }

    fun toggleFullscreen() {
        val activity = context.playerActivity() ?: return
        val landscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        activity.requestedOrientation =
            if (landscape) {
                if (settings.playerOrientation == SettingsRules.ORIENTATION_PORTRAIT) {
                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
            } else {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        bumpControls()
    }

    fun openRelated(anime: RelatedAnime) {
        viewModel.dismissSequelOffer()
        onOpenAnime(anime.id)
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    layoutParams =
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    keepScreenOn = settings.keepScreenOn
                    setKeepContentOnPlayerReset(true)
                    setEnableComposeSurfaceSyncWorkaround(true)
                    setBackgroundColor(android.graphics.Color.BLACK)
                    this.player = player
                }
            },
            update = { playerView ->
                if (playerView.player !== player) playerView.player = player
                if (playerView.keepScreenOn != settings.keepScreenOn) {
                    playerView.keepScreenOn = settings.keepScreenOn
                }
            },
        )

        // Tap anywhere toggles the overlay controls.
        Box(
            Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    controlsVisible = !controlsVisible
                    interactionTick++
                },
        )

        if (state.loading || (source == null && state.error == null)) {
            Column(
                Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator(
                    color = colors.accent,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(32.dp),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    if (state.loading) "Extraindo vídeo…" else "Carregando episódio…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFD0D0D0),
                )
                state.episode?.let { ep ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        ep.title,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF8E8E8E),
                    )
                }
            }
        } else if (isBuffering && state.error == null) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.5.dp,
                modifier = Modifier.align(Alignment.Center).size(34.dp),
            )
        }

        if (state.error != null) {
            Box(
                Modifier.align(Alignment.Center).padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                HairlineCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "Não foi possível reproduzir",
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.text,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            state.error ?: "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textWeak,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PrimaryButton(
                                text = "Tentar de novo",
                                onClick = viewModel::clearErrorAndRetry,
                                modifier = Modifier.weight(1f),
                            )
                            SecondaryButton(
                                text = "Outra fonte",
                                onClick = viewModel::tryNextSource,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }

        // Top overlay: back, title, speed, fullscreen, episodes.
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0xCC000000),
                            1f to Color.Transparent,
                        ),
                    ),
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = {
                            bumpControls()
                            saveCurrentPosition()
                            onBack()
                        },
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar", tint = Color.White)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            state.request?.animeTitle ?: "Reprodutor",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        state.episode?.let { ep ->
                            val total = state.request?.episodes?.size ?: 0
                            val pos = state.episodeIndex + 1
                            Text(
                                buildString {
                                    append("EP ${ep.number}")
                                    if (total > 0) append(" · $pos/$total")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFBEBEBE),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (sleepDeadlineMs > 0L) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(Dimens.smallRadius))
                                .background(Color(0x33FFFFFF))
                                .padding(horizontal = 9.dp, vertical = 7.dp),
                        ) {
                            Text(
                                "Timer ${SleepTimer.formatRemaining(sleepRemainingMs)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                    }
                    Box {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(Dimens.smallRadius))
                                .background(Color(0x33FFFFFF))
                                .clickable {
                                    showSpeedMenu = true
                                    bumpControls()
                                }.padding(horizontal = 9.dp, vertical = 7.dp),
                        ) {
                            Text(
                                formatSpeed(state.playbackSpeed),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                            )
                        }
                        DropdownMenu(
                            expanded = showSpeedMenu,
                            onDismissRequest = {
                                showSpeedMenu = false
                                bumpControls()
                            },
                            containerColor = Color(0xFF1E1E1E),
                        ) {
                            SettingsRules.SPEED_OPTIONS.forEach { speed ->
                                val selected = state.playbackSpeed == speed
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            formatSpeed(speed) + if (speed == 1f) "  · padrão" else "",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (selected) colors.accent else Color(0xFFEDEDED),
                                        )
                                    },
                                    onClick = {
                                        viewModel.setPlaybackSpeed(speed)
                                        showSpeedMenu = false
                                        bumpControls()
                                    },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    IconButton(
                        onClick = {
                            showSleepDialog = true
                            bumpControls()
                        },
                    ) {
                        Icon(Icons.Rounded.Timer, "Timer de sono", tint = Color.White)
                    }
                    IconButton(
                        onClick = { toggleFullscreen() },
                    ) {
                        val landscape =
                            configuration.orientation ==
                                android.content.res.Configuration.ORIENTATION_LANDSCAPE
                        Icon(
                            imageVector = if (landscape) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                            contentDescription = if (landscape) "Sair da tela cheia" else "Tela cheia",
                            tint = Color.White,
                        )
                    }
                    IconButton(
                        onClick = {
                            showEpisodes = true
                            bumpControls()
                        },
                    ) {
                        Icon(Icons.Rounded.FormatListNumbered, "Episódios", tint = Color.White)
                    }
                }
            }
        }

        state.notice?.let { notice ->
            Box(
                Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp),
            ) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(Dimens.smallRadius))
                        .background(Color(0xDD1E1E1E))
                        .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(Dimens.smallRadius))
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Text(notice, style = MaterialTheme.typography.labelMedium, color = Color.White)
                }
            }
        }

        // Bottom overlay: seek bar, times, previous/play/next, source switch.
        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            1f to Color(0xDD000000),
                        ),
                    ).navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                if (source != null) {
                    Box(
                        Modifier.fillMaxWidth().padding(bottom = 2.dp),
                    ) {
                        if (state.sources.size > 1) {
                            Box(
                                Modifier
                                    .align(Alignment.CenterStart)
                                    .clip(RoundedCornerShape(Dimens.smallRadius))
                                    .background(Color(0x33FFFFFF))
                                    .clickable {
                                        viewModel.tryNextSource()
                                        bumpControls()
                                    }.padding(horizontal = 8.dp, vertical = 7.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Rounded.SwapHoriz,
                                        null,
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(Modifier.width(3.dp))
                                    Text(
                                        "${state.sourceIndex + 1}/${state.sources.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                    )
                                }
                            }
                        }
                        Box(
                            Modifier
                                .align(Alignment.CenterEnd)
                                .clip(RoundedCornerShape(Dimens.smallRadius))
                                .background(Color(0xCC1E1E1E))
                                .border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(Dimens.smallRadius))
                                .clickable {
                                    val target = player.currentPosition + skipIntroSeconds * 1000L
                                    val clamped =
                                        if (durationMs > 0) {
                                            target.coerceAtMost(durationMs)
                                        } else {
                                            target
                                        }
                                    player.seekTo(clamped)
                                    positionMs = clamped
                                    viewModel.showNotice("Intro pulada (+${skipIntroSeconds}s)")
                                    bumpControls()
                                }.padding(horizontal = 11.dp, vertical = 7.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.FastForward,
                                    null,
                                    tint = colors.accent,
                                    modifier = Modifier.size(17.dp),
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    "Pular intro +${skipIntroSeconds}s",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }
                val fraction =
                    scrubPosition ?: if (durationMs > 0) {
                        (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                Slider(
                    value = fraction,
                    onValueChange = { value ->
                        scrubPosition = value
                        interactionTick++
                    },
                    onValueChangeFinished = {
                        scrubPosition?.let { value ->
                            if (durationMs > 0) player.seekTo((value * durationMs).toLong())
                        }
                        scrubPosition = null
                        bumpControls()
                    },
                    valueRange = 0f..1f,
                    colors =
                        SliderDefaults.colors(
                            thumbColor = colors.accent,
                            activeTrackColor = colors.accent,
                            inactiveTrackColor = Color(0x55FFFFFF),
                        ),
                )
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val shownPosition =
                        scrubPosition?.let { (it * durationMs).toLong() } ?: positionMs
                    Text(
                        formatTime(shownPosition),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFE0E0E0),
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        formatTime(durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFE0E0E0),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.weight(1f),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        if (state.hasPrev) {
                            Box(Modifier.padding(end = 14.dp)) {
                                PlayerControlButton(
                                    icon = Icons.Rounded.SkipPrevious,
                                    label = "Anterior",
                                    onClick = {
                                        saveCurrentPosition()
                                        viewModel.previousEpisode()
                                        bumpControls()
                                    },
                                )
                            }
                        }
                    }
                    Box(
                        Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(Color(0xCCFFFFFF))
                            .clickable {
                                if (player.isPlaying) {
                                    saveCurrentPosition()
                                    player.pause()
                                } else {
                                    if (player.playbackState == Player.STATE_ENDED) player.seekTo(0L)
                                    player.play()
                                }
                                bumpControls()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pausar" else "Reproduzir",
                            tint = Color(0xFF111111),
                            modifier = Modifier.size(32.dp),
                        )
                    }
                    Box(
                        Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        val nextSequel = state.request?.sequels?.firstOrNull()
                        if (state.hasNext) {
                            Box(Modifier.padding(start = 14.dp)) {
                                PlayerControlButton(
                                    icon = Icons.Rounded.SkipNext,
                                    label = "Próximo",
                                    onClick = {
                                        saveCurrentPosition()
                                        viewModel.nextEpisode()
                                        bumpControls()
                                    },
                                )
                            }
                        } else if (nextSequel != null) {
                            Box(Modifier.padding(start = 14.dp)) {
                                PlayerControlButton(
                                    icon = Icons.AutoMirrored.Rounded.ArrowForward,
                                    label = if (nextSequel.isSeason) "Próxima temporada" else "Sequência",
                                    onClick = {
                                        openRelated(nextSequel)
                                        bumpControls()
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEpisodes) {
        val request = state.request
        AlertDialog(
            onDismissRequest = { showEpisodes = false },
            containerColor = colors.surface,
            title = {
                Text(
                    "Episódios · ${request?.animeTitle.orEmpty()}",
                    color = colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            text = {
                LazyColumn(Modifier.height(360.dp)) {
                    val episodes = request?.episodes.orEmpty()
                    itemsIndexed(
                        items = episodes,
                        key = { index, episode -> "$index-${episode.season}-${episode.number}-${episode.audio}-${episode.url}" },
                    ) { index, episode ->
                        val current = index == state.episodeIndex
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(Dimens.smallRadius))
                                .background(if (current) colors.surfaceRaised else colors.surface)
                                .clickable {
                                    showEpisodes = false
                                    saveCurrentPosition()
                                    viewModel.playEpisodeAt(index)
                                    bumpControls()
                                }.padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                episode.number.toString(),
                                style = MaterialTheme.typography.titleSmall,
                                color = if (current) colors.accent else colors.textWeak,
                                modifier = Modifier.width(38.dp),
                            )
                            Text(
                                dev.levyvix.anitupi.domain.TextUtils.episodeDisplayTitle(
                                    episode.title.ifBlank { "Episódio ${episode.number}" },
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (current) colors.text else colors.textWeak,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (current) {
                                Text("agora", style = MaterialTheme.typography.labelSmall, color = colors.accent)
                            }
                        }
                    }
                    val sequels = request?.sequels.orEmpty()
                    if (sequels.isNotEmpty()) {
                        item {
                            Column(Modifier.padding(top = 10.dp)) {
                                Text(
                                    "Próxima temporada",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.textTertiary,
                                )
                                Spacer(Modifier.height(4.dp))
                                sequels.forEach { sequel ->
                                    val shape = RoundedCornerShape(Dimens.smallRadius)
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(shape)
                                            .clickable {
                                                showEpisodes = false
                                                openRelated(sequel)
                                                bumpControls()
                                            }.padding(horizontal = 10.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                if (sequel.isReleased) sequel.relationLabel else "Em breve",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.accent,
                                            )
                                            Text(
                                                sequel.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = colors.text,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Icon(
                                            Icons.AutoMirrored.Rounded.ArrowForward,
                                            contentDescription = "Abrir ${sequel.title}",
                                            tint = colors.accent,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showEpisodes = false
                        bumpControls()
                    },
                ) {
                    Text("Fechar", color = colors.accent)
                }
            },
        )
    }

    if (showSleepDialog) {
        AlertDialog(
            onDismissRequest = {
                showSleepDialog = false
                bumpControls()
            },
            containerColor = colors.surface,
            title = {
                Text("Timer de sono", color = colors.text)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (sleepDeadlineMs > 0L) {
                            "Pausa automática em ${SleepTimer.formatRemaining(sleepRemainingMs)}."
                        } else {
                            "Pausar a reprodução automaticamente depois de:"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textWeak,
                    )
                    SleepTimer.OPTIONS_MINUTES.forEach { minutes ->
                        val shape = RoundedCornerShape(Dimens.smallRadius)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(colors.surfaceRaised)
                                .border(1.dp, colors.border, shape)
                                .clickable {
                                    sleepDeadlineMs =
                                        SleepTimer.deadlineFromNow(SystemClock.elapsedRealtime(), minutes)
                                    showSleepDialog = false
                                    bumpControls()
                                }.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                SleepTimer.label(minutes),
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.text,
                            )
                        }
                    }
                }
            },
            dismissButton = {
                if (sleepDeadlineMs > 0L) {
                    TextButton(
                        onClick = {
                            sleepDeadlineMs = 0L
                            showSleepDialog = false
                            viewModel.showNotice("Timer de sono cancelado")
                            bumpControls()
                        },
                    ) {
                        Text("Cancelar timer", color = colors.textWeak)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSleepDialog = false
                        bumpControls()
                    },
                ) {
                    Text("Fechar", color = colors.accent)
                }
            },
        )
    }

    val sequels = state.request?.sequels.orEmpty()
    if (state.showSequelOffer && sequels.isNotEmpty()) {
        SequelOfferDialog(
            sequels = sequels,
            onDismiss = viewModel::dismissSequelOffer,
            onOpen = { sequel -> openRelated(sequel) },
        )
    }
}

@Composable
private fun SequelOfferDialog(
    sequels: List<RelatedAnime>,
    onDismiss: () -> Unit,
    onOpen: (RelatedAnime) -> Unit,
) {
    val colors = LocalAniColors.current
    val anyReleased = sequels.any { it.isReleased }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = {
            Text(
                if (anyReleased) "Continuar com a próxima temporada?" else "Próxima temporada",
                color = colors.text,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (anyReleased) {
                        "Você chegou ao fim dos episódios disponíveis desta temporada."
                    } else {
                        "A próxima temporada ainda não foi lançada, mas você pode abrir a página para acompanhar."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textWeak,
                )
                sequels.forEach { sequel ->
                    val shape = RoundedCornerShape(Dimens.smallRadius)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(colors.surfaceRaised)
                            .border(1.dp, colors.border, shape)
                            .clickable { onOpen(sequel) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (sequel.isReleased) sequel.relationLabel else "Em breve",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.accent,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                sequel.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.text,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "Abrir ${sequel.title}",
                            tint = colors.accent,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Agora não", color = colors.textWeak)
            }
        },
    )
}

private fun formatSpeed(speed: Float): String {
    val value = if (speed == speed.toInt().toFloat()) speed.toInt().toString() else speed.toString()
    return "${value}x"
}

private fun formatTime(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val seconds = totalSeconds % 60
    val minutes = (totalSeconds / 60) % 60
    val hours = totalSeconds / 3600
    return if (hours > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
    }
}

@Composable
private fun PlayerControlButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .clip(RoundedCornerShape(Dimens.smallRadius))
            .background(Color(0x99000000))
            .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(Dimens.smallRadius))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(icon, label, tint = Color.White, modifier = Modifier.size(18.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White)
        }
    }
}
