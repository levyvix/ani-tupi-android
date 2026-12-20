package dev.levyvix.anitupi.ui

import androidx.lifecycle.ViewModel
import dev.levyvix.anitupi.AppContainer
import dev.levyvix.anitupi.data.model.HistoryEntry
import kotlinx.coroutines.flow.StateFlow

class HistoryViewModel(
    private val container: AppContainer,
) : ViewModel() {
    val history: StateFlow<List<HistoryEntry>> = container.history.state

    fun remove(entry: HistoryEntry) = container.history.remove(entry)

    fun clear() = container.history.clear()
}
