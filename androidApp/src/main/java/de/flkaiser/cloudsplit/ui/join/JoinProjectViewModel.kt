package de.flkaiser.cloudsplit.ui.join

import androidx.lifecycle.ViewModel
import de.flkaiser.cloudsplit.link.ProjectLink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class JoinMode { Link, Manual }

data class JoinUiState(
    val mode: JoinMode = JoinMode.Link,
    val linkText: String = "",
    /** Extra password for share links that don't carry one. */
    val linkPassword: String = "",
    val server: String = "",
    val projectId: String = "",
    val password: String = "",
) {
    val parsedLink: ProjectLink? = ProjectLink.parse(linkText)
    val linkInvalid: Boolean = linkText.isNotBlank() && parsedLink == null
    val serverInvalid: Boolean = server.isNotBlank() && ProjectLink.normalizeServerUrl(server) == null

    /** The project to join, or null while the input is incomplete or invalid. */
    val result: ProjectLink? = when (mode) {
        JoinMode.Link -> parsedLink?.let {
            if (it.password.isEmpty()) it.copy(password = linkPassword) else it
        }
        JoinMode.Manual -> ProjectLink.manual(server, projectId, password)
    }
}

class JoinProjectViewModel : ViewModel() {
    private val _state = MutableStateFlow(JoinUiState())
    val state: StateFlow<JoinUiState> = _state.asStateFlow()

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

    fun setLinkText(value: String) = _state.update { it.copy(linkText = value) }
    fun setLinkPassword(value: String) = _state.update { it.copy(linkPassword = value) }
    fun setServer(value: String) = _state.update { it.copy(server = value) }
    fun setProjectId(value: String) = _state.update { it.copy(projectId = value) }
    fun setPassword(value: String) = _state.update { it.copy(password = value) }
}
