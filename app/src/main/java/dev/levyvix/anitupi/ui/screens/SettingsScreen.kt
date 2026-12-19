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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.levyvix.anitupi.ui.SettingsViewModel
import dev.levyvix.anitupi.ui.components.DividerLine
import dev.levyvix.anitupi.ui.components.HairlineCard
import dev.levyvix.anitupi.ui.components.Pill
import dev.levyvix.anitupi.ui.components.ScreenTitle
import dev.levyvix.anitupi.ui.components.SecondaryButton
import dev.levyvix.anitupi.ui.components.SectionHeader
import dev.levyvix.anitupi.ui.theme.Dimens
import dev.levyvix.anitupi.ui.theme.LocalAniColors

@Composable
fun SettingsScreen(viewModel: SettingsViewModel) {
    val settings by viewModel.settings.collectAsState()
    val token by viewModel.token.collectAsState()
    val message by viewModel.message.collectAsState()
    val colors = LocalAniColors.current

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
            ScreenTitle("Ajustes", "Aparência, conta, fontes e downloads.")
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
                                Modifier.weight(1f)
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
                                colors = SwitchDefaults.colors(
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
                            Text("Quantos episódios baixar ao mesmo tempo", style = MaterialTheme.typography.bodySmall, color = colors.textWeak)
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
                            colors = SwitchDefaults.colors(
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
