package de.flkaiser.cloudsplit.ui.members

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.flkaiser.cloudsplit.data.MemberDraft
import de.flkaiser.cloudsplit.data.MemberOption
import de.flkaiser.cloudsplit.data.ProjectDetails
import de.flkaiser.cloudsplit.data.ProjectRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MembersViewModel(private val projectId: Long, private val repository: ProjectRepository) : ViewModel() {

    val project: StateFlow<ProjectDetails?> = repository.observeProject(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val members: StateFlow<List<MemberOption>?> = repository.observeMembers(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _busy = MutableStateFlow(false)

    /** A change is being sent to the server. */
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _errors = MutableSharedFlow<Throwable>(extraBufferCapacity = 4)
    val errors: SharedFlow<Throwable> = _errors.asSharedFlow()

    fun refresh() = launchChange { repository.refresh(projectId) }

    fun add(draft: MemberDraft) = launchChange { repository.addMember(projectId, draft) }

    fun edit(memberId: Long, draft: MemberDraft) = launchChange { repository.editMember(projectId, memberId, draft) }

    fun remove(memberId: Long) = launchChange { repository.removeMember(projectId, memberId) }

    private fun launchChange(change: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            try {
                change()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _errors.emit(e)
            } finally {
                _busy.value = false
            }
        }
    }
}
