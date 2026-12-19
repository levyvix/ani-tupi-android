package dev.levyvix.anitupi.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.levyvix.anitupi.data.anilist.AlMedia
import dev.levyvix.anitupi.data.model.HistoryEntry
import dev.levyvix.anitupi.ui.HomeViewModel
import dev.levyvix.anitupi.ui.components.CoverImage
import dev.levyvix.anitupi.ui.components.ErrorState
import dev.levyvix.anitupi.ui.components.HairlineCard
import dev.levyvix.anitupi.ui.components.LoadingState
import dev.levyvix.anitupi.ui.components.Pill
import dev.levyvix.anitupi.ui.components.PosterTile
import dev.levyvix.anitupi.ui.components.ScreenTitle
import dev.levyvix.anitupi.ui.components.SectionHeader
import dev.levyvix.anitupi.ui.theme.Dimens
import dev.levyvix.anitupi.ui.theme.LocalAniColors

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onOpenAnime: (Int) -> Unit,
    onContinueWatching: (HistoryEntry) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val history by viewModel.history.collectAsState()
    val token by viewModel.token.collectAsState()
    val updateState by viewModel.updateState.collectAsState()
    val lists by viewModel.lists.collectAsState()
    val colors = LocalAniColors.current
    val newEpisodes =
        remember(lists) {
            HomeViewModel.newEpisodeAnimes(lists[dev.levyvix.anitupi.data.anilist.AlStatus.CURRENT].orEmpty())
        }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ScreenTitle(
                    title = "ani-tupi",
                    subtitle = "Seu anime, sem sair do celular.",
                    modifier = Modifier.weight(1f),
                )
                if (token?.avatar != null) {
                    AsyncImage(
                        model = token?.avatar,
                        contentDescription = "Perfil AniList",
                        contentScale = ContentScale.Crop,
                        modifier =
                            Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .border(1.dp, colors.borderStrong, CircleShape)
                                .clickable(onClick = onOpenProfile),
                    )
                } else {
                    IconButton(
                        onClick = onOpenProfile,
                        modifier =
                            Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(colors.surface)
                                .border(1.dp, colors.border, CircleShape),
                    ) {
                        Icon(Icons.Outlined.Person, "Entrar no AniList", tint = colors.text, modifier = Modifier.size(20.dp))
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        item {
            HairlineCard(
                modifier = Modifier.fillMaxWidth(),
                onClick = onOpenSearch,
                contentPadding = 14.dp,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Search, null, tint = colors.textWeak, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Buscar anime, episódio ou fonte…",
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.textTertiary,
                        modifier = Modifier.weight(1f),
                    )
                    Pill("11 fontes")
                }
            }
            Spacer(Modifier.height(22.dp))
        }

        val availableUpdate = updateState as? dev.levyvix.anitupi.data.update.UpdateState.Available
        if (availableUpdate != null) {
            item {
                HairlineCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        if (updateState is dev.levyvix.anitupi.data.update.UpdateState.Available) {
                            onOpenSettings()
                        }
                    },
                    contentPadding = 12.dp,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Nova versão disponível",
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.text,
                            )
                            Text(
                                "${availableUpdate.info.tag} · toque para atualizar",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textWeak,
                            )
                        }
                        Pill("Atualizar", color = colors.onAccent, background = colors.accent, border = null)
                    }
                }
                Spacer(Modifier.height(18.dp))
            }
        }

        if (history.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Continuar assistindo",
                    actionLabel = "Histórico",
                    onAction = { history.firstOrNull()?.let(onContinueWatching) },
                )
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(history.take(12), key = { it.key }) { entry ->
                        ContinueCard(entry = entry, onClick = { onContinueWatching(entry) })
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }

        if (token != null && newEpisodes.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Novos episódios",
                    actionLabel = "Minha lista",
                    onAction = onOpenProfile,
                )
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(newEpisodes.take(12), key = { "new-ep-${it.entry.id}" }) { item ->
                        NewEpisodeCard(
                            item = item,
                            onClick = {
                                item.entry.media
                                    ?.id
                                    ?.let(onOpenAnime)
                            },
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }

        if (state.loading) {
            item { LoadingState(label = "Carregando catálogo do AniList…") }
        } else if (state.error != null && state.trending.isEmpty()) {
            item {
                ErrorState(
                    message = "Não foi possível carregar o catálogo. ${state.error}",
                    onRetry = viewModel::refresh,
                )
            }
        } else {
            if (state.trending.isNotEmpty()) {
                item {
                    SectionHeader(
                        title = "Em alta",
                        actionLabel = "Sortear",
                        onAction = { viewModel.surpriseMe()?.let { onOpenAnime(it.id) } },
                    )
                }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        itemsIndexed(state.trending.take(15), key = { _, m -> m.id }) { index, media ->
                            PosterTile(
                                title = media.displayTitle,
                                cover = media.cover,
                                subtitle = media.subtitleLine(),
                                badge = if (index < 3) "#${index + 1}" else null,
                                modifier = Modifier.width(128.dp),
                                onClick = { onOpenAnime(media.id) },
                            )
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
            if (state.seasonal.isNotEmpty()) {
                item { SectionHeader(title = "Nesta temporada") }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(state.seasonal.take(15), key = { "s-${it.id}" }) { media ->
                            PosterTile(
                                title = media.displayTitle,
                                cover = media.cover,
                                subtitle = media.subtitleLine(),
                                modifier = Modifier.width(128.dp),
                                onClick = { onOpenAnime(media.id) },
                            )
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
            if (state.airing.isNotEmpty()) {
                item { SectionHeader(title = "Em lançamento") }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(state.airing.take(15), key = { "a-${it.id}" }) { media ->
                            val ep = media.nextAiringEpisode?.episode
                            PosterTile(
                                title = media.displayTitle,
                                cover = media.cover,
                                subtitle = media.nextEpisodeLabel(),
                                badge = ep?.let { "EP $it" },
                                modifier = Modifier.width(128.dp),
                                onClick = { onOpenAnime(media.id) },
                            )
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }

        item {
            HairlineCard(modifier = Modifier.fillMaxWidth(), contentPadding = 0.dp) {
                Row(
                    Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Acompanhe seus lançamentos",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.text,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            "Baixe episódios novos automaticamente enquanto você vive a vida.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textWeak,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(Dimens.smallRadius))
                            .background(colors.accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, tint = colors.onAccent)
                    }
                }
            }
        }
    }
}

private fun AlMedia.subtitleLine(): String {
    val parts =
        listOfNotNull(
            format,
            seasonYear?.toString(),
            averageScore?.let { "$it%" },
        )
    return parts.joinToString(" · ")
}

private fun AlMedia.nextEpisodeLabel(): String {
    val airing = nextAiringEpisode ?: return "Em lançamento"
    val seconds = airing.timeUntilAiring ?: 0
    val days = seconds / 86400
    val hours = (seconds % 86400) / 3600
    return when {
        days > 0 -> "próximo EP em ${days}d ${hours}h"
        hours > 0 -> "próximo EP em ${hours}h"
        else -> "próximo EP em breve"
    }
}

@Composable
private fun NewEpisodeCard(
    item: HomeViewModel.NewEpisodeAnime,
    onClick: () -> Unit,
) {
    val colors = LocalAniColors.current
    val media = item.entry.media ?: return
    HairlineCard(
        modifier = Modifier.width(282.dp),
        onClick = onClick,
        contentPadding = 10.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CoverImage(
                url = media.cover,
                modifier = Modifier.width(60.dp).height(84.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    media.displayTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                val statusText =
                    when {
                        item.finished -> "Finalizado · você viu ${item.watched} de ${item.aired}"
                        item.behind > 0 -> "Você viu EP ${item.watched} · já saiu EP ${item.aired}"
                        else ->
                            "Próximo EP ${item.nextEpisode} ${timeUntilAiring(item.airingAt)} · você viu ${item.watched}"
                    }
                Text(
                    statusText,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textWeak,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(7.dp))
                if (item.behind > 0) {
                    Pill(
                        text = if (item.behind == 1) "1 episódio atrasado" else "${item.behind} episódios atrasados",
                        color = colors.onAccent,
                        background = colors.accent,
                        border = null,
                    )
                } else {
                    Pill(
                        text = "Em dia",
                        color = colors.teal,
                    )
                }
            }
        }
    }
}

private fun timeUntilAiring(airingAt: Long?): String {
    if (airingAt == null) return "em breve"
    val seconds = (airingAt - System.currentTimeMillis() / 1000).coerceAtLeast(0)
    val days = seconds / 86400
    val hours = (seconds % 86400) / 3600
    val minutes = (seconds % 3600) / 60
    return when {
        days > 0 -> "sai em ${days}d ${hours}h"
        hours > 0 -> "sai em ${hours}h ${minutes}m"
        else -> "sai em ${minutes}m"
    }
}

@Composable
private fun ContinueCard(
    entry: HistoryEntry,
    onClick: () -> Unit,
) {
    val colors = LocalAniColors.current
    val total = entry.totalEpisodes
    val progress =
        if (total > 0) {
            (entry.watchedEpisodes.size.toFloat() / total).coerceIn(0f, 1f)
        } else if (entry.episodeNumber > 0) {
            (entry.episodeNumber.toFloat() / (entry.episodeNumber + 1)).coerceIn(0f, 1f)
        } else {
            0f
        }
    HairlineCard(
        modifier = Modifier.width(260.dp),
        onClick = onClick,
        contentPadding = 10.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CoverImage(
                url = entry.cover,
                modifier = Modifier.width(60.dp).height(84.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    entry.animeTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    buildString {
                        append("EP ${entry.episodeNumber}")
                        if (total > 0) append(" de $total")
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.accent,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    entry.source,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textTertiary,
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.border),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(progress)
                            .height(3.dp)
                            .background(colors.accent),
                    )
                }
            }
        }
    }
}
