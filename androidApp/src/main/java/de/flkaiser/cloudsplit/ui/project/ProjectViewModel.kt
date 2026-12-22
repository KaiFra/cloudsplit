package de.flkaiser.cloudsplit.ui.project

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.flkaiser.cloudsplit.data.BillFilter
import de.flkaiser.cloudsplit.data.BillItem
import de.flkaiser.cloudsplit.data.DeletedBill
import de.flkaiser.cloudsplit.data.ProjectBalances
import de.flkaiser.cloudsplit.data.ProjectDetails
import de.flkaiser.cloudsplit.data.ProjectRepository
import de.flkaiser.cloudsplit.data.ProjectStatistics
import de.flkaiser.cloudsplit.domain.Transfer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

data class SyncUiState(val refreshing: Boolean = false, val error: Throwable? = null, val left: Boolean = false)

class ProjectViewModel(private val projectId: Long, private val repository: ProjectRepository) : ViewModel() {

    val project: StateFlow<ProjectDetails?> = repository.observeProject(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val bills: StateFlow<List<BillItem>?> = repository.observeBills(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val balances: StateFlow<ProjectBalances?> = repository.observeBalances(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _statsPeriod = MutableStateFlow<StatsPeriod>(StatsPeriod.All)
    val statsPeriod: StateFlow<StatsPeriod> = _statsPeriod.asStateFlow()

    fun setStatsPeriod(period: StatsPeriod) {
        _statsPeriod.value = period
    }

    /** Of the [statsPeriod]. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val statistics: StateFlow<ProjectStatistics?> = _statsPeriod.flatMapLatest { period ->
        val zone = ZoneId.systemDefault()
        repository.observeStatistics(
            projectId,
            period = period.timestamps(LocalDate.now(zone), zone),
            dateOf = { it.toLocalDate(zone).toCivilDate() },
        ) { seconds ->
            val date = seconds.toLocalDate(zone)
            date.year * 100 + date.monthValue
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _billFilter = MutableStateFlow<BillFilter?>(null)

    /** Search and filters of the bill list; null while the search is closed. */
    val billFilter: StateFlow<BillFilter?> = _billFilter.asStateFlow()

    fun setBillFilter(filter: BillFilter?) {
        _billFilter.value = filter
    }

    private val _sync = MutableStateFlow(SyncUiState())
    val sync: StateFlow<SyncUiState> = _sync.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        if (_sync.value.refreshing) return
        _sync.update { it.copy(refreshing = true, error = null) }
        viewModelScope.launch {
            try {
                repository.refresh(projectId)
                _sync.update { it.copy(refreshing = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _sync.update { it.copy(refreshing = false, error = e) }
            }
        }
    }

    /** Takes a deletion back; restoring from the server's trash bin shows as a refresh. */
    fun undoDelete(deleted: DeletedBill) {
        _sync.update { it.copy(refreshing = true, error = null) }
        viewModelScope.launch {
            try {
                repository.undoDelete(deleted)
                _sync.update { it.copy(refreshing = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _sync.update { it.copy(refreshing = false, error = e) }
                return@launch
            }
            // A deletion taken back before it was uploaded still has to be uploaded as unchanged.
            refresh()
        }
    }

    fun dismissError() = _sync.update { it.copy(error = null) }

    /** Saves the payments as reimbursement bills, then uploads them. */
    fun recordSettlement(transfers: List<Transfer>, what: String) {
        viewModelScope.launch {
            repository.recordSettlement(projectId, transfers, what)
            refresh()
        }
    }

    fun setOwnMember(memberId: Long) {
        viewModelScope.launch { repository.setOwnMember(projectId, memberId) }
    }

    fun rename(name: String) = manage { repository.renameProject(projectId, name) }

    fun setArchived(archived: Boolean) = manage { repository.setArchived(projectId, archived) }

    /** Deletes the project for everyone; the screen closes like after leaving. */
    fun deleteForEveryone() = manage {
        repository.deleteProject(projectId)
        _sync.update { it.copy(left = true) }
    }

    /** Runs a change of the project on the server, shown as a refresh. */
    private fun manage(change: suspend () -> Unit) {
        _sync.update { it.copy(refreshing = true, error = null) }
        viewModelScope.launch {
            try {
                change()
                _sync.update { it.copy(refreshing = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _sync.update { it.copy(refreshing = false, error = e) }
            }
        }
    }

    fun leave() {
        viewModelScope.launch {
            repository.leave(projectId)
            _sync.update { it.copy(left = true) }
        }
    }
}
