package de.flkaiser.cloudsplit.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.flkaiser.cloudsplit.api.CospendException
import de.flkaiser.cloudsplit.api.MemberPayload
import de.flkaiser.cloudsplit.api.NextcloudLogin
import de.flkaiser.cloudsplit.data.AlreadyJoinedException
import de.flkaiser.cloudsplit.data.DiscoveredProject
import de.flkaiser.cloudsplit.data.ProjectRepository
import de.flkaiser.cloudsplit.link.AccountProject
import de.flkaiser.cloudsplit.nextcloud.AccountInfo
import de.flkaiser.cloudsplit.nextcloud.AppPasswordLogins
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AccountProjectsUiState(
    val loading: Boolean = true,
    /** Null until loaded. */
    val projects: List<DiscoveredProject>? = null,
    /** Project IDs being joined right now. */
    val joining: Set<String> = emptySet(),
    /** Shown once, then dismissed. */
    val error: Throwable? = null,
    /** Why the projects couldn't be loaded at all; the screen shows it in place of the list. */
    val loadError: Throwable? = null,
    /** Set after logging out; the screen closes. */
    val loggedOut: Boolean = false,
    /** A new project is being created. */
    val creating: Boolean = false,
    /** Local id of the project just created; the screen opens it. */
    val createdProjectId: Long? = null,
) {
    /** Projects "Join all" would join: not joined yet and not archived. */
    val joinable: List<DiscoveredProject> =
        projects.orEmpty().filter { it.joinedProjectId == null && !it.archived && it.projectId !in joining }
}

/**
 * Lists the Cospend projects of a Nextcloud account and joins them. [account] null if it isn't available.
 *
 * @param backgroundScope outlives the screen, for revoking the app password when logging out.
 */
class AccountProjectsViewModel(
    private val repository: ProjectRepository,
    val account: AccountInfo?,
    private val logins: AppPasswordLogins? = null,
    private val login: NextcloudLogin? = null,
    private val backgroundScope: CoroutineScope? = null,
) : ViewModel() {
    private val _state = MutableStateFlow(
        if (account == null) {
            AccountProjectsUiState(
                loading = false,
                loadError = CospendException(CospendException.Kind.AccountUnavailable),
            )
        } else {
            AccountProjectsUiState()
        }
    )
    val state: StateFlow<AccountProjectsUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        val account = account ?: return
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            try {
                val projects = repository.discoverProjects(account.account)
                _state.update { it.copy(loading = false, projects = projects, loadError = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // With a list already shown, a failed refresh only gets a snackbar.
                _state.update {
                    if (it.projects == null) it.copy(loading = false, loadError = e) else it.copy(loading = false, error = e)
                }
            }
        }
    }

    fun join(projectId: String) {
        val account = account ?: return
        if (projectId in _state.value.joining) return
        _state.update { it.copy(joining = it.joining + projectId) }
        viewModelScope.launch {
            val joinedId = try {
                repository.join(AccountProject(account.account, projectId))
            } catch (e: AlreadyJoinedException) {
                e.projectId
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(joining = it.joining - projectId, error = e) }
                return@launch
            }
            _state.update { state ->
                state.copy(
                    joining = state.joining - projectId,
                    projects = state.projects?.map {
                        if (it.projectId == projectId) it.copy(joinedProjectId = joinedId) else it
                    },
                )
            }
        }
    }

    /** Creates a project in the account, with the account's user as its first member if [addMe]. */
    fun createProject(name: String, addMe: Boolean) {
        val account = account ?: return
        if (_state.value.creating || name.isBlank()) return
        _state.update { it.copy(creating = true) }
        viewModelScope.launch {
            try {
                val me = if (addMe) MemberPayload(name = account.userId, weight = 1.0, userId = account.userId) else null
                val projectId = repository.createProject(account.account, name, me)
                _state.update { it.copy(creating = false, createdProjectId = projectId) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(creating = false, error = e) }
            }
        }
    }

    fun createdProjectOpened() = _state.update { it.copy(createdProjectId = null) }

    fun joinAll() = _state.value.joinable.forEach { join(it.projectId) }

    /**
     * Forgets Cloudsplit's own login and revokes its app password on the server. Projects joined with
     * it stay, but don't sync until the user logs in again.
     */
    fun logOut() {
        val name = account?.takeIf { it.loggedIn }?.account?.name ?: return
        val stored = logins?.get(name)
        logins?.remove(name)
        if (stored != null && login != null) {
            // Best effort: offline, the password stays valid until revoked in Nextcloud's settings.
            backgroundScope?.launch { runCatching { login.revoke(stored) } }
        }
        _state.update { it.copy(loggedOut = true) }
    }

    fun dismissError() = _state.update { it.copy(error = null) }
}
