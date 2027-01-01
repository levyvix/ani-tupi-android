package dev.levyvix.anitupi.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.levyvix.anitupi.data.manga.MangaHistoryEntry
import dev.levyvix.anitupi.data.manga.MangaSummary
import dev.levyvix.anitupi.domain.MangaFormat
import dev.levyvix.anitupi.ui.MangaViewModel
import dev.levyvix.anitupi.ui.components.CoverImage
import dev.levyvix.anitupi.ui.components.EmptyState
import dev.levyvix.anitupi.ui.components.ErrorState
import dev.levyvix.anitupi.ui.components.HairlineCard
import dev.levyvix.anitupi.ui.components.LoadingState
import dev.levyvix.anitupi.ui.components.PosterTile
import dev.levyvix.anitupi.ui.components.ScreenTitle
import dev.levyvix.anitupi.ui.components.SectionHeader
import dev.levyvix.anitupi.ui.theme.Dimens
import dev.levyvix.anitupi.ui.theme.LocalAniColors

@Composable
fun MangaScreen(
    viewModel: MangaViewModel,
    onBack: () -> Unit,
    onOpenManga: (String) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val history by viewModel.mangaHistory.collectAsStateWithLifecycle()
    val colors = LocalAniColors.current
    val focusManager = LocalFocusManager.current

    fun submit() {
        focusManager.clearFocus()
        viewModel.search()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar", tint = colors.text)
                }
                Spacer(Modifier.width(4.dp))
                ScreenTitle(
                    title = "Mangás",
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(14.dp))
        }

        item {
            HairlineCard(modifier = Modifier.fillMaxWidth(), contentPadding = 0.dp) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Search, null, tint = colors.textWeak, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f).padding(vertical = 14.dp)) {
                        if (state.query.isEmpty()) {
                            Text(
                                "Buscar mangá…",
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.textTertiary,
                            )
                        }
                        BasicTextField(
                            value = state.query,
                            onValueChange = viewModel::onQueryChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.text),
                            cursorBrush = SolidColor(colors.accent),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { submit() }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (state.query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onQueryChange("") }) {
                            Icon(Icons.Rounded.Close, "Limpar", tint = colors.textWeak, modifier = Modifier.size(18.dp))
                        }
                    }
                    Box(
                        Modifier
                            .size(36.dp)
                            .background(colors.accent, RoundedCornerShape(Dimens.smallRadius))
                            .clickable { submit() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Search, "Buscar", tint = colors.onAccent, modifier = Modifier.size(19.dp))
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        if (!state.searched) {
            if (history.isNotEmpty()) {
                item { SectionHeader(title = "Continuar lendo") }
                items(history, key = { "history-${it.mangaId}" }) { entry ->
                    MangaHistoryRow(entry = entry, onClick = { onOpenManga(entry.mangaId) })
                    Spacer(Modifier.height(10.dp))
                }
            }
            item { SectionHeader(title = "Populares") }
            when {
                state.loading -> {
                    item { LoadingState() }
                }
                state.error != null && state.popular.isEmpty() -> {
                    item {
                        ErrorState(
                            message = "Não foi possível carregar os mangás. ${state.error}",
                            onRetry = viewModel::loadPopular,
                        )
                    }
                }
                state.popular.isEmpty() -> {
                    item {
                        EmptyState(
                            icon = Icons.AutoMirrored.Rounded.MenuBook,
                            title = "Nenhum mangá popular encontrado",
                        )
                    }
                }
                else -> {
                    items(state.popular.chunked(3), key = { row -> "popular-${row.first().id}" }) { row ->
                        MangaPosterRow(row = row, onOpenManga = onOpenManga)
                        Spacer(Modifier.height(14.dp))
                    }
                }
            }
        } else if (state.searching) {
            item { LoadingState() }
        } else if (state.searchError != null) {
            item {
                ErrorState(
                    message = state.searchError.orEmpty(),
                    onRetry = viewModel::search,
                )
            }
        } else if (state.results.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Rounded.Search,
                    title = "Nenhum mangá encontrado",
                )
            }
        } else {
            item { SectionHeader(title = "Resultados · ${state.results.size}") }
            items(state.results.chunked(3), key = { row -> "result-${row.first().id}" }) { row ->
                MangaPosterRow(row = row, onOpenManga = onOpenManga)
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}

@Composable
private fun MangaPosterRow(
    row: List<MangaSummary>,
    onOpenManga: (String) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        row.forEach { manga ->
            PosterTile(
                title = manga.title,
                cover = manga.coverUrl,
                subtitle = manga.englishTitle ?: MangaFormat.statusLabel(manga.status),
                modifier = Modifier.weight(1f),
                onClick = { onOpenManga(manga.id) },
            )
        }
        repeat(3 - row.size) {
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun MangaHistoryRow(
    entry: MangaHistoryEntry,
    onClick: () -> Unit,
) {
    val colors = LocalAniColors.current
    HairlineCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        contentPadding = 10.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CoverImage(
                url = entry.coverUrl,
                modifier = Modifier.width(54.dp).height(76.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    entry.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (entry.englishTitle != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        entry.englishTitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textTertiary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    MangaFormat.chapterLabel(entry.chapterNumber, entry.chapterTitle),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textWeak,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.AutoMirrored.Rounded.ArrowForward,
                null,
                tint = colors.textTertiary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
