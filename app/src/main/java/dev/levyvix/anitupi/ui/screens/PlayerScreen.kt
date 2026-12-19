@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.levyvix.anitupi.ui.screens

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import dev.levyvix.anitupi.download.Downloads
import dev.levyvix.anitupi.ui.PlayerViewModel
import dev.levyvix.anitupi.ui.components.HairlineCard
import dev.levyvix.anitupi.ui.components.PrimaryButton
import dev.levyvix.anitupi.ui.components.SecondaryButton
import dev.levyvix.anitupi.ui.theme.Dimens
import dev.levyvix.anitupi.ui.theme.LocalAniColors

@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    pluginNames: Map<String, String>,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val colors = LocalAniColors.current
    val context = LocalContext.current
    val source = state.currentSource
    var showEpisodes by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }

    LaunchedEffect(state.notice) {
        if (state.notice != null) {
            kotlinx.coroutines.delay(2200)
            viewModel.clearNotice()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (source != null) {
            val player =
                remember(source.url, state.attempt) {
                    val dataSource = Downloads.playbackDataSourceFactory(context, source.headers)
                    val mediaSourceFactory = DefaultMediaSourceFactory(dataSource)
                    ExoPlayer
                        .Builder(context)
                        .setMediaSourceFactory(mediaSourceFactory)
                        .build()
                        .apply {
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
                            setMediaItem(builder.build())
                            prepare()
                            playWhenReady = true
                            setPlaybackSpeed(state.playbackSpeed)
                            addListener(
                                object : Player.Listener {
                                    override fun onPlaybackStateChanged(playbackState: Int) {
                                        if (playbackState == Player.STATE_ENDED) {
                                            viewModel.nextEpisode()
                                        }
                                    }

                                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                                        viewModel.onPlayerError(error.message ?: "Erro ao reproduzir o vídeo")
                                    }
                                },
                            )
                        }
                }
            DisposableEffect(player) {
                onDispose { player.release() }
            }
            LaunchedEffect(player, state.playbackSpeed) {
                player.setPlaybackSpeed(state.playbackSpeed)
            }
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        layoutParams =
                            FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                        useController = true
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        keepScreenOn = true
                        setBackgroundColor(android.graphics.Color.BLACK)
                        this.player = player
                    }
                },
                update = { view ->
                    if (view.player !== player) view.player = player
                },
            )
        }

        if (state.loading || (source == null && state.error == null && !state.loading)) {
            Column(
                Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator(color = colors.accent, strokeWidth = 2.5.dp, modifier = Modifier.size(32.dp))
                Spacer(Modifier.height(12.dp))
                Text(
                    if (state.loading) "Extraindo vídeo…" else "Carregando episódio…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFD0D0D0),
                )
                state.episode?.let { ep ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "${ep.title} · ${pluginNames[ep.source] ?: ep.source}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF8E8E8E),
                    )
                }
            }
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

        // Top overlay
        Row(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .background(Color(0x99000000))
                .statusBarsPadding()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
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
                            append(" · ${pluginNames[ep.source] ?: ep.source}")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFBEBEBE),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(Dimens.smallRadius))
                        .background(Color(0x33FFFFFF))
                        .clickable { showSpeedMenu = true }
                        .padding(horizontal = 9.dp, vertical = 7.dp),
                ) {
                    Text(
                        formatSpeed(state.playbackSpeed),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                    )
                }
                androidx.compose.material3.DropdownMenu(
                    expanded = showSpeedMenu,
                    onDismissRequest = { showSpeedMenu = false },
                    containerColor = Color(0xFF1E1E1E),
                ) {
                    PlayerViewModel.SPEED_OPTIONS.forEach { speed ->
                        val selected = state.playbackSpeed == speed
                        androidx.compose.material3.DropdownMenuItem(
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
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.width(6.dp))
            if (state.sources.size > 1) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(Dimens.smallRadius))
                        .background(Color(0x33FFFFFF))
                        .clickable { viewModel.tryNextSource() }
                        .padding(horizontal = 9.dp, vertical = 7.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.SwapHoriz, null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "Fonte ${state.sourceIndex + 1}/${state.sources.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                        )
                    }
                }
            }
            IconButton(onClick = { showEpisodes = true }) {
                Icon(Icons.Rounded.FormatListNumbered, "Episódios", tint = Color.White)
            }
        }

        state.notice?.let { notice ->
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 64.dp),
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

        // Bottom overlay (episode navigation) sits above navigation bar.
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.hasPrev) {
                PlayerNavButton(icon = Icons.Rounded.SkipPrevious, label = "Anterior") {
                    viewModel.previousEpisode()
                }
            } else {
                Spacer(Modifier.width(1.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    state.sources.getOrNull(state.sourceIndex)?.let { "Fonte ${state.sourceIndex + 1}/${state.sources.size}" } ?: "",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFBDBDBD),
                )
            }
            if (state.hasNext) {
                PlayerNavButton(icon = Icons.Rounded.SkipNext, label = "Próximo") {
                    viewModel.nextEpisode()
                }
            } else {
                Spacer(Modifier.width(1.dp))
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
                    itemsIndexed(request?.episodes.orEmpty()) { index, episode ->
                        val current = index == state.episodeIndex
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(Dimens.smallRadius))
                                .background(if (current) colors.surfaceRaised else colors.surface)
                                .clickable {
                                    showEpisodes = false
                                    viewModel.playEpisodeAt(index)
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
                                episode.title.ifBlank { "Episódio ${episode.number}" },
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
                }
            },
            confirmButton = {
                TextButton(onClick = { showEpisodes = false }) { Text("Fechar", color = colors.accent) }
            },
        )
    }
}

private fun formatSpeed(speed: Float): String {
    val value = if (speed == speed.toInt().toFloat()) speed.toInt().toString() else speed.toString()
    return "${value}x"
}

@Composable
private fun PlayerNavButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
