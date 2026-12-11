package de.flkaiser.cloudsplit.ui.join

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.flkaiser.cloudsplit.data.AlreadyJoinedException
import de.flkaiser.cloudsplit.data.ProjectRepository
import de.flkaiser.cloudsplit.link.AccountProjectLink
import de.flkaiser.cloudsplit.link.NextcloudAccount
import de.flkaiser.cloudsplit.link.ProjectLink
import de.flkaiser.cloudsplit.nextcloud.AccountInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class JoinMode { Link, Manual }

data class JoinUiState(
    val mode: JoinMode = JoinMode.Link,
    val linkText: String = "",
    /** Extra password for share links that don't carry one. */
    val linkPassword: String = "",
    val server: String = "",
    val projectId: String = "",
    val password: String = "",
    val joining: Boolean = false,
    val error: Throwable? = null,
    /** Set once joined; the screen navigates to it. */
    val joinedProjectId: Long? = null,
    val alreadyJoined: Boolean = false,
) {
    val parsedLink: ProjectLink? = ProjectLink.parse(linkText)
    val linkInvalid: Boolean = linkText.isNotBlank() && parsedLink == null
    /** Set for old MoneyBuster links that name a project ID, which needs a Nextcloud account. */
    val accountLink: AccountProjectLink? = if (linkInvalid) ProjectLink.parseAccountLink(linkText) else null
    val serverInvalid: Boolean = server.isNotBlank() && ProjectLink.normalizeServerUrl(server) == null

    /** The project to join, or null while the input is incomplete or invalid. */
    val result: ProjectLink? = when (mode) {
        JoinMode.Link -> parsedLink?.let {
            if (it.password.isEmpty()) it.copy(password = linkPassword) else it
        }
        JoinMode.Manual -> ProjectLink.manual(server, projectId, password)
    }
}

/**
 * An account offered on the join screen.
 *
 * @param userId the Nextcloud user ID for the profile picture, null if the account is gone.
 * @param loggedIn true for Cloudsplit's own login, false for an account of the Nextcloud app.
 */
data class RecentAccount(val account: NextcloudAccount, val userId: String?, val loggedIn: Boolean) {
    /** e.g. `cloud.example.com` */
    val host: String get() = account.serverUrl.substringAfter("://")

    /** The login name part of the account name, e.g. `kai`. */
    val user: String get() = account.name.removeSuffix("@$host").let {
        if (it == account.name) it.substringBeforeLast('@') else it
    }
}

/**
 * @param loggedInAccounts accounts Cloudsplit logged in to itself, offered even without joined projects.
 * @param accountInfo what is known about an account by its name, null if it is gone.
 */
class JoinProjectViewModel(
    private val repository: ProjectRepository,
    initialLink: String? = null,
    loggedInAccounts: Flow<List<NextcloudAccount>> = flowOf(emptyList()),
    private val accountInfo: (accountName: String) -> AccountInfo? = { null },
) : ViewModel() {
    private val _state = MutableStateFlow(JoinUiState(linkText = initialLink.orEmpty()))
    val state: StateFlow<JoinUiState> = _state.asStateFlow()

    /** Accounts logged in or used before, offered as shortcuts. */
    val recentAccounts: StateFlow<List<RecentAccount>> =
        combine(repository.observeAccounts(), loggedInAccounts) { used, loggedIn ->
            (used + loggedIn).distinctBy { it.name }.sortedBy { it.name.lowercase() }.map { account ->
                val info = accountInfo(account.name)
                RecentAccount(account, info?.userId?.ifEmpty { null }, info?.loggedIn == true)
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setMode(mode: JoinMode) = _state.update { current ->
        // Carry a valid link over so switching to manual lets the user tweak it.
        val link = current.parsedLink
        if (mode == JoinMode.Manual && link != null && current.server.isBlank()) {
            current.copy(
                mode = mode,
                server = link.serverUrl,
                projectId = link.projectId,
                password = link.password.ifEmpty { current.linkPassword },
            )
        } else {
            current.copy(mode = mode)
        }
    }

    /** Takes the link out of a whole pasted message, e.g. "Join our trip: https://…". */
    fun setLinkText(value: String) = _state.update {
        val link = if (ProjectLink.parse(value) == null) ProjectLink.findLink(value) else null
        it.copy(linkText = link ?: value)
    }
    /** A link from the QR scanner: shown in the link input, whichever input was open. */
    fun setScannedLink(value: String) = _state.update { it.copy(mode = JoinMode.Link, linkText = value) }
    fun setLinkPassword(value: String) = _state.update { it.copy(linkPassword = value) }
    fun setServer(value: String) = _state.update { it.copy(server = value) }
    fun setProjectId(value: String) = _state.update { it.copy(projectId = value) }
    fun setPassword(value: String) = _state.update { it.copy(password = value) }

    fun join() {
        val link = _state.value.result ?: return
        if (_state.value.joining) return
        _state.update { it.copy(joining = true, error = null) }
        viewModelScope.launch {
            try {
                val projectId = repository.join(link)
                _state.update { it.copy(joining = false, joinedProjectId = projectId) }
            } catch (e: AlreadyJoinedException) {
                _state.update { it.copy(joining = false, joinedProjectId = e.projectId, alreadyJoined = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(joining = false, error = e) }
            }
        }
    }

    fun dismissError() = _state.update { it.copy(error = null) }
}
