package dev.levyvix.anitupi.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.levyvix.anitupi.data.anilist.AlStatus
import dev.levyvix.anitupi.data.model.AiringBinding
import dev.levyvix.anitupi.domain.AiringRules
import dev.levyvix.anitupi.domain.AudioTrack
import dev.levyvix.anitupi.domain.DownloadGroup
import dev.levyvix.anitupi.domain.DownloadRow
import dev.levyvix.anitupi.domain.DownloadRules
import dev.levyvix.anitupi.download.Downloads
import dev.levyvix.anitupi.ui.DownloadsViewModel
import dev.levyvix.anitupi.ui.components.CoverImage
import dev.levyvix.anitupi.ui.components.EmptyState
import dev.levyvix.anitupi.ui.components.HairlineCard
import dev.levyvix.anitupi.ui.components.Pill
import dev.levyvix.anitupi.ui.components.PrimaryButton
import dev.levyvix.anitupi.ui.components.ScreenTitle
import dev.levyvix.anitupi.ui.components.SecondaryButton
import dev.levyvix.anitupi.ui.components.SectionHeader
import dev.levyvix.anitupi.ui.theme.Dimens
import dev.levyvix.anitupi.ui.theme.LocalAniColors

@Composable
fun DownloadsScreen(
    viewModel: DownloadsViewModel,
    pluginNames: Map<String, String>,
    onOpenAnime: (Int) -> Unit,
    onPlayOffline: (DownloadRow) -> Unit,
    onOpenLibrary: () -> Unit,
) {
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val paused by viewModel.paused.collectAsStateWithLifecycle()
    val bindings by viewModel.bindings.collectAsStateWithLifecycle()
    val lists by viewModel.lists.collectAsStateWithLifecycle()
    val token by viewModel.token.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val colors = LocalAniColors.current
    var tab by rememberSaveable { mutableStateOf(0) }
    var expandedGroups by rememberSaveable { mutableStateOf(listOf<String>()) }
    val toggleGroup: (String) -> Unit = { key ->
        expandedGroups =
            if (expandedGroups.contains(key)) {
                expandedGroups - key
            } else {
                expandedGroups + key
            }
    }
    val restoreLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) viewModel.restoreDownloads(uri)
        }

    LifecycleResumeEffect(viewModel) {
        viewModel.startPolling()
        onPauseOrDispose { viewModel.stopPolling() }
    }
    LaunchedEffect(message) {
        if (message != null) {
            kotlinx.coroutines.delay(2500)
            viewModel.clearMessage()
        }
    }

    val (activeRows, failedRows, completedRows) =
        remember(rows) {
            Triple(
                rows.filter { DownloadRules.isActiveState(it.state) },
                rows.filter { it.state == Downloads.STATE_FAILED },
                rows.filter { it.state == Downloads.STATE_COMPLETED },
            )
        }
    val activeGroups = remember(activeRows) { DownloadRules.groupRows(activeRows) }
    val failedGroups = remember(failedRows) { DownloadRules.groupRows(failedRows) }
    val completedGroups = remember(completedRows) { DownloadRules.groupRows(completedRows) }
    val releasing =
        remember(lists) {
            AiringRules.monitorEntries(lists[AlStatus.CURRENT].orEmpty())
        }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
    ) {
        item {
            ScreenTitle("Downloads", subtitle = "Assista offline e acompanhe episódios em lançamento.")
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(colors.surface, RoundedCornerShape(Dimens.smallRadius))
                    .border(1.dp, colors.border, RoundedCornerShape(Dimens.smallRadius))
                    .padding(3.dp),
            ) {
                DownloadsTab("Baixados e fila", tab == 0, Modifier.weight(1f)) { tab = 0 }
                DownloadsTab("Lançamentos", tab == 1, Modifier.weight(1f)) { tab = 1 }
            }
            Spacer(Modifier.height(14.dp))
            if (message != null) {
                HairlineCard(modifier = Modifier.fillMaxWidth(), contentPadding = 12.dp) {
                    Text(message ?: "", style = MaterialTheme.typography.bodyMedium, color = colors.text)
                }
                Spacer(Modifier.height(12.dp))
            }
        }

        if (tab == 0) {
            if (rows.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Rounded.CloudDownload,
                        title = "Nada baixado ainda",
                        description =
                            "Abra um anime, escolha uma fonte e toque em Baixar " +
                                "(ou no ícone de download de um episódio) para assistir offline.",
                    )
                    Spacer(Modifier.height(14.dp))
                    SecondaryButton(
                        text = "Restaurar downloads do backup",
                        icon = Icons.Rounded.CloudDownload,
                        onClick = {
                            val initial =
                                android.provider.DocumentsContract.buildDocumentUri(
                                    "com.android.externalstorage.documents",
                                    "primary:Download/ani-tupi/downloads",
                                )
                            restoreLauncher.launch(initial)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Para guardar uma cópia dos episódios, use \"Salvar backups\" na lista de downloads. " +
                            "Depois de reinstalar, toque acima e selecione Downloads/ani-tupi/downloads para restaurar sem baixar de novo.",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textTertiary,
                    )
                }
            }
            if (activeRows.isNotEmpty()) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Fila · ${activeRows.size}",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.text,
                            modifier = Modifier.weight(1f),
                        )
                        SecondaryButton(
                            text = if (paused) "Retomar" else "Pausar",
                            icon = if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            onClick = viewModel::togglePause,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
                items(activeGroups, key = { "ag-${it.key}" }) { group ->
                    val groupKey = "a:${group.key}"
                    DownloadGroupCard(
                        group = group,
                        subtitle = activeGroupSubtitle(group),
                        expanded = expandedGroups.contains(groupKey),
                        onToggle = { toggleGroup(groupKey) },
                    ) { row ->
                        ActiveGroupRow(row = row, onRemove = { viewModel.remove(row.id) })
                    }
                    Spacer(Modifier.height(8.dp))
                }
                item { Spacer(Modifier.height(10.dp)) }
            }
            if (failedGroups.isNotEmpty()) {
                item {
                    SectionHeader("Falharam")
                }
                items(failedGroups, key = { "fg-${it.key}" }) { group ->
                    val groupKey = "f:${group.key}"
                    DownloadGroupCard(
                        group = group,
                        subtitle = failedGroupSubtitle(group),
                        expanded = expandedGroups.contains(groupKey),
                        onToggle = { toggleGroup(groupKey) },
                    ) { row ->
                        ActiveGroupRow(
                            row = row,
                            onRemove = { viewModel.remove(row.id) },
                            onRetry = { viewModel.retry(row.id) },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
                item { Spacer(Modifier.height(10.dp)) }
            }
            if (completedGroups.isNotEmpty()) {
                item {
                    Text(
                        "Disponíveis offline · ${completedRows.size}",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.text,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryButton(
                            text = "Salvar backups",
                            icon = Icons.Rounded.CloudDownload,
                            onClick = viewModel::backupCompleted,
                            modifier = Modifier.weight(1f),
                        )
                        SecondaryButton(
                            text = "Limpar concluídos",
                            onClick = viewModel::clearCompleted,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
                items(completedGroups, key = { "cg-${it.key}" }) { group ->
                    val groupKey = "c:${group.key}"
                    DownloadGroupCard(
                        group = group,
                        subtitle = episodeCountLabel(group.rows.size),
                        expanded = expandedGroups.contains(groupKey),
                        onToggle = { toggleGroup(groupKey) },
                    ) { row ->
                        CompletedGroupRow(
                            row = row,
                            onPlay = { onPlayOffline(row) },
                            onRemove = { viewModel.remove(row.id) },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        } else {
            item {
                HairlineCard(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "Monitor de lançamentos",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.text,
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    "Verifica sua lista \"Assistindo\" do AniList e baixa episódios já exibidos que você ainda não viu.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textWeak,
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Switch(
                                checked = settings.airingAutoDownload,
                                onCheckedChange = viewModel::toggleAutoDownload,
                                colors =
                                    SwitchDefaults.colors(
                                        checkedThumbColor = colors.onAccent,
                                        checkedTrackColor = colors.accent,
                                        uncheckedThumbColor = colors.textWeak,
                                        uncheckedTrackColor = colors.surfaceRaised,
                                        uncheckedBorderColor = colors.borderStrong,
                                    ),
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Text("Intervalo da verificação", style = MaterialTheme.typography.labelLarge, color = colors.textWeak)
                        Spacer(Modifier.height(7.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            listOf(15, 30, 60).forEach { minutes ->
                                val active = settings.airingPollMinutes == minutes
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(Dimens.smallRadius))
                                        .background(if (active) colors.accent else colors.surfaceRaised)
                                        .border(1.dp, if (active) colors.accent else colors.border, RoundedCornerShape(Dimens.smallRadius))
                                        .clickable { viewModel.setPollMinutes(minutes) }
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        "${minutes}min",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (active) colors.onAccent else colors.textWeak,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Notificar ao baixar", style = MaterialTheme.typography.titleSmall, color = colors.text)
                                Text(
                                    "Avisa quando novos episódios entrarem na fila",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textTertiary,
                                )
                            }
                            Switch(
                                checked = settings.airingNotifications,
                                onCheckedChange = viewModel::setNotifications,
                                colors = SwitchDefaults.colors(checkedThumbColor = colors.onAccent, checkedTrackColor = colors.accent),
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        PrimaryButton(
                            text = "Verificar agora",
                            icon = Icons.Rounded.Download,
                            onClick = viewModel::runAiringNow,
                            enabled = token != null,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            if (token == null) {
                item {
                    HairlineCard(modifier = Modifier.fillMaxWidth()) {
                        Column {
                            Text(
                                "Conecte seu AniList para usar o monitor",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.text,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "O monitor usa a sua lista \"Assistindo\" para saber quais animes acompanhar e qual foi o último episódio assistido.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textWeak,
                            )
                            Spacer(Modifier.height(12.dp))
                            SecondaryButton("Ir para a Biblioteca", onClick = onOpenLibrary, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            } else {
                item {
                    SectionHeader("Seus animes em lançamento · ${releasing.size}")
                }
                if (releasing.isEmpty()) {
                    item {
                        EmptyState(
                            icon = Icons.Rounded.CloudDownload,
                            title = "Nenhum anime em lançamento",
                            description =
                                "Quando você estiver assistindo um anime que ainda está saindo, " +
                                    "ele aparece aqui com o próximo episódio e a fonte monitorada.",
                        )
                    }
                }
                items(releasing, key = { "air-${it.id}" }) { entry ->
                    val media = entry.media ?: return@items
                    val binding: AiringBinding? = bindings.firstOrNull { it.anilistId == media.id }
                    val next = media.nextAiringEpisode
                    val finished = AiringRules.isFinished(media)
                    val aired = AiringRules.airedEpisodes(media)
                    HairlineCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onOpenAnime(media.id) },
                        contentPadding = 10.dp,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CoverImage(url = media.cover, modifier = Modifier.width(52.dp).height(74.dp))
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
                                    "Assistido: EP ${entry.progress ?: 0} · exibido: EP $aired",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.accent,
                                )
                                Spacer(Modifier.height(5.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    val nextLabel =
                                        when {
                                            finished -> "Finalizado recentemente"
                                            next != null ->
                                                "próximo EP ${next.episode} em ${timeLeft(next.timeUntilAiring ?: 0)}"
                                            else -> "em breve"
                                        }
                                    Pill(
                                        nextLabel,
                                        color = colors.teal,
                                    )
                                    if (binding != null && binding.source.isNotBlank()) {
                                        Pill(pluginNames[binding.source] ?: binding.source)
                                    }
                                }
                                if (binding == null) {
                                    Spacer(Modifier.height(5.dp))
                                    Text(
                                        "Abra o anime e toque em Monitorar para escolher a fonte.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.textTertiary,
                                    )
                                }
                            }
                            if (binding != null) {
                                Switch(
                                    checked = binding.enabled,
                                    onCheckedChange = { viewModel.setBindingEnabled(binding, it) },
                                    colors =
                                        SwitchDefaults.colors(
                                            checkedThumbColor = colors.onAccent,
                                            checkedTrackColor = colors.accent,
                                            uncheckedThumbColor = colors.textWeak,
                                            uncheckedTrackColor = colors.surfaceRaised,
                                            uncheckedBorderColor = colors.borderStrong,
                                        ),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(9.dp))
                }
            }
        }
    }
}

private fun timeLeft(seconds: Long): String {
    val days = seconds / 86400
    val hours = (seconds % 86400) / 3600
    val minutes = (seconds % 3600) / 60
    return when {
        days > 0 -> "${days}d ${hours}h"
        hours > 0 -> "${hours}h ${minutes}m"
        else -> "${minutes}m"
    }
}

@Composable
private fun DownloadsTab(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = LocalAniColors.current
    Box(
        modifier
            .background(if (selected) colors.surfaceRaised else colors.surface, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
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

private fun episodeCountLabel(count: Int): String = if (count == 1) "1 episódio" else "$count episódios"

private fun activeGroupSubtitle(group: DownloadGroup): String {
    val counts = group.rows.groupingBy { it.state }.eachCount()
    val parts =
        buildList {
            counts[Downloads.STATE_DOWNLOADING]?.let { add("$it baixando") }
            counts[Downloads.STATE_QUEUED]?.let { add("$it na fila") }
            counts[Downloads.STATE_STOPPED]?.let { add(if (it == 1) "pausado" else "$it pausados") }
            counts[Downloads.STATE_RESTARTING]?.let { add("$it reiniciando") }
        }
    val base = episodeCountLabel(group.rows.size)
    return if (parts.isEmpty()) base else "$base · ${parts.joinToString(" · ")}"
}

private fun failedGroupSubtitle(group: DownloadGroup): String {
    val count = group.rows.size
    return "${episodeCountLabel(count)} · ${if (count == 1) "falhou" else "falharam"}"
}

private fun downloadStateLabel(
    state: Int,
    percent: Int,
): String =
    when (state) {
        Downloads.STATE_DOWNLOADING -> "$percent% · baixando"
        Downloads.STATE_QUEUED -> "Na fila"
        Downloads.STATE_STOPPED -> "Pausado"
        Downloads.STATE_FAILED -> "Falhou"
        Downloads.STATE_RESTARTING -> "Reiniciando"
        else -> "Aguardando"
    }

@Composable
private fun DownloadGroupCard(
    group: DownloadGroup,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    rowContent: @Composable (DownloadRow) -> Unit,
) {
    val colors = LocalAniColors.current
    HairlineCard(modifier = Modifier.fillMaxWidth(), contentPadding = 0.dp) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverImage(url = group.cover, modifier = Modifier.width(46.dp).height(64.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        group.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textWeak,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Recolher downloads" else "Mostrar downloads",
                    tint = colors.textWeak,
                )
            }
            if (expanded) {
                group.rows.forEachIndexed { index, row ->
                    if (index == 0) {
                        Box(
                            Modifier
                                .padding(horizontal = 12.dp)
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(colors.border),
                        )
                    }
                    rowContent(row)
                    if (index < group.rows.lastIndex) {
                        Box(
                            Modifier
                                .padding(horizontal = 12.dp)
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(colors.border),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveGroupRow(
    row: DownloadRow,
    onRemove: () -> Unit,
    onRetry: (() -> Unit)? = null,
) {
    val colors = LocalAniColors.current
    val total = row.contentLength
    val fraction = if (total > 0) (row.bytesDownloaded.toFloat() / total).coerceIn(0f, 1f) else 0f
    val percent = (fraction * 100).toInt()
    val stateLabel = downloadStateLabel(row.state, percent)
    val episodeTitle = row.meta?.episodeTitle?.takeIf { it.isNotBlank() } ?: "Episódio ${row.meta?.episodeNumber ?: "?"}"
    val audioLabel = AudioTrack.label(row.meta?.audio)
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Pill(
                        "EP ${row.meta?.episodeNumber ?: "?"}",
                        color = colors.onAccent,
                        background = colors.accent,
                        border = null,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        episodeTitle,
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    "$stateLabel" + (audioLabel?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (row.state == Downloads.STATE_FAILED) colors.danger else colors.textWeak,
                )
            }
            if (onRetry != null && row.state == Downloads.STATE_FAILED) {
                IconButton(onClick = onRetry, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Rounded.Refresh, "Tentar novamente", tint = colors.accent, modifier = Modifier.size(21.dp))
                }
            }
            IconButton(onClick = onRemove) {
                Icon(Icons.Rounded.DeleteOutline, "Remover download", tint = colors.textWeak, modifier = Modifier.size(19.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(colors.border),
        ) {
            Box(Modifier.fillMaxWidth(fraction).height(3.dp).background(colors.accent))
        }
    }
}

@Composable
private fun CompletedGroupRow(
    row: DownloadRow,
    onPlay: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = LocalAniColors.current
    val episodeTitle = row.meta?.episodeTitle?.takeIf { it.isNotBlank() } ?: "Episódio ${row.meta?.episodeNumber ?: "?"}"
    val audioLabel = AudioTrack.label(row.meta?.audio)
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onPlay).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Pill("EP ${row.meta?.episodeNumber ?: "?"}", color = colors.onAccent, background = colors.accent, border = null)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                episodeTitle,
                style = MaterialTheme.typography.titleSmall,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                audioLabel ?: "offline",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textWeak,
            )
        }
        IconButton(onClick = onRemove) {
            Icon(Icons.Rounded.DeleteOutline, "Remover download", tint = colors.textWeak, modifier = Modifier.size(19.dp))
        }
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(Dimens.smallRadius)).background(colors.surfaceRaised),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.PlayArrow, "Assistir offline", tint = colors.accent)
        }
    }
}
