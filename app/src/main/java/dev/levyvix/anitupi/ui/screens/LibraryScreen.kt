@file:OptIn(ExperimentalLayoutApi::class)

package dev.levyvix.anitupi.ui.screens

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.levyvix.anitupi.data.anilist.AlListEntry
import dev.levyvix.anitupi.data.anilist.AlStatus
import dev.levyvix.anitupi.domain.AiringRules
import dev.levyvix.anitupi.domain.AniListRules
import dev.levyvix.anitupi.domain.LibraryFilter
import dev.levyvix.anitupi.domain.LibraryRules
import dev.levyvix.anitupi.domain.LibrarySort
import dev.levyvix.anitupi.domain.LibrarySortMode
import dev.levyvix.anitupi.ui.AniListAuthActivity
import dev.levyvix.anitupi.ui.LibraryViewModel
import dev.levyvix.anitupi.ui.components.CoverImage
import dev.levyvix.anitupi.ui.components.HairlineCard
import dev.levyvix.anitupi.ui.components.LoadingState
import dev.levyvix.anitupi.ui.components.Pill
import dev.levyvix.anitupi.ui.components.PrimaryButton
import dev.levyvix.anitupi.ui.components.ScreenTitle
import dev.levyvix.anitupi.ui.components.SecondaryButton
import dev.levyvix.anitupi.ui.components.SectionHeader
import dev.levyvix.anitupi.ui.theme.Dimens
import dev.levyvix.anitupi.ui.theme.LocalAniColors
import java.util.Locale

private fun formatScore(value: Double): String = String.format(Locale.getDefault(), "%.0f", value)

