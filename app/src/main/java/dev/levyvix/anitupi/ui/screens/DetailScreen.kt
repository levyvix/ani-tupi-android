@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package dev.levyvix.anitupi.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.levyvix.anitupi.data.anilist.AlListEntry
import dev.levyvix.anitupi.data.anilist.AlMedia
import dev.levyvix.anitupi.data.anilist.AlStatus
import dev.levyvix.anitupi.data.model.Episode
import dev.levyvix.anitupi.data.model.HistoryEntry
import dev.levyvix.anitupi.data.model.RelatedAnime
import dev.levyvix.anitupi.domain.AniListRules
import dev.levyvix.anitupi.domain.AudioTrack
import dev.levyvix.anitupi.domain.DetailRules
import dev.levyvix.anitupi.domain.EpisodeFilter
import dev.levyvix.anitupi.domain.PlaybackProgress
import dev.levyvix.anitupi.domain.TextUtils
import dev.levyvix.anitupi.ui.DetailViewModel
import dev.levyvix.anitupi.ui.components.EmptyState
import dev.levyvix.anitupi.ui.components.HairlineCard
import dev.levyvix.anitupi.ui.components.LoadingState
import dev.levyvix.anitupi.ui.components.Pill
import dev.levyvix.anitupi.ui.components.PrimaryButton
import dev.levyvix.anitupi.ui.components.SecondaryButton
import dev.levyvix.anitupi.ui.theme.Dimens
import dev.levyvix.anitupi.ui.theme.LocalAniColors
import org.jsoup.Jsoup
import java.util.Locale

