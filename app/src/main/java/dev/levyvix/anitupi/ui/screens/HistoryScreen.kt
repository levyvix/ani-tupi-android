package dev.levyvix.anitupi.ui.screens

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
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.levyvix.anitupi.data.model.HistoryEntry
import dev.levyvix.anitupi.playback.HistorySummary
import dev.levyvix.anitupi.playback.PlaybackProgress
import dev.levyvix.anitupi.ui.HistoryViewModel
import dev.levyvix.anitupi.ui.components.CoverImage
import dev.levyvix.anitupi.ui.components.EmptyState
import dev.levyvix.anitupi.ui.components.HairlineCard
import dev.levyvix.anitupi.ui.components.Pill
import dev.levyvix.anitupi.ui.components.ScreenTitle
import dev.levyvix.anitupi.ui.theme.LocalAniColors

@Composable
fun HistoryScreen(
    viewModel: HistoryViewModel,
    onBack: () -> Unit,
    onContinue: (HistoryEntry) -> Unit,
) {
    val history by viewModel.history.collectAsStateWithLifecycle()
    val colors = LocalAniColors.current
    var showClearDialog by remember { mutableStateOf(false) }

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
                    title = "Histórico",
                    subtitle = "Seus animes assistidos ficam salvos só neste aparelho.",
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(14.dp))
        }

        if (history.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Rounded.History,
                    title = "Nenhum anime no histórico",
                    description = "Os episódios que você assistir aparecem aqui para continuar de onde parou.",
                )
            }
        } else {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        HistorySummary.countLabel(history.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textWeak,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { showClearDialog = true }) {
                        Text(
                            "Limpar tudo",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.danger,
                        )
                    }
                }
            }
            items(history, key = { it.key }) { entry ->
                HistoryCard(
                    entry = entry,
                    onClick = { onContinue(entry) },
                    onRemove = { viewModel.remove(entry) },
                )
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            containerColor = colors.surface,
            title = { Text("Limpar histórico", color = colors.text) },
            text = {
                Text(
                    "Isso remove todos os animes e o progresso salvo neste aparelho. Não dá para desfazer.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textWeak,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        viewModel.clear()
                    },
                ) {
                    Text("Limpar tudo", color = colors.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Cancelar", color = colors.textWeak)
                }
            },
        )
    }
}

@Composable
private fun HistoryCard(
    entry: HistoryEntry,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = LocalAniColors.current
    val completed = PlaybackProgress.isCompleted(entry)
    val watchedLabel = HistorySummary.watchedLabel(entry)
    HairlineCard(
        modifier = Modifier.fillMaxWidth(),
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
                Spacer(Modifier.height(6.dp))
                Pill(
                    text = HistorySummary.statusLabel(entry),
                    color = if (completed) colors.success else colors.accent,
                    background = colors.surfaceRaised,
                    border = colors.border,
                )
                if (watchedLabel != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        watchedLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textWeak,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box(Modifier.padding(start = 4.dp)) {
                IconButton(onClick = onRemove, modifier = Modifier.size(36.dp)) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        "Remover do histórico",
                        tint = colors.textWeak,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }
    }
}
