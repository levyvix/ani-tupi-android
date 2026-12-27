package dev.levyvix.anitupi.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.PlayCircle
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.levyvix.anitupi.data.model.AppNotification
import dev.levyvix.anitupi.data.model.NotificationKind
import dev.levyvix.anitupi.domain.NotificationRules
import dev.levyvix.anitupi.ui.NotificationsViewModel
import dev.levyvix.anitupi.ui.components.CoverImage
import dev.levyvix.anitupi.ui.components.EmptyState
import dev.levyvix.anitupi.ui.components.HairlineCard
import dev.levyvix.anitupi.ui.components.Pill
import dev.levyvix.anitupi.ui.components.ScreenTitle
import dev.levyvix.anitupi.ui.theme.Dimens
import dev.levyvix.anitupi.ui.theme.LocalAniColors

@Composable
fun NotificationsScreen(
    viewModel: NotificationsViewModel,
    onBack: () -> Unit,
    onOpenAnime: (Int) -> Unit,
) {
    val notifications by viewModel.notifications.collectAsStateWithLifecycle()
    val colors = LocalAniColors.current
    var showClearDialog by remember { mutableStateOf(false) }
    val unread = NotificationRules.unreadCount(notifications)
    val now = System.currentTimeMillis()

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
                    title = "Notificações",
                    subtitle = "Novos episódios, animes adicionados e downloads.",
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(14.dp))
        }

        if (notifications.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Outlined.NotificationsNone,
                    title = "Nenhuma notificação",
                    description =
                        "Quando sair um episódio novo, um anime entrar na sua lista ou um download terminar, " +
                            "você fica sabendo aqui.",
                )
            }
        } else {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        when (unread) {
                            0 -> "Tudo em dia"
                            1 -> "1 não lida"
                            else -> "$unread não lidas"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.textWeak,
                        modifier = Modifier.weight(1f),
                    )
                    if (unread > 0) {
                        TextButton(onClick = viewModel::markAllRead) {
                            Text("Marcar lidas", style = MaterialTheme.typography.labelLarge, color = colors.accent)
                        }
                    }
                    TextButton(onClick = { showClearDialog = true }) {
                        Text("Limpar tudo", style = MaterialTheme.typography.labelLarge, color = colors.danger)
                    }
                }
            }
            items(notifications, key = { it.id }) { item ->
                NotificationCard(
                    item = item,
                    now = now,
                    onClick = {
                        viewModel.markRead(item.id)
                        item.anilistId?.let(onOpenAnime)
                    },
                    onRemove = { viewModel.remove(item.id) },
                )
                Spacer(Modifier.height(10.dp))
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            containerColor = colors.surface,
            title = { Text("Limpar notificações", color = colors.text) },
            text = {
                Text(
                    "Isso remove todas as notificações salvas neste aparelho. Não dá para desfazer.",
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
private fun NotificationCard(
    item: AppNotification,
    now: Long,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val colors = LocalAniColors.current
    val visual = notificationVisual(item.kind)
    HairlineCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        contentPadding = 10.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val coverShape = RoundedCornerShape(Dimens.smallRadius)
            Box(
                modifier =
                    Modifier
                        .width(56.dp)
                        .height(78.dp)
                        .clip(coverShape)
                        .background(colors.surfaceRaised)
                        .border(1.dp, colors.border, coverShape),
                contentAlignment = Alignment.Center,
            ) {
                if (item.cover != null) {
                    CoverImage(url = item.cover, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(visual.icon, null, tint = visual.color, modifier = Modifier.size(24.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Pill(
                        text = visual.label,
                        color = visual.color,
                        background = colors.surfaceRaised,
                        border = colors.border,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        NotificationRules.timeLabel(item.createdAt, now),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textTertiary,
                        maxLines = 1,
                    )
                    if (!item.read) {
                        Spacer(Modifier.width(7.dp))
                        Box(
                            Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(colors.accent),
                        )
                    }
                }
                Spacer(Modifier.height(5.dp))
                Text(
                    item.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    item.body,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textWeak,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(Modifier.padding(start = 2.dp)) {
                IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Rounded.Close,
                        "Remover notificação",
                        tint = colors.textTertiary,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }
    }
}

private data class NotificationVisual(
    val label: String,
    val icon: ImageVector,
    val color: Color,
)

@Composable
private fun notificationVisual(kind: NotificationKind): NotificationVisual {
    val colors = LocalAniColors.current
    return when (kind) {
        NotificationKind.NEW_EPISODE ->
            NotificationVisual("Novo episódio", Icons.Rounded.PlayCircle, colors.accent)
        NotificationKind.ANIME_ADDED ->
            NotificationVisual("Anime adicionado", Icons.Rounded.Bookmark, colors.teal)
        NotificationKind.DOWNLOAD_COMPLETED ->
            NotificationVisual("Download concluído", Icons.Rounded.DownloadDone, colors.success)
    }
}