@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onOpenAnime: (Int) -> Unit,
) {
    val token by viewModel.token.collectAsStateWithLifecycle()
    val viewer by viewModel.viewer.collectAsStateWithLifecycle()
    val lists by viewModel.lists.collectAsStateWithLifecycle()
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val selected by viewModel.selected.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val loggingIn by viewModel.loggingIn.collectAsStateWithLifecycle()
    val loginError by viewModel.loginError.collectAsStateWithLifecycle()
    val colors = LocalAniColors.current
    val context = androidx.compose.ui.platform.LocalContext.current

    val authLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.StartActivityForResult(),
        ) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                result.data?.getStringExtra(AniListAuthActivity.EXTRA_TOKEN)?.let(viewModel::login)
            }
        }
    val restoreLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.OpenDocument(),
        ) { uri ->
            if (uri != null) viewModel.restoreBackup(uri)
        }

    LaunchedEffect(token?.accessToken) {
        if (token != null) viewModel.refresh()
    }

    var showTokenDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<AlListEntry?>(null) }
    var filterQuery by rememberSaveable { mutableStateOf("") }
    var sortModeName by rememberSaveable { mutableStateOf(LibrarySortMode.DEFAULT.name) }
    val sortMode = LibrarySortMode.entries.firstOrNull { it.name == sortModeName } ?: LibrarySortMode.DEFAULT

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
    ) {
        item {
            ScreenTitle("Biblioteca", subtitle = "Sua lista do AniList sincronizada com o que você assiste.")
            Spacer(Modifier.height(16.dp))
        }

        if (token == null) {
            item {
                HairlineCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
                    Column {
                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(Dimens.smallRadius))
                                .background(colors.surfaceRaised)
                                .border(1.dp, colors.border, RoundedCornerShape(Dimens.smallRadius)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("AL", style = MaterialTheme.typography.titleMedium, color = colors.teal)
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(
                            "Entre com sua conta do AniList",
                            style = MaterialTheme.typography.headlineSmall,
                            color = colors.text,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Veja assistindo, planejados, concluídos e pausados; edite progresso, nota e status direto do celular. O app também atualiza seu progresso automaticamente ao assistir um episódio.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textWeak,
                        )
                        Spacer(Modifier.height(18.dp))
                        PrimaryButton(
                            text = if (loggingIn) "Conectando…" else "Entrar com AniList",
                            icon = Icons.Rounded.Login,
                            enabled = !loggingIn,
                            onClick = {
                                authLauncher.launch(
                                    android.content.Intent(context, AniListAuthActivity::class.java),
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        SecondaryButton(
                            text = "Já tenho um token",
                            enabled = !loggingIn,
                            onClick = { showTokenDialog = true },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        SecondaryButton(
                            text = "Restaurar conta do backup",
                            enabled = !loggingIn,
                            onClick = {
                                restoreLauncher.launch(
                                    arrayOf("application/json", "text/plain", "application/octet-stream"),
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "O app salva a sessão em Downloads/ani-tupi/ani-tupi-anilist-account.json. " +
                                "Depois de reinstalar, use \"Restaurar conta do backup\" e escolha esse arquivo " +
                                "se a conta não voltar sozinha.",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textTertiary,
                        )
                        if (loginError != null) {
                            Spacer(Modifier.height(10.dp))
                            Text(loginError ?: "", style = MaterialTheme.typography.bodySmall, color = colors.danger)
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "A entrada é opcional: você pode buscar, assistir e baixar sem conta. O login libera metadados extras, sua lista e sincronização de progresso.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textTertiary,
                )
            }
        } else {
            item {
                val stats = viewer?.statistics?.anime
                HairlineCard(modifier = Modifier.fillMaxWidth(), contentPadding = 14.dp) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (token?.avatar != null) {
                                AsyncImage(
                                    model = token?.avatar,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(46.dp).clip(CircleShape).border(1.dp, colors.borderStrong, CircleShape),
                                )
                            } else {
                                Box(
                                    Modifier.size(46.dp).clip(CircleShape).background(colors.surfaceRaised),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        (token?.userName ?: "?").take(1).uppercase(),
                                        style = MaterialTheme.typography.titleLarge,
                                        color = colors.text,
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    token?.userName ?: viewer?.name ?: "AniList",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = colors.text,
                                )
                                Text(
                                    "Conectado ao AniList",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.teal,
                                )
                            }
                            IconButton(onClick = viewModel::refresh) {
                                Icon(Icons.Rounded.Refresh, "Atualizar lista", tint = colors.textWeak)
                            }
                        }
                        if (stats != null) {
                            Spacer(Modifier.height(14.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                                ProfileStat("animes", stats.count?.toString() ?: "–")
                                ProfileStat("episódios", stats.episodesWatched?.toString() ?: "–")
                                ProfileStat("dias", ((stats.minutesWatched ?: 0) / 1440).toString())
                                ProfileStat("média", stats.meanScore?.let { formatScore(it) } ?: "–")
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }

            item {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    AlStatus.entries.forEach { status ->
                        val count = lists[status].orEmpty().size
                        val active = selected == status
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(Dimens.smallRadius))
                                .background(if (active) colors.accent else colors.surface)
                                .border(1.dp, if (active) colors.accent else colors.border, RoundedCornerShape(Dimens.smallRadius))
                                .clickable { viewModel.select(status) }
                                .padding(horizontal = 11.dp, vertical = 8.dp),
                        ) {
                            Text(
                                "${status.label} $count",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (active) colors.onAccent else colors.textWeak,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            if (lists.values.any { it.isNotEmpty() }) {
                item {
                    LibraryFilterField(
                        query = filterQuery,
                        onQueryChange = { filterQuery = it },
                    )
                    Spacer(Modifier.height(8.dp))
                    LibrarySortChips(
                        selected = sortMode,
                        onSelect = { sortModeName = it.name },
                    )
                    Spacer(Modifier.height(12.dp))
                }
            }

            if (loading && lists.values.all { it.isEmpty() }) {
                item { LoadingState(label = "Carregando sua lista…") }
            } else if (error != null && lists.values.all { it.isEmpty() }) {
                item {
                    Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(error ?: "", style = MaterialTheme.typography.bodyMedium, color = colors.danger)
                        Spacer(Modifier.height(10.dp))
                        SecondaryButton("Tentar de novo", viewModel::refresh)
                    }
                }
            } else {
                val allEntries = lists[selected].orEmpty()
                val filtered = LibraryFilter.filter(allEntries, filterQuery)
                val entries = LibrarySort.sort(filtered, sortMode)
                when {
                    allEntries.isEmpty() -> {
                        item {
                            Column(
                                Modifier.fillMaxWidth().padding(vertical = 36.dp, horizontal = 20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    "Nada em \"${selected.label}\"",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.text,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Abra um anime pela busca ou pela tela inicial para adicioná-lo à sua lista.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textWeak,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                )
                            }
                        }
                    }
                    entries.isEmpty() -> {
                        item {
                            Column(
                                Modifier.fillMaxWidth().padding(vertical = 36.dp, horizontal = 20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    "Nenhum anime encontrado para \"${filterQuery.trim()}\"",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.text,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                )
                                Spacer(Modifier.height(12.dp))
                                SecondaryButton("Limpar filtro", onClick = { filterQuery = "" })
                            }
                        }
                    }
                    selected == AlStatus.PLANNING -> {
                        val sections = LibraryRules.plannedSections(entries)
                        item { SectionHeader("Já lançados · ${sections.released.size}") }
                        if (sections.released.isEmpty()) {
                            item { PlannedSectionEmpty("Nenhum anime já lançado por aqui.") }
                        }
                        items(sections.released, key = { "released-${it.id}" }) { entry ->
                            LibraryEntryItem(
                                entry = entry,
                                onClick = { entry.media?.id?.let(onOpenAnime) },
                                onEdit = { editing = entry },
                            )
                        }
                        item { SectionHeader("Em breve · ${sections.upcoming.size}") }
                        if (sections.upcoming.isEmpty()) {
                            item { PlannedSectionEmpty("Nenhum anime em breve por aqui.") }
                        }
                        items(sections.upcoming, key = { "upcoming-${it.id}" }) { entry ->
                            LibraryEntryItem(
                                entry = entry,
                                onClick = { entry.media?.id?.let(onOpenAnime) },
                                onEdit = { editing = entry },
                            )
                        }
                    }
                    else -> {
                        items(entries, key = { it.id }) { entry ->
                            LibraryEntryItem(
                                entry = entry,
                                onClick = { entry.media?.id?.let(onOpenAnime) },
                                onEdit = { editing = entry },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showTokenDialog) {
        var tokenText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showTokenDialog = false },
            containerColor = colors.surface,
            title = { Text("Token do AniList", color = colors.text) },
            text = {
                Column {
                    Text(
                        "Cole o token (ou a URL inteira) copiado da página de autorização do AniList.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textWeak,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = tokenText,
                        onValueChange = { tokenText = it },
                        label = { Text("Token ou URL") },
                        maxLines = 4,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showTokenDialog = false
                        viewModel.login(tokenText)
                    },
                ) { Text("Entrar", color = colors.accent) }
            },
            dismissButton = {
                TextButton(onClick = { showTokenDialog = false }) { Text("Cancelar", color = colors.textWeak) }
            },
        )
    }

    editing?.let { entry ->
        LibraryEditDialog(
            entry = entry,
            onDismiss = { editing = null },
            onSave = { status, progress, score ->
                editing = null
                viewModel.updateEntry(entry, status, progress, score)
            },
            onRemove = {
                editing = null
                viewModel.removeEntry(entry)
            },
        )
    }

    message?.let { msg ->
        LaunchedEffect(msg) {
            kotlinx.coroutines.delay(2500)
            viewModel.clearMessage()
        }
        Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.BottomCenter) {
            HairlineCard(contentPadding = 12.dp) {
                Text(msg, style = MaterialTheme.typography.bodyMedium, color = colors.text)
            }
        }
    }
}

@Composable
private fun LibraryFilterField(
    query: String,
    onQueryChange: (String) -> Unit,
) {
    val colors = LocalAniColors.current
    HairlineCard(modifier = Modifier.fillMaxWidth(), contentPadding = 0.dp) {
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, null, tint = colors.textWeak, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f).padding(vertical = 12.dp)) {
                if (query.isEmpty()) {
                    Text(
                        "Filtrar lista por título…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textTertiary,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.text),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Rounded.Close, "Limpar filtro", tint = colors.textWeak, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

private fun sortModeLabel(mode: LibrarySortMode): String =
    when (mode) {
        LibrarySortMode.DEFAULT -> "Padrão"
        LibrarySortMode.TITLE -> "A-Z"
        LibrarySortMode.PROGRESS -> "Progresso"
        LibrarySortMode.SCORE -> "Nota"
        LibrarySortMode.UPDATED -> "Recentes"
    }

@Composable
private fun LibrarySortChips(
    selected: LibrarySortMode,
    onSelect: (LibrarySortMode) -> Unit,
) {
    val colors = LocalAniColors.current
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        LibrarySortMode.entries.forEach { mode ->
            val active = selected == mode
            Box(
                Modifier
                    .clip(RoundedCornerShape(Dimens.smallRadius))
                    .background(if (active) colors.accent else colors.surface)
                    .border(1.dp, if (active) colors.accent else colors.border, RoundedCornerShape(Dimens.smallRadius))
                    .clickable { onSelect(mode) }
                    .padding(horizontal = 11.dp, vertical = 9.dp),
            ) {
                Text(
                    sortModeLabel(mode),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (active) colors.onAccent else colors.textWeak,
                )
            }
        }
    }
}

@Composable
private fun ProfileStat(
    label: String,
    value: String,
) {
    val colors = LocalAniColors.current
    Column {
        Text(value, style = MaterialTheme.typography.titleMedium, color = colors.text)
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textTertiary)
    }
}

@Composable
private fun PlannedSectionEmpty(message: String) {
    val colors = LocalAniColors.current
    Text(
        message,
        style = MaterialTheme.typography.bodyMedium,
        color = colors.textWeak,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 10.dp),
    )
}

@Composable
private fun LibraryEntryItem(
    entry: AlListEntry,
    onClick: () -> Unit,
    onEdit: () -> Unit,
) {
    LibraryEntryRow(entry = entry, onClick = onClick, onEdit = onEdit)
    Spacer(Modifier.height(9.dp))
}

@Composable
private fun LibraryEntryRow(
    entry: AlListEntry,
    onClick: () -> Unit,
    onEdit: () -> Unit,
) {
    val colors = LocalAniColors.current
    val media = entry.media ?: return
    val total = media.episodes
    HairlineCard(modifier = Modifier.fillMaxWidth(), onClick = onClick, contentPadding = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CoverImage(url = media.cover, modifier = Modifier.width(58.dp).height(82.dp))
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
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "EP ${entry.progress ?: 0}" + if (total != null && total > 0) " / $total" else "",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.accent,
                    )
                    if (AiringRules.isReleasing(media)) {
                        val next = media.nextAiringEpisode
                        Pill(
                            text = next?.let { "próximo EP ${it.episode}" } ?: "em lançamento",
                            color = colors.teal,
                        )
                    }
                }
                val score = entry.score ?: 0.0
                if (score > 0) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "Sua nota: ${formatScore(score / 10.0)}/10",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textTertiary,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(colors.border),
                ) {
                    val fraction =
                        if (total != null && total > 0) {
                            ((entry.progress ?: 0).toFloat() / total).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                    Box(Modifier.fillMaxWidth(fraction).height(3.dp).background(colors.accent))
                }
            }
            IconButton(onClick = onEdit) {
                Icon(Icons.Rounded.Edit, "Editar entrada", tint = colors.textWeak, modifier = Modifier.size(19.dp))
            }
        }
    }
}

@Composable
private fun LibraryEditDialog(
    entry: AlListEntry,
    onDismiss: () -> Unit,
    onSave: (AlStatus, Int, Double?) -> Unit,
    onRemove: () -> Unit,
) {
    val colors = LocalAniColors.current
    val media = entry.media
    val total = media?.totalEpisodes ?: 0
    var status by remember { mutableStateOf(AlStatus.fromRaw(entry.status) ?: AlStatus.CURRENT) }
    var progress by remember { mutableStateOf(entry.progress ?: 0) }
    var score by remember { mutableStateOf((entry.score ?: 0.0) / 10.0) }
    val hasScore = score > 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = {
            Text(
                media?.displayTitle ?: "Editar",
                color = colors.text,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column {
                Text("Status", style = MaterialTheme.typography.labelLarge, color = colors.textWeak)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AlStatus.entries.forEach { option ->
                        val active = option == status
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(Dimens.smallRadius))
                                .background(if (active) colors.accent else colors.surfaceRaised)
                                .border(1.dp, if (active) colors.accent else colors.border, RoundedCornerShape(Dimens.smallRadius))
                                .clickable {
                                    status = option
                                    progress = AniListRules.progressForStatus(option, progress, total)
                                }.padding(horizontal = 9.dp, vertical = 6.dp),
                        ) {
                            Text(
                                option.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) colors.onAccent else colors.textWeak,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    "Progresso: $progress" + if (total > 0) " / $total" else "",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.text,
                )
                Slider(
                    value = progress.toFloat(),
                    onValueChange = { progress = it.toInt() },
                    valueRange = 0f..(if (total > 0) total.toFloat() else (progress + 12).coerceAtLeast(24).toFloat()),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("−1", onClick = { progress = (progress - 1).coerceAtLeast(0) })
                    SecondaryButton("+1", onClick = {
                        progress = (progress + 1).coerceAtMost(if (total > 0) total else Int.MAX_VALUE)
                    })
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Nota: " + if (hasScore) "${score.toInt()}/10" else "sem nota",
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
            TextButton(onClick = {
                onSave(status, progress, if (hasScore) score * 10.0 else null)
            }) { Text("Salvar", color = colors.accent) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onRemove) { Text("Remover", color = colors.danger) }
                TextButton(onClick = onDismiss) { Text("Cancelar", color = colors.textWeak) }
            }
        },
    )
}
