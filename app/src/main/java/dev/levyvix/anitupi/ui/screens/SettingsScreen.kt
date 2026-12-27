@file:OptIn(ExperimentalLayoutApi::class)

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import dev.levyvix.anitupi.data.update.UpdateState
import dev.levyvix.anitupi.domain.DownloadQuality
import dev.levyvix.anitupi.domain.IntroSkip
import dev.levyvix.anitupi.domain.SettingsRules
import dev.levyvix.anitupi.ui.SettingsViewModel
import dev.levyvix.anitupi.ui.components.DividerLine
import dev.levyvix.anitupi.ui.components.HairlineCard
import dev.levyvix.anitupi.ui.components.Pill
import dev.levyvix.anitupi.ui.components.PrimaryButton
import dev.levyvix.anitupi.ui.components.ScreenTitle
import dev.levyvix.anitupi.ui.components.SecondaryButton
import dev.levyvix.anitupi.ui.components.SectionHeader
import dev.levyvix.anitupi.ui.theme.Dimens
import dev.levyvix.anitupi.ui.theme.LocalAniColors

@Composable
fun SettingsScreen(viewModel: SettingsViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val token by viewModel.token.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val colors = LocalAniColors.current

    // Ao voltar da tela de permissão "instalar apps desconhecidos", retoma a instalação.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer =
            androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                    viewModel.onAppResumed()
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) { viewModel.refreshProfile() }
    LaunchedEffect(message) {
        if (message != null) {
            kotlinx.coroutines.delay(2500)
            viewModel.clearMessage()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
    ) {
        item {
            ScreenTitle("Ajustes", subtitle = "Aparência, conta, fontes e downloads.")
            Spacer(Modifier.height(16.dp))
            if (message != null) {
                HairlineCard(modifier = Modifier.fillMaxWidth(), contentPadding = 12.dp) {
                    Text(message ?: "", style = MaterialTheme.typography.bodyMedium, color = colors.text)
                }
                Spacer(Modifier.height(12.dp))
            }
        }

        item {
            SectionHeader("Aparência")
            HairlineCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    Text("Tema", style = MaterialTheme.typography.titleMedium, color = colors.text)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        listOf("dark" to "Escuro", "light" to "Claro", "system" to "Sistema").forEach { (value, label) ->
                            val active = settings.theme == value
                            Box(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(Dimens.smallRadius))
                                    .background(if (active) colors.accent else colors.surfaceRaised)
                                    .border(1.dp, if (active) colors.accent else colors.border, RoundedCornerShape(Dimens.smallRadius))
                                    .clickable { viewModel.setTheme(value) }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (active) colors.onAccent else colors.textWeak,
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
        }

        item {
            SectionHeader("Reprodução")
            HairlineCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Avançar automaticamente",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.text,
                            )
                            Text(
                                "Inicia o próximo episódio quando o atual termina",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textWeak,
                            )
                        }
                        Switch(
                            checked = settings.autoNext,
                            onCheckedChange = viewModel::setAutoNext,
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
                    Spacer(Modifier.height(12.dp))
                    DividerLine()
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Velocidade padrão",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.text,
                    )
                    Text(
                        "Usada ao abrir qualquer episódio",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textWeak,
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        SettingsRules.SPEED_OPTIONS.forEach { speed ->
                            val active = settings.defaultPlaybackSpeed == speed
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(Dimens.smallRadius))
                                    .background(if (active) colors.accent else colors.surfaceRaised)
                                    .border(
                                        1.dp,
                                        if (active) colors.accent else colors.border,
                                        RoundedCornerShape(Dimens.smallRadius),
                                    ).clickable { viewModel.setDefaultPlaybackSpeed(speed) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    formatSpeedOption(speed),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (active) colors.onAccent else colors.textWeak,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    DividerLine()
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Pulo de abertura",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.text,
                    )
                    Text(
                        "Quanto o botão Pular intro avança no episódio",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textWeak,
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        IntroSkip.OPTIONS.forEach { seconds ->
                            val active = settings.introSkipSeconds == seconds
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(Dimens.smallRadius))
                                    .background(if (active) colors.accent else colors.surfaceRaised)
                                    .border(
                                        1.dp,
                                        if (active) colors.accent else colors.border,
                                        RoundedCornerShape(Dimens.smallRadius),
                                    ).clickable { viewModel.setIntroSkipSeconds(seconds) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "${seconds}s",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (active) colors.onAccent else colors.textWeak,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    DividerLine()
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Orientação do player",
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.text,
                    )
                    Text(
                        "Ao abrir um vídeo",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textWeak,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        listOf(
                            SettingsRules.ORIENTATION_AUTO to "Automática",
                            SettingsRules.ORIENTATION_PORTRAIT to "Retrato",
                            SettingsRules.ORIENTATION_LANDSCAPE to "Paisagem",
                        ).forEach { (value, label) ->
                            val active = settings.playerOrientation == value
                            Box(
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(Dimens.smallRadius))
                                    .background(if (active) colors.accent else colors.surfaceRaised)
                                    .border(
                                        1.dp,
                                        if (active) colors.accent else colors.border,
                                        RoundedCornerShape(Dimens.smallRadius),
                                    ).clickable { viewModel.setPlayerOrientation(value) }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (active) colors.onAccent else colors.textWeak,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    DividerLine()
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Manter tela ligada",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.text,
                            )
                            Text(
                                "Evita que a tela apague durante a reprodução",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textWeak,
                            )
                        }
                        Switch(
                            checked = settings.keepScreenOn,
                            onCheckedChange = viewModel::setKeepScreenOn,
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
            Spacer(Modifier.height(22.dp))
        }

        item {
            SectionHeader("Privacidade")
            HairlineCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Modo anônimo",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.text,
                        )
                        Text(
                            "Não salva histórico, posição de reprodução nem progresso no AniList",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textWeak,
                        )
                    }
                    Switch(
                        checked = settings.incognito,
                        onCheckedChange = viewModel::setIncognito,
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
            Spacer(Modifier.height(22.dp))
        }

        item {
            SectionHeader("Conta AniList")
            HairlineCard(modifier = Modifier.fillMaxWidth()) {
                if (token != null) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (token?.avatar != null) {
                                AsyncImage(
                                    model = token?.avatar,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(44.dp).clip(CircleShape).border(1.dp, colors.borderStrong, CircleShape),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    token?.userName ?: "AniList",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.text,
                                )
                                Text(
                                    "Progresso e listas sincronizados",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.teal,
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        SecondaryButton(
                            text = "Sair da conta",
                            onClick = viewModel::logout,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else {
                    Column {
                        Text(
                            "Você não está conectado",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.text,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Entre pela aba Biblioteca para ver e editar sua lista do AniList. O app funciona normalmente sem login.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textWeak,
                        )
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
        }

        item {
            val enabledCount = viewModel.plugins.count { settings.enabledPlugins?.contains(it.name) ?: true }
            SectionHeader("Fontes de anime", actionLabel = "$enabledCount/${viewModel.plugins.size} ativas")
            HairlineCard(modifier = Modifier.fillMaxWidth(), contentPadding = 4.dp) {
                Column {
                    viewModel.plugins.forEachIndexed { index, plugin ->
                        val enabled = settings.enabledPlugins?.contains(plugin.name) ?: true
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    plugin.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.text,
                                )
                                Text(
                                    plugin.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textTertiary,
                                )
                            }
                            Switch(
                                checked = enabled,
                                onCheckedChange = { viewModel.togglePlugin(plugin.name, it) },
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
                        if (index < viewModel.plugins.lastIndex) DividerLine()
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
        }

        item {
            SectionHeader("Downloads")
            HairlineCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Downloads em paralelo", style = MaterialTheme.typography.titleMedium, color = colors.text)
                            Text(
                                "Quantos episódios baixar ao mesmo tempo",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textWeak,
                            )
                        }
                        Pill("${settings.maxParallelDownloads}")
                    }
                    Slider(
                        value = settings.maxParallelDownloads.toFloat(),
                        onValueChange = { viewModel.setMaxParallel(it.toInt()) },
                        valueRange = 1f..8f,
                        steps = 6,
                    )

                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Baixar só no Wi-Fi", style = MaterialTheme.typography.titleMedium, color = colors.text)
                            Text(
                                "A fila aguarda uma rede Wi-Fi para baixar",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textWeak,
                            )
                        }
                        Switch(
                            checked = settings.downloadWifiOnly,
                            onCheckedChange = viewModel::setDownloadWifiOnly,
                            colors =
                                SwitchDefaults.colors(
                                    checkedThumbColor = colors.onAccent,
                                    checkedTrackColor = colors.accent,
                                ),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Column {
                        Text("Qualidade dos downloads HLS", style = MaterialTheme.typography.titleMedium, color = colors.text)
                        Text(
                            "Baixa só uma resolução em fontes HLS com várias qualidades. MP4 mantém o arquivo da fonte.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.textWeak,
                        )
                        Spacer(Modifier.height(7.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            DownloadQuality.OPTIONS.forEach { option ->
                                val active = DownloadQuality.normalize(settings.downloadQuality) == option
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(Dimens.smallRadius))
                                        .background(if (active) colors.accent else colors.surfaceRaised)
                                        .border(
                                            1.dp,
                                            if (active) colors.accent else colors.border,
                                            RoundedCornerShape(Dimens.smallRadius),
                                        ).clickable { viewModel.setDownloadQuality(option) }
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        DownloadQuality.label(option),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (active) colors.onAccent else colors.textWeak,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Backup automático dos downloads", style = MaterialTheme.typography.titleMedium, color = colors.text)
                            Text(
                                "Copia cada episódio concluído para Downloads/ani-tupi/downloads. Ocupa o dobro do espaço e vem desligado por padrão.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textWeak,
                            )
                        }
                        Switch(
                            checked = settings.downloadAutoBackup,
                            onCheckedChange = viewModel::setDownloadAutoBackup,
                            colors =
                                SwitchDefaults.colors(
                                    checkedThumbColor = colors.onAccent,
                                    checkedTrackColor = colors.accent,
                                ),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Monitor de lançamentos", style = MaterialTheme.typography.titleMedium, color = colors.text)
                            Text(
                                "Baixa automaticamente episódios novos dos animes que você está assistindo no AniList.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textWeak,
                            )
                        }
                        Switch(
                            checked = settings.airingAutoDownload,
                            onCheckedChange = { /* controlado na aba Downloads */ },
                            enabled = false,
                            colors =
                                SwitchDefaults.colors(
                                    checkedThumbColor = colors.onAccent,
                                    checkedTrackColor = colors.accent,
                                ),
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Ative e acompanhe o monitor na aba Downloads → Lançamentos.",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textTertiary,
                    )
                }
            }
            Spacer(Modifier.height(22.dp))
        }

        item {
            SectionHeader("Atualizações")
            HairlineCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Versão instalada",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.text,
                            )
                            Text(
                                viewModel.currentVersion,
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textWeak,
                            )
                        }
                        Pill("GitHub Releases")
                    }
                    Spacer(Modifier.height(12.dp))
                    when (val update = updateState) {
                        is UpdateState.Checking -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    color = colors.accent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Verificando atualizações…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textWeak,
                                )
                            }
                        }
                        is UpdateState.UpToDate -> {
                            Text(
                                "Você está na versão mais recente.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.success,
                            )
                        }
                        is UpdateState.Available -> {
                            Text(
                                "Nova versão disponível: ${update.info.tag}",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.accent,
                            )
                            if (update.info.notes.isNotBlank()) {
                                Spacer(Modifier.height(5.dp))
                                Text(
                                    cleanReleaseNotes(update.info.notes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.textWeak,
                                    maxLines = 6,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            PrimaryButton(
                                text = "Baixar e instalar",
                                onClick = { viewModel.downloadUpdate(update.info) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        is UpdateState.Downloading -> {
                            Text(
                                "Baixando ${update.info.tag}… ${(update.progress * 100).toInt()}%",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.text,
                            )
                            Spacer(Modifier.height(8.dp))
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(colors.surfaceRaised),
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth(update.progress.coerceIn(0f, 1f))
                                        .height(6.dp)
                                        .background(colors.accent),
                                )
                            }
                        }
                        is UpdateState.ReadyToInstall -> {
                            Text(
                                "Download concluído: ${update.info.tag}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.success,
                            )
                            Spacer(Modifier.height(10.dp))
                            PrimaryButton(
                                text = "Instalar agora",
                                onClick = { viewModel.installUpdate(update.file) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        is UpdateState.Failed -> {
                            Text(
                                update.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.danger,
                            )
                        }
                        else -> {
                            Text(
                                "Verifica a última release publicada no GitHub e instala o APK novo por cima do atual.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.textWeak,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    if (updateState !is UpdateState.Checking && updateState !is UpdateState.Downloading) {
                        SecondaryButton(
                            text =
                                if (updateState is UpdateState.Idle || updateState is UpdateState.Failed) {
                                    "Verificar atualizações"
                                } else {
                                    "Verificar novamente"
                                },
                            onClick = viewModel::checkForUpdates,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    DividerLine()
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Token do GitHub (opcional)",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.text,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Só é necessário enquanto o repositório de releases for privado. " +
                            "Use um token com leitura de Releases/Contents.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textWeak,
                    )
                    Spacer(Modifier.height(8.dp))
                    var githubTokenInput by remember { mutableStateOf(settings.githubToken.orEmpty()) }
                    OutlinedTextField(
                        value = githubTokenInput,
                        onValueChange = { githubTokenInput = it },
                        singleLine = true,
                        label = { Text("Token do GitHub") },
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    SecondaryButton(
                        text = "Salvar token",
                        onClick = { viewModel.setGithubToken(githubTokenInput) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(22.dp))
        }

        item {
            SectionHeader("Dados e sobre")
            HairlineCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    SecondaryButton(
                        text = "Limpar histórico local",
                        onClick = viewModel::clearHistory,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "ani-tupi para Android · 0.1.0",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.text,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "Port não oficial do ani-tupi (GPL-3.0) com 11 plugins de fontes, integração AniList e downloads offline.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.textWeak,
                    )
                }
            }
        }
    }
}

private fun formatSpeedOption(speed: Float): String {
    val value = if (speed == speed.toInt().toFloat()) speed.toInt().toString() else speed.toString()
    return "${value}x"
}

private fun cleanReleaseNotes(notes: String): String =
    notes
        .replace("**", "")
        .replace("`", "")
        .replace(Regex("(?m)^#+\\s*"), "")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()
