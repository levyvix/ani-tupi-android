package dev.levyvix.anitupi.ui

import androidx.lifecycle.ViewModel
import dev.levyvix.anitupi.AppContainer
import dev.levyvix.anitupi.data.model.AppNotification
import kotlinx.coroutines.flow.StateFlow

class NotificationsViewModel(
    private val container: AppContainer,
) : ViewModel() {
    val notifications: StateFlow<List<AppNotification>> = container.notifications.state

    fun markRead(id: String) = container.notifications.markRead(id)

    fun markAllRead() = container.notifications.markAllRead()

    fun remove(id: String) = container.notifications.remove(id)

    fun clear() = container.notifications.clear()
}
