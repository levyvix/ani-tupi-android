package dev.levyvix.anitupi.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.levyvix.anitupi.data.anilist.AlMedia
import dev.levyvix.anitupi.data.anilist.BrowseFilters
import dev.levyvix.anitupi.data.anilist.BrowseGenres
import dev.levyvix.anitupi.data.anilist.BrowseSort
import dev.levyvix.anitupi.data.anilist.MediaFormat
import dev.levyvix.anitupi.data.anilist.MediaSeason
import dev.levyvix.anitupi.data.anilist.MediaStatus
import dev.levyvix.anitupi.ui.BrowseViewModel
import dev.levyvix.anitupi.ui.components.ChoiceChip
import dev.levyvix.anitupi.ui.components.CoverImage
import dev.levyvix.anitupi.ui.components.EmptyState
import dev.levyvix.anitupi.ui.components.ErrorState
import dev.levyvix.anitupi.ui.components.LoadingState
import dev.levyvix.anitupi.ui.components.ScreenTitle
import dev.levyvix.anitupi.ui.components.SecondaryButton
import dev.levyvix.anitupi.ui.theme.LocalAniColors

private enum class FilterSheet(
    val title: String,
) {
    SORT("Ordenar por"),
    SEASON("Temporada"),
    YEAR("Ano"),
    FORMAT("Formato"),
    STATUS("Status"),
    GENRE("Gênero"),
}

