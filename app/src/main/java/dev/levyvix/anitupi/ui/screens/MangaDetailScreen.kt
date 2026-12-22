package dev.levyvix.anitupi.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.levyvix.anitupi.data.manga.MangaChapter
import dev.levyvix.anitupi.data.manga.MangaFormat
import dev.levyvix.anitupi.ui.MangaDetailViewModel
import dev.levyvix.anitupi.ui.components.CoverImage
import dev.levyvix.anitupi.ui.components.EmptyState
import dev.levyvix.anitupi.ui.components.ErrorState
import dev.levyvix.anitupi.ui.components.HairlineCard
import dev.levyvix.anitupi.ui.components.LoadingState
import dev.levyvix.anitupi.ui.components.Pill
import dev.levyvix.anitupi.ui.components.PrimaryButton
import dev.levyvix.anitupi.ui.components.SectionHeader
import dev.levyvix.anitupi.ui.theme.LocalAniColors

@Composable
fun MangaDetailScreen(
    viewModel: MangaDetailViewModel,
    onBack: () -> Unit,
    onRead: (String) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val colors = LocalAniColors.current
    val detail = state.detail
    val lastRead =
        remember(history, detail?.id) {
            detail?.let { manga -> history.firstOrNull { it.mangaId == manga.id } }
        }
    val description = remember(detail?.description) { MangaFormat.cleanDescription(detail?.description) }
    val descriptionIsLong =
        description != null && (description.length > 350 || description.lines().size > 6)
    var descriptionExpanded by rememberSaveable(detail?.id) { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(colors.canvas)) {
        when {
            state.loading -> {
                Column(Modifier.fillMaxSize()) {
                    DetailBackRow(onBack = onBack)
                    LoadingState(label = "Carregando mangá…", modifier = Modifier.weight(1f))
                }
            }
            state.error != null && detail == null -> {
                Column(Modifier.fillMaxSize()) {
                    DetailBackRow(onBack = onBack)
                    ErrorState(
                        message = "Não foi possível carregar o mangá. ${state.error}",
                        onRetry = viewModel::retry,
                    )
                }
            }
            detail != null -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
                ) {
                    item {
                        DetailBackRow(onBack = onBack)
                        Spacer(Modifier.height(10.dp))
                    }
                    item {
                        Row(verticalAlignment = Alignment.Top) {
                            CoverImage(
                                url = detail.coverUrl,
                                modifier = Modifier.width(112.dp).height(160.dp),
                            )
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    detail.title,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = colors.text,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(8.dp))
                                val status = MangaFormat.statusLabel(detail.status)
                                if (status != null || detail.year != null) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (status != null) Pill(status)
                                        detail.year?.let { Pill(it.toString()) }
                                    }
                                }
                                if (detail.tags.isNotEmpty()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        detail.tags.take(4).joinToString(" · "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textTertiary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                    if (description != null) {
                        item {
                            Spacer(Modifier.height(16.dp))
                            Column {
                                Text(
                                    description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textWeak,
                                    maxLines = if (descriptionIsLong && !descriptionExpanded) 8 else Int.MAX_VALUE,
                                    overflow =
                                        if (descriptionIsLong && !descriptionExpanded) {
                                            TextOverflow.Ellipsis
                                        } else {
                                            TextOverflow.Clip
                                        },
                                )
                                if (descriptionIsLong) {
                                    TextButton(
                                        onClick = { descriptionExpanded = !descriptionExpanded },
                                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
                                    ) {
                                        Text(
                                            if (descriptionExpanded) "Mostrar menos" else "Ler mais",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colors.accent,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (lastRead != null) {
                        item {
                            Spacer(Modifier.height(16.dp))
                            PrimaryButton(
                                text = MangaFormat.continueLabel(lastRead.chapterNumber),
                                onClick = {
                                    val target = state.chapters.firstOrNull { it.id == lastRead.chapterId }
                                    if (target != null) {
                                        viewModel.openChapter(target)
                                        onRead(target.id)
                                    } else {
                                        onRead(lastRead.chapterId)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                icon = Icons.AutoMirrored.Rounded.ArrowForward,
                            )
                        }
                    }
                    item {
                        Spacer(Modifier.height(20.dp))
                        val count =
                            if (!state.chaptersLoading && state.chaptersError == null && state.chapters.isNotEmpty()) {
                                " · ${state.chapters.size}"
                            } else {
                                ""
                            }
                        SectionHeader(title = "Capítulos$count")
                    }
                    when {
                        state.chaptersLoading -> {
                            item { LoadingState(label = "Carregando capítulos…") }
                        }
                        state.chaptersError != null -> {
                            item {
                                ErrorState(
                                    message = "Não foi possível carregar os capítulos. ${state.chaptersError}",
                                    onRetry = viewModel::retry,
                                )
                            }
                        }
                        state.chapters.isEmpty() -> {
                            item {
                                EmptyState(
                                    icon = Icons.AutoMirrored.Rounded.MenuBook,
                                    title = "Nenhum capítulo em português",
                                    description = "Este mangá ainda não tem capítulos traduzidos para pt-BR no MangaDex.",
                                )
                            }
                        }
                        else -> {
                            items(state.chapters, key = { it.id }) { chapter ->
                                ChapterRow(
                                    chapter = chapter,
                                    highlighted = chapter.id == lastRead?.chapterId,
                                    onClick = {
                                        viewModel.openChapter(chapter)
                                        onRead(chapter.id)
                                    },
                                )
                                Spacer(Modifier.height(8.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailBackRow(onBack: () -> Unit) {
    val colors = LocalAniColors.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar", tint = colors.text)
        }
        Spacer(Modifier.width(4.dp))
        Text("Detalhes", style = MaterialTheme.typography.titleLarge, color = colors.text)
    }
}

@Composable
private fun ChapterRow(
    chapter: MangaChapter,
    highlighted: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalAniColors.current
    HairlineCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        contentPadding = 12.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    MangaFormat.chapterLabel(chapter.number, chapter.title),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta =
                    listOfNotNull(
                        chapter.volume?.let { "Vol. $it" },
                        chapter.pages?.takeIf { it > 0 }?.let { "$it páginas" },
                    ).joinToString(" · ")
                if (meta.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textTertiary,
                    )
                }
            }
            if (highlighted) {
                Spacer(Modifier.width(8.dp))
                Pill(
                    text = "Último lido",
                    color = colors.onAccent,
                    background = colors.accent,
                    border = null,
                )
            }
            Spacer(Modifier.width(6.dp))
            Icon(
                Icons.AutoMirrored.Rounded.ArrowForward,
                null,
                tint = colors.textTertiary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
