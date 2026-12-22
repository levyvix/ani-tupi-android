package dev.levyvix.anitupi.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.levyvix.anitupi.data.anilist.AlMedia
import dev.levyvix.anitupi.data.model.SearchFilter
import dev.levyvix.anitupi.data.model.SearchHit
import dev.levyvix.anitupi.ui.SearchViewModel
import dev.levyvix.anitupi.ui.components.CoverImage
import dev.levyvix.anitupi.ui.components.EmptyState
import dev.levyvix.anitupi.ui.components.HairlineCard
import dev.levyvix.anitupi.ui.components.LoadingState
import dev.levyvix.anitupi.ui.components.Pill
import dev.levyvix.anitupi.ui.components.ScreenTitle
import dev.levyvix.anitupi.ui.theme.Dimens
import dev.levyvix.anitupi.ui.theme.LocalAniColors

@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    pluginNames: Map<String, String>,
    onOpenAnime: (Int) -> Unit,
    onOpenSource: (title: String, source: String, url: String) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val recentSearches by viewModel.recentSearches.collectAsStateWithLifecycle()
    val colors = LocalAniColors.current
    val focusManager = LocalFocusManager.current
    var tab by rememberSaveable { mutableStateOf(0) }
    var selectedSource by rememberSaveable { mutableStateOf<String?>(null) }
    val availableSources = remember(state.pluginResults) { SearchFilter.availableSources(state.pluginResults) }
    val activeSource = selectedSource?.takeIf { it in availableSources }
    val filteredResults = remember(state.pluginResults, activeSource) { SearchFilter.bySource(state.pluginResults, activeSource) }

    fun submit() {
        focusManager.clearFocus()
        viewModel.search()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
    ) {
        item {
            ScreenTitle("Buscar", subtitle = "Todas as fontes e o catálogo do AniList de uma vez.")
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
                                "Ex.: Frieren, Dandadan, One Piece…",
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
            item {
                if (recentSearches.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Buscas recentes",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.text,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "Limpar",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.accent,
                            modifier =
                                Modifier
                                    .clip(RoundedCornerShape(Dimens.smallRadius))
                                    .clickable { viewModel.clearRecentSearches() }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        recentSearches.forEach { recent ->
                            Row(
                                Modifier
                                    .clip(RoundedCornerShape(Dimens.smallRadius))
                                    .background(colors.surface)
                                    .border(1.dp, colors.border, RoundedCornerShape(Dimens.smallRadius)),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    recent,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.textWeak,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier =
                                        Modifier
                                            .clickable {
                                                viewModel.onQueryChange(recent)
                                                submit()
                                            }.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                )
                                Box(
                                    Modifier
                                        .size(36.dp)
                                        .clickable { viewModel.removeRecentSearch(recent) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        "Remover $recent",
                                        tint = colors.textTertiary,
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
                Text(
                    "Sugestões",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                )
                Spacer(Modifier.height(10.dp))
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("Frieren", "Dandadan", "Jujutsu Kaisen").forEach { suggestion ->
                        Box(
                            Modifier
                                .background(colors.surface, RoundedCornerShape(Dimens.smallRadius))
                                .border(1.dp, colors.border, RoundedCornerShape(Dimens.smallRadius))
                                .clickable {
                                    viewModel.onQueryChange(suggestion)
                                    submit()
                                }.padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(suggestion, style = MaterialTheme.typography.labelLarge, color = colors.textWeak)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "A busca consulta todas as fontes habilitadas em paralelo e também o AniList para metadados, capas e sinopse.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textTertiary,
                )
            }
        } else if (state.pluginResults.isEmpty() &&
            state.anilistResults.isEmpty() &&
            (state.loading || !state.pluginsDone || state.anilistLoading)
        ) {
            item { LoadingState(label = "Procurando em todas as fontes…") }
        } else {
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(colors.surface, RoundedCornerShape(Dimens.smallRadius))
                        .border(1.dp, colors.border, RoundedCornerShape(Dimens.smallRadius))
                        .padding(3.dp),
                ) {
                    SegmentTab(
                        label = "Fontes · ${state.pluginResults.size}" + if (!state.pluginsDone) "…" else "",
                        selected = tab == 0,
                        modifier = Modifier.weight(1f),
                        onClick = { tab = 0 },
                    )
                    SegmentTab(
                        label = "AniList · ${state.anilistResults.size}" + if (state.anilistLoading) "…" else "",
                        selected = tab == 1,
                        modifier = Modifier.weight(1f),
                        onClick = { tab = 1 },
                    )
                }
                if (tab == 0 && state.pluginResults.isNotEmpty() && !state.pluginsDone) {
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        CircularProgressIndicator(
                            color = colors.accent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            "Buscando em mais fontes… os resultados aparecem assim que cada uma responde",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textTertiary,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            if (tab == 0 && state.pluginResults.isNotEmpty()) {
                item {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SourceFilterChip(
                            label = "Todas",
                            selected = activeSource == null,
                            onClick = { selectedSource = null },
                        )
                        availableSources.forEach { source ->
                            SourceFilterChip(
                                label = pluginNames[source] ?: source,
                                selected = activeSource == source,
                                onClick = { selectedSource = source },
                            )
                        }
                    }
                    if (activeSource != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "${filteredResults.size} de ${state.pluginResults.size} resultados em " +
                                (pluginNames[activeSource] ?: activeSource),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textTertiary,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
            if (tab == 0) {
                if (state.pluginResults.isEmpty()) {
                    item {
                        if (!state.pluginsDone) {
                            LoadingState(label = "Procurando nas fontes…")
                        } else {
                            EmptyState(
                                icon = Icons.Rounded.Search,
                                title = "Nenhuma fonte retornou resultados",
                                description = "Tente o título em romaji ou em inglês, ou verifique as fontes habilitadas em Ajustes.",
                            )
                        }
                    }
                } else if (filteredResults.isEmpty()) {
                    item {
                        EmptyState(
                            icon = Icons.Rounded.Search,
                            title = "Nenhum resultado nesta fonte",
                            description = "Escolha outra fonte ou toque em Todas para ver todos os resultados.",
                        )
                    }
                }
                items(filteredResults, key = { it.normalizedTitle }) { hit ->
                    SourceResultCard(hit = hit, pluginNames = pluginNames, onOpenSource = onOpenSource)
                    Spacer(Modifier.height(10.dp))
                }
            } else {
                if (state.anilistResults.isEmpty()) {
                    item {
                        if (state.anilistLoading) {
                            LoadingState(label = "Buscando no AniList…")
                        } else {
                            EmptyState(
                                icon = Icons.Rounded.Search,
                                title = "Nada no AniList",
                                description = state.error ?: "Nenhum anime do catálogo corresponde a essa busca.",
                            )
                        }
                    }
                }
                items(state.anilistResults, key = { it.id }) { media ->
                    AniListResultRow(media = media, onClick = { onOpenAnime(media.id) })
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }
}

@Composable
private fun SourceFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = LocalAniColors.current
    val shape = RoundedCornerShape(Dimens.pillRadius)
    Box(
        Modifier
            .clip(shape)
            .background(if (selected) colors.accent else colors.surface, shape)
            .border(1.dp, if (selected) colors.accent else colors.border, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) colors.onAccent else colors.textWeak,
            maxLines = 1,
        )
    }
}

@Composable
private fun SegmentTab(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalAniColors.current
    Box(
        modifier
            .background(
                if (selected) colors.surfaceRaised else colors.surface,
                RoundedCornerShape(6.dp),
            ).clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) colors.text else colors.textWeak,
        )
    }
}

@Composable
private fun SourceResultCard(
    hit: SearchHit,
    pluginNames: Map<String, String>,
    onOpenSource: (String, String, String) -> Unit,
) {
    val colors = LocalAniColors.current
    HairlineCard(modifier = Modifier.fillMaxWidth()) {
        Column {
            Text(
                hit.title,
                style = MaterialTheme.typography.titleMedium,
                color = colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                hit.sources.forEach { source ->
                    Box(
                        Modifier
                            .background(colors.surfaceRaised, RoundedCornerShape(Dimens.pillRadius))
                            .border(1.dp, colors.border, RoundedCornerShape(Dimens.pillRadius))
                            .clickable { onOpenSource(hit.title, source.source, source.url) }
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                    ) {
                        Text(
                            pluginNames[source.source] ?: source.source,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.teal,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AniListResultRow(
    media: AlMedia,
    onClick: () -> Unit,
) {
    val colors = LocalAniColors.current
    HairlineCard(modifier = Modifier.fillMaxWidth(), onClick = onClick, contentPadding = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CoverImage(url = media.cover, modifier = Modifier.width(56.dp).height(78.dp))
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
                Text(
                    listOfNotNull(
                        media.format,
                        media.seasonYear?.toString(),
                        media.averageScore?.let { "$it%" },
                        media.status?.let { statusLabel(it) },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textWeak,
                )
                if (!media.genres.isNullOrEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        media.genres.take(3).forEach { genre ->
                            Pill(genre)
                        }
                    }
                }
            }
        }
    }
}

fun statusLabel(raw: String): String =
    when (raw) {
        "RELEASING" -> "Em lançamento"
        "FINISHED" -> "Finalizado"
        "NOT_YET_RELEASED" -> "Em breve"
        "CANCELLED" -> "Cancelado"
        "HIATUS" -> "Em hiato"
        else -> raw
    }