@Composable
fun DetailScreen(
    viewModel: DetailViewModel,
    pluginNames: Map<String, String>,
    onBack: () -> Unit,
    onPlay: () -> Unit,
    onOpenAnime: (Int) -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val colors = LocalAniColors.current
    var showListDialog by remember { mutableStateOf(false) }
    var showDownloadDialog by remember { mutableStateOf(false) }
    val hasDualAudio = EpisodeFilter.hasDualAudio(state.availableAudios)

    val source = state.selectedSource
    val historyEntry =
        remember(history, source, state.media?.id, state.title) {
            history.firstOrNull { entry ->
                (state.media?.id != null && entry.anilistId == state.media?.id) ||
                    (source != null && entry.source == source.source && entry.animeUrl == source.url) ||
                    (state.title.isNotBlank() && entry.animeTitle == state.title)
            }
        }
    // "Continuar de onde parei": usa o maior progresso entre o histórico local e o AniList.
    val anilistProgress = state.media?.mediaListEntry?.progress ?: 0
    val localWatched = historyEntry?.watchedEpisodes.orEmpty()
    val maxWatched = maxOf(anilistProgress, localWatched.maxOrNull() ?: 0)
    val resumeEpisode =
        remember(state.episodes, maxWatched) {
            if (maxWatched > 0) state.episodes.firstOrNull { it.number > maxWatched } else null
        }
    val relatedAnimes =
        remember(state.media) { DetailRules.relatedAnimes(state.media) }
    val description =
        remember(state.media?.description) {
            state.media
                ?.description
                ?.let { Jsoup.parse(it).text() }
                .orEmpty()
        }

    LaunchedEffect(state.episodes, state.pendingAutoPlay) {
        val wanted = state.pendingAutoPlay
        if (wanted != null && state.episodes.isNotEmpty()) {
            val episode =
                state.episodes.firstOrNull { it.number == wanted }
                    ?: state.episodes.lastOrNull()
            if (episode != null) {
                viewModel.consumeAutoPlay()
                viewModel.playEpisode(episode)
                onPlay()
            } else {
                viewModel.consumeAutoPlay()
            }
        }
    }

    Box(Modifier.fillMaxSize().background(colors.canvas)) {
        if (state.loading) {
            LoadingState(label = "Carregando anime…", modifier = Modifier.align(Alignment.Center))
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 110.dp),
            ) {
                item {
                    HeroHeader(
                        media = state.media,
                        title = state.title,
                        historyEntry = historyEntry,
                        progress = maxWatched,
                    )
                }
                item {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Spacer(Modifier.height(14.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val firstEpisode = state.episodes.firstOrNull()
                            val targetEpisode = resumeEpisode ?: firstEpisode
                            PrimaryButton(
                                text =
                                    when {
                                        resumeEpisode != null -> "Continuar EP ${resumeEpisode.number}"
                                        firstEpisode != null -> "Assistir EP ${firstEpisode.number}"
                                        else -> "Assistir"
                                    },
                                icon = Icons.Rounded.PlayArrow,
                                enabled = state.episodes.isNotEmpty() && !state.episodesLoading,
                                onClick = {
                                    if (targetEpisode != null) {
                                        viewModel.playEpisode(targetEpisode)
                                        onPlay()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                            SecondaryButton(
                                text = "Baixar",
                                icon = Icons.Rounded.Download,
                                enabled = state.episodes.isNotEmpty(),
                                onClick = { showDownloadDialog = true },
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val media = state.media
                            val entry = media?.mediaListEntry
                            SecondaryButton(
                                text =
                                    when {
                                        entry != null ->
                                            "${AlStatus
                                                .fromRaw(
                                                    entry.status,
                                                )?.label ?: "Na lista"} · EP ${entry.progress ?: 0}"
                                        media != null -> "Adicionar à minha lista"
                                        else -> "Sem dados do AniList"
                                    },
                                icon = if (entry != null) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkAdd,
                                enabled = media != null,
                                onClick = {
                                    if (!state.loggedIn) {
                                        viewModel.showMessage("Entre no AniList na aba Biblioteca para sincronizar")
                                    } else {
                                        showListDialog = true
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                            if (media != null && state.loggedIn) {
                                SecondaryButton(
                                    text = if (state.binding?.enabled == true) "Monitorando" else "Monitorar",
                                    icon =
                                        if (state.binding?.enabled ==
                                            true
                                        ) {
                                            Icons.Rounded.NotificationsActive
                                        } else {
                                            Icons.Rounded.NotificationsOff
                                        },
                                    onClick = viewModel::toggleAiring,
                                )
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                    }
                }

                if (relatedAnimes.isNotEmpty()) {
                    item {
                        Column(Modifier.padding(horizontal = 16.dp)) {
                            RelatedAnimeSection(
                                related = relatedAnimes,
                                onOpenAnime = onOpenAnime,
                            )
                            Spacer(Modifier.height(18.dp))
                        }
                    }
                }

                if (state.sources.isNotEmpty()) {
                    item {
                        Column(Modifier.padding(horizontal = 16.dp)) {
                            Text("Fontes disponíveis", style = MaterialTheme.typography.titleMedium, color = colors.text)
                            Spacer(Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                val allSelected = state.selectedSource == null
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(Dimens.smallRadius))
                                        .background(if (allSelected) colors.accent else colors.surface)
                                        .border(
                                            1.dp,
                                            if (allSelected) colors.accent else colors.border,
                                            RoundedCornerShape(Dimens.smallRadius),
                                        ).clickable { viewModel.selectAllSources() }
                                        .padding(horizontal = 11.dp, vertical = 7.dp),
                                ) {
                                    Text(
                                        "Todas",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (allSelected) colors.onAccent else colors.textWeak,
                                    )
                                }
                                state.sources.forEach { src ->
                                    val selected = state.selectedSource == src
                                    Box(
                                        Modifier
                                            .clip(RoundedCornerShape(Dimens.smallRadius))
                                            .background(if (selected) colors.accent else colors.surface)
                                            .border(
                                                1.dp,
                                                if (selected) colors.accent else colors.border,
                                                RoundedCornerShape(Dimens.smallRadius),
                                            ).clickable { viewModel.selectSource(src) }
                                            .padding(horizontal = 11.dp, vertical = 7.dp),
                                    ) {
                                        Text(
                                            pluginNames[src.source] ?: src.source,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (selected) colors.onAccent else colors.textWeak,
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(7.dp))
                            Text(
                                "Em Todas, os episódios de todas as fontes aparecem na ordem de prioridade do ani-tupi; " +
                                    "escolher uma fonte filtra a lista.",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textTertiary,
                            )
                            Spacer(Modifier.height(18.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "Episódios",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = colors.text,
                                    modifier = Modifier.weight(1f),
                                )
                                if (state.episodes.isNotEmpty()) {
                                    Pill("${state.episodes.size} disponíveis")
                                }
                            }
                            if (hasDualAudio) {
                                Spacer(Modifier.height(8.dp))
                                AudioToggle(
                                    selected = state.selectedAudio,
                                    onSelect = viewModel::selectAudio,
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                } else if (!state.loading) {
                    item {
                        if (!state.sourcesDone) {
                            LoadingState(label = "Procurando fontes disponíveis…")
                        } else {
                            EmptyState(
                                icon = Icons.Rounded.PlayArrow,
                                title = "Nenhuma fonte encontrada",
                                description =
                                    "Nenhum plugin habilitado retornou este anime. " +
                                        "Tente buscar por outro título ou habilite mais fontes em Ajustes.",
                                modifier = Modifier.padding(horizontal = 8.dp),
                            )
                        }
                    }
                }

                if (state.episodesLoading) {
                    item { LoadingState(label = "Buscando episódios na fonte…") }
                } else if (state.episodesError != null && state.episodes.isEmpty()) {
                    item {
                        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(state.episodesError ?: "", style = MaterialTheme.typography.bodyMedium, color = colors.textWeak)
                            Spacer(Modifier.height(10.dp))
                            SecondaryButton("Tentar de novo", viewModel::reloadEpisodes)
                        }
                    }
                } else {
                    items(state.episodes, key = { "${it.season}-${it.number}-${it.audio}-${it.url}" }) { episode ->
                        EpisodeRow(
                            episode = episode,
                            sourceLabel =
                                if (source == null || episode.source != source.source) {
                                    pluginNames[episode.source] ?: episode.source
                                } else {
                                    null
                                },
                            watched = PlaybackProgress.isEpisodeWatched(episode.number, anilistProgress, localWatched),
                            downloading = episode.number in state.downloading,
                            onPlay = {
                                viewModel.playEpisode(episode)
                                onPlay()
                            },
                            onDownload = { viewModel.downloadEpisode(episode) },
                        )
                    }
                }

                if (description.isNotBlank()) {
                    item {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                            Text("Sobre", style = MaterialTheme.typography.titleLarge, color = colors.text)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textWeak,
                            )
                        }
                    }
                }
            }
        }

        // Floating back button
        Row(
            Modifier.statusBarsPadding().padding(10.dp).align(Alignment.TopStart),
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(0xCC0E0E0E))
                    .border(1.dp, Color(0x33FFFFFF), CircleShape)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar", tint = Color.White)
            }
        }

        state.message?.let { message ->
            LaunchedEffect(message) {
                kotlinx.coroutines.delay(3200)
                viewModel.clearMessage()
            }
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 16.dp)
                    .fillMaxWidth(),
            ) {
                HairlineCard(modifier = Modifier.fillMaxWidth(), contentPadding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.text,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = viewModel::clearMessage, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Close, "Fechar", tint = colors.textWeak, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }

    if (showDownloadDialog) {
        DownloadRangeDialog(
            episodeCount = state.episodes.size,
            firstEpisode = state.episodes.firstOrNull()?.number ?: 1,
            lastEpisode = state.episodes.lastOrNull()?.number ?: 1,
            onDismiss = { showDownloadDialog = false },
            onConfirm = { range ->
                showDownloadDialog = false
                viewModel.downloadRange(range)
            },
        )
    }

    val media = state.media
    if (showListDialog && media != null) {
        AniListEditDialog(
            media = media,
            entry = media.mediaListEntry,
            onDismiss = { showListDialog = false },
            onSave = { status, progress, score ->
                showListDialog = false
                viewModel.syncAniList(status, progress, score)
            },
            onRemove = {
                showListDialog = false
                viewModel.removeFromAniList()
            },
        )
    }
}

@Composable
private fun HeroHeader(
    media: AlMedia?,
    title: String,
    historyEntry: HistoryEntry?,
    progress: Int,
) {
    val colors = LocalAniColors.current
    val backdrop = media?.bannerImage ?: media?.cover
    Box(Modifier.fillMaxWidth().height(310.dp)) {
        if (backdrop != null) {
            AsyncImage(
                model = backdrop,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color(0x66000000),
                    0.45f to Color(0xAA0E0E0E),
                    1f to colors.canvas,
                ),
            ),
        )
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 16.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                media?.format?.let { Pill(it, color = colors.text, background = Color(0xAA1E1E1E)) }
                media?.seasonYear?.let { Pill(it.toString(), color = colors.text, background = Color(0xAA1E1E1E)) }
                media?.let {
                    Pill(
                        AniListRules.statusLabel(it.status.orEmpty()),
                        color = colors.accent,
                        background = Color(0xCC1E1E1E),
                        border = Color(0x33FFB454),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            val mainTitle = media?.displayTitle?.takeIf { it.isNotBlank() } ?: title
            Text(
                mainTitle,
                style = MaterialTheme.typography.headlineMedium,
                color = Color(0xFFF5F5F5),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            val alt =
                media?.title?.romaji?.takeIf { it.isNotBlank() && it != mainTitle }
            if (alt != null) {
                Spacer(Modifier.height(3.dp))
                Text(
                    alt,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFB8B8B8),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(10.dp))
            if (media != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    media.averageScore?.let { ScoreChip("$it%", "nota") }
                    val eps = media.totalEpisodes
                    if (eps > 0) ScoreChip(eps.toString(), "episódios")
                    media.duration?.takeIf { it > 0 }?.let { ScoreChip("${it}m", "duração") }
                    media.popularity?.let { ScoreChip(formatCompact(it), "fãs") }
                }
                Spacer(Modifier.height(10.dp))
                if (!media.genres.isNullOrEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        media.genres.take(5).forEach { genre ->
                            Pill(genre, color = Color(0xFFD6D6D6), background = Color(0xCC1A1A1A), border = Color(0x33FFFFFF))
                        }
                    }
                }
            }
            if (progress > 0) {
                Spacer(Modifier.height(8.dp))
                val total = media?.totalEpisodes ?: historyEntry?.totalEpisodes ?: 0
                Text(
                    "Assistindo · EP $progress" + if (total > 0) " de $total" else "",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.accent,
                )
            }
        }
    }
}

@Composable
private fun RelatedAnimeSection(
    related: List<RelatedAnime>,
    onOpenAnime: (Int) -> Unit,
) {
    val colors = LocalAniColors.current
    val seasons = related.filter { it.isSeason }
    val others = related.filterNot { it.isSeason }
    if (seasons.isNotEmpty()) {
        Text("Temporadas", style = MaterialTheme.typography.titleLarge, color = colors.text)
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            seasons.forEach { anime ->
                RelatedAnimeCard(
                    anime = anime,
                    highlighted = true,
                    onClick = { onOpenAnime(anime.id) },
                )
            }
        }
        if (others.isNotEmpty()) Spacer(Modifier.height(14.dp))
    }
    if (others.isNotEmpty()) {
        Text("Relacionados", style = MaterialTheme.typography.titleLarge, color = colors.text)
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            others.forEach { anime ->
                RelatedAnimeCard(
                    anime = anime,
                    highlighted = false,
                    onClick = { onOpenAnime(anime.id) },
                )
            }
        }
    }
}

@Composable
private fun RelatedAnimeCard(
    anime: RelatedAnime,
    highlighted: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalAniColors.current
    val shape = RoundedCornerShape(Dimens.smallRadius)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, if (highlighted) colors.accent.copy(alpha = 0.55f) else colors.border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    anime.relationLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (highlighted) colors.accent else colors.textTertiary,
                )
                if (!anime.isReleased) {
                    Text("· em breve", style = MaterialTheme.typography.labelSmall, color = colors.textTertiary)
                } else if (anime.isSeason) {
                    anime.episodes?.takeIf { it > 0 }?.let { eps ->
                        Text("· $eps eps", style = MaterialTheme.typography.labelSmall, color = colors.textTertiary)
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                anime.title,
                style = MaterialTheme.typography.titleSmall,
                color = colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            Icons.AutoMirrored.Rounded.ArrowForward,
            contentDescription = "Abrir ${anime.title}",
            tint = if (highlighted) colors.accent else colors.textWeak,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun ScoreChip(
    value: String,
    label: String,
) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(value, style = MaterialTheme.typography.titleMedium, color = Color(0xFFF5F5F5), fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(3.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color(0xFFA5A5A5))
    }
}

private fun formatCompact(value: Int): String =
    when {
        value >= 1_000_000 -> String.format(Locale.getDefault(), "%.1fM", value / 1_000_000.0)
        value >= 1_000 -> String.format(Locale.getDefault(), "%.1fK", value / 1_000.0)
        else -> value.toString()
    }

@Composable
private fun EpisodeRow(
    episode: Episode,
    sourceLabel: String?,
    watched: Boolean,
    downloading: Boolean,
    onPlay: () -> Unit,
    onDownload: () -> Unit,
) {
    val colors = LocalAniColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(Dimens.cardRadius))
            .background(colors.surface)
            .border(1.dp, if (watched) colors.borderStrong else colors.border, RoundedCornerShape(Dimens.cardRadius))
            .clickable(onClick = onPlay)
            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(Dimens.smallRadius))
                .background(if (watched) colors.surfaceRaised else colors.canvasWeak)
                .border(1.dp, colors.border, RoundedCornerShape(Dimens.smallRadius)),
            contentAlignment = Alignment.Center,
        ) {
            if (watched) {
                Icon(Icons.Rounded.Check, "Assistido", tint = colors.success, modifier = Modifier.size(19.dp))
            } else {
                Text(
                    episode.number.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                dev.levyvix.anitupi.domain.TextUtils.episodeDisplayTitle(
                    episode.title.ifBlank { "Episódio ${episode.number}" },
                ),
                style = MaterialTheme.typography.titleSmall,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                buildString {
                    append("Temporada ${episode.season}")
                    if (sourceLabel != null) append(" · $sourceLabel")
                    if (watched) append(" · assistido")
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (watched) colors.success else colors.textTertiary,
            )
        }
        if (downloading) {
            CircularProgressIndicator(
                color = colors.accent,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp).padding(end = 2.dp),
            )
        } else {
            IconButton(onClick = onDownload, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Rounded.Download, "Baixar episódio", tint = colors.textWeak, modifier = Modifier.size(19.dp))
            }
        }
        Box(
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(Dimens.smallRadius))
                .background(colors.surfaceRaised),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.PlayArrow, "Assistir", tint = colors.accent, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun DownloadRangeDialog(
    episodeCount: Int,
    firstEpisode: Int,
    lastEpisode: Int,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var range by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = LocalAniColors.current.surface,
        title = { Text("Baixar episódios", color = LocalAniColors.current.text) },
        text = {
            Column {
                Text(
                    "$episodeCount episódios disponíveis (EP $firstEpisode–$lastEpisode). Use 1-12, 5, ou 5- para baixar até o fim.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = LocalAniColors.current.textWeak,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = range,
                    onValueChange = { range = it },
                    singleLine = true,
                    label = { Text("Intervalo") },
                    placeholder = { Text("ex.: 1-12") },
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Todos", modifier = Modifier.clickable { range = "$firstEpisode-$lastEpisode" })
                    Pill("Primeiros 5", modifier = Modifier.clickable { range = "$firstEpisode-${firstEpisode + 4}" })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(range.ifBlank { "$firstEpisode-$lastEpisode" }) }) {
                Text("Baixar", color = LocalAniColors.current.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", color = LocalAniColors.current.textWeak) }
        },
    )
}

@Composable
private fun AniListEditDialog(
    media: AlMedia,
    entry: AlListEntry?,
    onDismiss: () -> Unit,
    onSave: (AlStatus?, Int?, Double?) -> Unit,
    onRemove: () -> Unit,
) {
    val colors = LocalAniColors.current
    var status by remember { mutableStateOf(AlStatus.fromRaw(entry?.status)) }
    var progress by remember { mutableStateOf(entry?.progress ?: 0) }
    var score by remember { mutableStateOf((entry?.score ?: 0.0) / 10.0) }
    val total = media.totalEpisodes
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = { Text(media.displayTitle, color = colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column {
                Text("Status", style = MaterialTheme.typography.labelLarge, color = colors.textWeak)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AlStatus.entries.forEach { option ->
                        val selected = status == option
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(Dimens.smallRadius))
                                .background(if (selected) colors.accent else colors.surfaceRaised)
                                .border(1.dp, if (selected) colors.accent else colors.border, RoundedCornerShape(Dimens.smallRadius))
                                .clickable {
                                    status = option
                                    progress = AniListRules.progressForStatus(option, progress, total)
                                }.padding(horizontal = 9.dp, vertical = 6.dp),
                        ) {
                            Text(
                                option.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) colors.onAccent else colors.textWeak,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    "Progresso: $progress" + if (total > 0) " / $total" else "",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.text,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton("−", onClick = { progress = (progress - 1).coerceAtLeast(0) })
                    Slider(
                        value = progress.toFloat(),
                        onValueChange = { progress = it.toInt() },
                        valueRange = 0f..(if (total > 0) total.toFloat() else (progress + 12).coerceAtLeast(24).toFloat()),
                        modifier = Modifier.weight(1f),
                    )
                    SecondaryButton("+", onClick = {
                        val max = if (total > 0) total else Int.MAX_VALUE
                        progress = (progress + 1).coerceAtMost(max)
                    })
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Nota: ${score.toInt()}/10" + if (score == 0.0) " (sem nota)" else "",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.text,
                )
                Slider(
                    value = score.toFloat(),
                    onValueChange = { score = it.toDouble() },
                    valueRange = 0f..10f,
                    steps = 9,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(status, progress, score * 10.0) }) {
                Text("Salvar", color = colors.accent)
            }
        },
        dismissButton = {
            Row {
                if (entry != null) {
                    TextButton(onClick = onRemove) { Text("Remover", color = colors.danger) }
                }
                TextButton(onClick = onDismiss) { Text("Cancelar", color = colors.textWeak) }
            }
        },
    )
}

@Composable
private fun AudioToggle(
    selected: String?,
    onSelect: (String) -> Unit,
) {
    val colors = LocalAniColors.current
    val active = AudioTrack.normalize(selected)
    val shape = RoundedCornerShape(Dimens.smallRadius)
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        AudioTrack.OPTIONS.forEach { audio ->
            val isSelected = active == audio
            Box(
                Modifier
                    .weight(1f)
                    .clip(shape)
                    .background(if (isSelected) colors.accent else colors.surface)
                    .border(1.dp, if (isSelected) colors.accent else colors.border, shape)
                    .clickable { onSelect(audio) }
                    .padding(horizontal = 11.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    AudioTrack.label(audio) ?: audio,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSelected) colors.onAccent else colors.textWeak,
                )
            }
        }
    }
}
