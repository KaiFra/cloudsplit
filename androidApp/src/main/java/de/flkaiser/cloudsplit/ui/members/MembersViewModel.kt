package de.flkaiser.cloudsplit.ui.members

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.flkaiser.cloudsplit.data.MemberDraft
import de.flkaiser.cloudsplit.data.MemberOption
import de.flkaiser.cloudsplit.data.NextcloudUser
import de.flkaiser.cloudsplit.data.ProjectDetails
import de.flkaiser.cloudsplit.data.ProjectRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * @param ownUserId Nextcloud user ID of an account name, to offer the user themselves, whom
 *   Nextcloud's search leaves out.
 */
class MembersViewModel(
    private val projectId: Long,
    private val repository: ProjectRepository,
    private val ownUserId: (accountName: String) -> String? = { null },
) : ViewModel() {

    val project: StateFlow<ProjectDetails?> = repository.observeProject(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val members: StateFlow<List<MemberOption>?> = repository.observeMembers(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _busy = MutableStateFlow(false)

    /** A change is being sent to the server. */
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _errors = MutableSharedFlow<Throwable>(extraBufferCapacity = 4)
    val errors: SharedFlow<Throwable> = _errors.asSharedFlow()

    private val userQuery = MutableStateFlow("")

    /** A search error was shown since the last search that worked. */
    private var searchErrorShown = false

    /** Nextcloud users matching the text given to [searchUsers]; empty for share links. */
    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    val userSuggestions: StateFlow<List<NextcloudUser>> = userQuery
        .debounce(300)
        .mapLatest { query -> findUsers(query.trim()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Looks for Nextcloud users matching [query], e.g. what was typed as a member's name. */
    fun searchUsers(query: String) {
        userQuery.value = query
    }

    private suspend fun findUsers(query: String): List<NextcloudUser> {
        if (query.isEmpty()) return emptyList()
        val accountName = project.value?.accountName ?: return emptyList()
        val me = ownUserId(accountName)?.takeIf { it.isNotEmpty() && it.contains(query, ignoreCase = true) }
        val found = try {
            repository.searchUsers(projectId, query).also { searchErrorShown = false }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Suggestions are a help; typing a plain name still works without them. Say once why
            // there are none, not on every letter typed.
            if (!searchErrorShown) {
                searchErrorShown = true
                _errors.tryEmit(e)
            }
            emptyList()
        }
        return listOfNotNull(me?.let { NextcloudUser(it, it) }) + found.filter { it.id != me }
    }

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