@Composable
fun BrowseScreen(
    viewModel: BrowseViewModel,
    onBack: () -> Unit,
    onOpenAnime: (Int) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = LocalAniColors.current
    val gridState = rememberLazyGridState()
    var sheet by remember { mutableStateOf<FilterSheet?>(null) }

    val shouldLoadMore by remember(gridState) {
        derivedStateOf {
            val info = gridState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: return@derivedStateOf false
            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 6
        }
    }
    LaunchedEffect(
        shouldLoadMore,
        state.hasNext,
        state.loading,
        state.loadingMore,
        state.error,
        state.filters,
    ) {
        if (shouldLoadMore &&
            state.hasNext &&
            !state.loading &&
            !state.loadingMore &&
            state.error == null &&
            state.items.isNotEmpty()
        ) {
            viewModel.loadMore()
        }
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        state = gridState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar", tint = colors.text)
                }
                Spacer(Modifier.width(4.dp))
                ScreenTitle(
                    title = "Explorar",
                    subtitle = "Catálogo do AniList por temporada, ano e mais.",
                    modifier = Modifier.weight(1f),
                )
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val down = Icons.Rounded.ExpandMore
                    ChoiceChip(
                        label = state.filters.sort.label,
                        selected = state.filters.sort != BrowseSort.POPULARITY,
                        onClick = { sheet = FilterSheet.SORT },
                        trailingIcon = down,
                    )
                    ChoiceChip(
                        label = state.filters.season?.label ?: "Temporada",
                        selected = state.filters.season != null,
                        onClick = { sheet = FilterSheet.SEASON },
                        trailingIcon = down,
                    )
                    ChoiceChip(
                        label = state.filters.year?.toString() ?: "Ano",
                        selected = state.filters.year != null,
                        onClick = { sheet = FilterSheet.YEAR },
                        trailingIcon = down,
                    )
                    ChoiceChip(
                        label = state.filters.format?.label ?: "Formato",
                        selected = state.filters.format != null,
                        onClick = { sheet = FilterSheet.FORMAT },
                        trailingIcon = down,
                    )
                    ChoiceChip(
                        label = state.filters.status?.label ?: "Status",
                        selected = state.filters.status != null,
                        onClick = { sheet = FilterSheet.STATUS },
                        trailingIcon = down,
                    )
                    ChoiceChip(
                        label =
                            state.filters.genre
                                ?.let { raw -> BrowseGenres.firstOrNull { it.raw == raw }?.label ?: raw }
                                ?: "Gênero",
                        selected = state.filters.genre != null,
                        onClick = { sheet = FilterSheet.GENRE },
                        trailingIcon = down,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (state.loading) "Carregando…" else resultCountLabel(state.items.size, state.hasNext),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textWeak,
                        modifier = Modifier.weight(1f),
                    )
                    if (state.filters.hasActiveFilters) {
                        Text(
                            "Limpar filtros",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.accent,
                            modifier =
                                Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { viewModel.clearFilters() }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
        when {
            state.loading -> {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    LoadingState(label = "Carregando catálogo do AniList…")
                }
            }
            state.error != null && state.items.isEmpty() -> {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    ErrorState(
                        message = "Não foi possível carregar o catálogo. ${state.error}",
                        onRetry = viewModel::retry,
                    )
                }
            }
            state.items.isEmpty() -> {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(
                        icon = Icons.Rounded.Explore,
                        title = "Nenhum anime com esses filtros",
                        description = "Tente mudar a temporada, o ano ou o formato selecionado.",
                        action =
                            if (state.filters.hasActiveFilters) {
                                { SecondaryButton("Limpar filtros", viewModel::clearFilters) }
                            } else {
                                null
                            },
                    )
                }
            }
            else -> {
                items(state.items, key = { it.id }) { media ->
                    BrowseGridTile(media = media, onClick = { onOpenAnime(media.id) })
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    when {
                        state.loadingMore -> {
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CircularProgressIndicator(
                                    color = colors.accent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Carregando mais…",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.textWeak,
                                )
                            }
                        }
                        state.error != null -> {
                            Column(
                                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    "Não foi possível carregar mais. ${state.error}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.danger,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(Modifier.height(8.dp))
                                SecondaryButton("Tentar de novo", viewModel::retry)
                            }
                        }
                        !state.hasNext -> {
                            Text(
                                "Você chegou ao fim dos resultados.",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textTertiary,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }
    }

    val currentSheet = sheet
    if (currentSheet != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { sheet = null },
            sheetState = sheetState,
            containerColor = colors.surface,
            contentColor = colors.text,
        ) {
            FilterSheetContent(
                sheet = currentSheet,
                filters = state.filters,
                onSort = {
                    viewModel.setSort(it)
                    sheet = null
                },
                onSeason = {
                    viewModel.setSeason(it)
                    sheet = null
                },
                onYear = {
                    viewModel.setYear(it)
                    sheet = null
                },
                onFormat = {
                    viewModel.setFormat(it)
                    sheet = null
                },
                onStatus = {
                    viewModel.setStatus(it)
                    sheet = null
                },
                onGenre = {
                    viewModel.setGenre(it)
                    sheet = null
                },
            )
        }
    }
}

private fun resultCountLabel(
    count: Int,
    hasNext: Boolean,
): String {
    val base = if (count == 1) "1 anime" else "$count animes"
    return if (hasNext) "$base+" else base
}

@Composable
private fun BrowseGridTile(
    media: AlMedia,
    onClick: () -> Unit,
) {
    val colors = LocalAniColors.current
    Column(Modifier.clickable(onClick = onClick)) {
        CoverImage(url = media.cover, modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f))
        Spacer(Modifier.height(6.dp))
        Text(
            media.displayTitle,
            style = MaterialTheme.typography.titleSmall,
            color = colors.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            listOfNotNull(
                media.format,
                media.seasonYear?.toString(),
                media.averageScore?.let { "$it%" },
            ).joinToString(" · "),
            style = MaterialTheme.typography.labelSmall,
            color = colors.textTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FilterSheetContent(
    sheet: FilterSheet,
    filters: BrowseFilters,
    onSort: (BrowseSort) -> Unit,
    onSeason: (MediaSeason?) -> Unit,
    onYear: (Int?) -> Unit,
    onFormat: (MediaFormat?) -> Unit,
    onStatus: (MediaStatus?) -> Unit,
    onGenre: (String?) -> Unit,
) {
    val colors = LocalAniColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 28.dp),
    ) {
        Text(sheet.title, style = MaterialTheme.typography.titleLarge, color = colors.text)
        Spacer(Modifier.height(12.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (sheet) {
                FilterSheet.SORT -> {
                    BrowseSort.entries.forEach { sort ->
                        ChoiceChip(
                            label = sort.label,
                            selected = filters.sort == sort,
                            onClick = { onSort(sort) },
                        )
                    }
                }
                FilterSheet.SEASON -> {
                    ChoiceChip(
                        label = "Qualquer temporada",
                        selected = filters.season == null,
                        onClick = { onSeason(null) },
                    )
                    MediaSeason.entries.forEach { season ->
                        ChoiceChip(
                            label = season.label,
                            selected = filters.season == season,
                            onClick = { onSeason(season) },
                        )
                    }
                }
                FilterSheet.YEAR -> {
                    ChoiceChip(
                        label = "Qualquer ano",
                        selected = filters.year == null,
                        onClick = { onYear(null) },
                    )
                    val currentYear = MediaSeason.currentYear()
                    ((currentYear + 1) downTo 1950).forEach { year ->
                        ChoiceChip(
                            label = year.toString(),
                            selected = filters.year == year,
                            onClick = { onYear(year) },
                        )
                    }
                }
                FilterSheet.FORMAT -> {
                    ChoiceChip(
                        label = "Qualquer formato",
                        selected = filters.format == null,
                        onClick = { onFormat(null) },
                    )
                    MediaFormat.entries.forEach { format ->
                        ChoiceChip(
                            label = format.label,
                            selected = filters.format == format,
                            onClick = { onFormat(format) },
                        )
                    }
                }
                FilterSheet.STATUS -> {
                    ChoiceChip(
                        label = "Qualquer status",
                        selected = filters.status == null,
                        onClick = { onStatus(null) },
                    )
                    MediaStatus.entries.forEach { status ->
                        ChoiceChip(
                            label = status.label,
                            selected = filters.status == status,
                            onClick = { onStatus(status) },
                        )
                    }
                }
                FilterSheet.GENRE -> {
                    ChoiceChip(
                        label = "Qualquer gênero",
                        selected = filters.genre == null,
                        onClick = { onGenre(null) },
                    )
                    BrowseGenres.forEach { genre ->
                        ChoiceChip(
                            label = genre.label,
                            selected = filters.genre == genre.raw,
                            onClick = { onGenre(genre.raw) },
                        )
                    }
                }
            }
        }
    }
}
