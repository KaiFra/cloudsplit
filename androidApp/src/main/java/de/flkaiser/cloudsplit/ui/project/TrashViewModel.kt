package de.flkaiser.cloudsplit.ui.project

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.flkaiser.cloudsplit.data.ProjectDetails
import de.flkaiser.cloudsplit.data.ProjectRepository
import de.flkaiser.cloudsplit.data.TrashedBill
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TrashUiState(
    /** Null until loaded. */
    val bills: List<TrashedBill>? = null,
    val loading: Boolean = false,
    /** Loading failed; shown instead of the list while there is none. */
    val loadError: Throwable? = null,
)

/** Something to tell in a snackbar. */
sealed interface TrashEvent {
    data object Restored : TrashEvent
    data class Failed(val error: Throwable) : TrashEvent
}

class TrashViewModel(private val projectId: Long, private val repository: ProjectRepository) : ViewModel() {

    val project: StateFlow<ProjectDetails?> = repository.observeProject(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _state = MutableStateFlow(TrashUiState())
    val state: StateFlow<TrashUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<TrashEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<TrashEvent> = _events.asSharedFlow()

    init {
        load(syncFirst = true)
    }

    /** With [syncFirst], deletions made on this device are uploaded first, so they show as on the server. */
    fun load(syncFirst: Boolean = false) {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            if (syncFirst) runCatching { repository.refresh(projectId) }
            try {
                val bills = repository.trash(projectId)
                _state.update { it.copy(bills = bills, loading = false, loadError = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, loadError = e) }
            }
        }
    }

    /** A bill restored on this device is uploaded right away. */
    fun restore(bill: TrashedBill) =
        act(TrashEvent.Restored, syncAfter = bill.pending) { repository.restoreFromTrash(projectId, bill) }

    fun deleteForever(bill: TrashedBill) {
        val remoteId = bill.remoteId ?: return
        act { repository.deleteFromTrash(projectId, remoteId) }
    }

    fun emptyTrash() = act { repository.emptyTrash(projectId) }

    /** Runs a change, then reloads the trash bin. */
    private fun act(success: TrashEvent? = null, syncAfter: Boolean = false, change: suspend () -> Unit) {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            try {
                change()
                success?.let { _events.emit(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.emit(TrashEvent.Failed(e))
            }
            _state.update { it.copy(loading = false) }
            load(syncFirst = syncAfter)
        }
    }
}
