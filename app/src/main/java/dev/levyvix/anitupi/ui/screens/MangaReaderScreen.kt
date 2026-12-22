package dev.levyvix.anitupi.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.levyvix.anitupi.ui.MangaReaderViewModel
import dev.levyvix.anitupi.ui.components.EmptyState
import dev.levyvix.anitupi.ui.components.ErrorState
import dev.levyvix.anitupi.ui.components.LoadingState
import dev.levyvix.anitupi.ui.theme.LocalAniColors

@Composable
fun MangaReaderScreen(
    viewModel: MangaReaderViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = LocalAniColors.current
    val listState = rememberLazyListState()
    val pages = state.pages
    val currentPage by remember(pages) {
        derivedStateOf {
            if (pages.isEmpty()) {
                0
            } else {
                (listState.firstVisibleItemIndex + 1).coerceIn(1, pages.size)
            }
        }
    }
    val indicator =
        when {
            state.loading -> "Carregando páginas…"
            state.error != null -> "Falha ao carregar"
            pages.isNotEmpty() -> "Página $currentPage de ${pages.size}"
            else -> "Nenhuma página"
        }

    Box(Modifier.fillMaxSize().background(colors.canvas)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar", tint = colors.text)
                }
                Spacer(Modifier.width(4.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Leitor de mangá",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.text,
                    )
                    Text(
                        indicator,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textWeak,
                    )
                }
            }
            when {
                state.loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        LoadingState(label = "Carregando páginas…")
                    }
                }
                state.error != null -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        ErrorState(
                            message = state.error.orEmpty(),
                            onRetry = viewModel::retry,
                        )
                    }
                }
                pages.isEmpty() -> {
                    EmptyState(
                        icon = Icons.AutoMirrored.Rounded.MenuBook,
                        title = "Nenhuma página encontrada",
                        description = "Este capítulo não tem páginas disponíveis no MangaDex.",
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        state = listState,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        itemsIndexed(
                            items = pages,
                            key = { index, url -> "$index-$url" },
                        ) { index, url ->
                            AsyncImage(
                                model = url,
                                contentDescription = "Página ${index + 1}",
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
}
