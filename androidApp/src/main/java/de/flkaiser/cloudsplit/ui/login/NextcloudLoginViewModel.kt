package de.flkaiser.cloudsplit.ui.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.flkaiser.cloudsplit.api.CospendException
import de.flkaiser.cloudsplit.api.LoginFlow
import de.flkaiser.cloudsplit.api.NextcloudLogin
import de.flkaiser.cloudsplit.link.ProjectLink
import de.flkaiser.cloudsplit.nextcloud.AppPasswordLogins
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

sealed interface LoginStep {
    /** Entering the server address. */
    data object Server : LoginStep
    data object Starting : LoginStep
    /** The login page is open in the browser; Cloudsplit polls until the user is done. */
    data class Browser(val flow: LoginFlow) : LoginStep
    /** Logged in; the screen goes on to the account's projects. */
    data class Done(val accountName: String) : LoginStep
}

data class LoginUiState(
    val server: String = "",
    val step: LoginStep = LoginStep.Server,
    /** Whether the login page of the current [LoginStep.Browser] was opened. */
    val pageOpened: Boolean = false,
    /** Shown once, then dismissed. */
    val error: LoginError? = null,
) {
    val serverInvalid: Boolean = server.isNotBlank() && ProjectLink.normalizeServerUrl(server) == null
    val canStart: Boolean = step == LoginStep.Server && server.isNotBlank() && !serverInvalid
}

sealed interface LoginError {
    data class Failed(val cause: Throwable) : LoginError
    /** The server forgets a login after 20 minutes. */
    data object TimedOut : LoginError
}

/**
 * Logs in to Nextcloud with Login Flow v2 and stores the app password.
 *
 * @param backgroundScope outlives the screen, for revoking a replaced app password.
 */
class NextcloudLoginViewModel(
    private val login: NextcloudLogin,
    private val logins: AppPasswordLogins,
    private val backgroundScope: CoroutineScope,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) : ViewModel() {
    private val _state = MutableStateFlow(LoginUiState())
    val state: StateFlow<LoginUiState> = _state.asStateFlow()

    private var job: Job? = null

    fun setServer(value: String) = _state.update { it.copy(server = value) }

    fun start() {
        if (!_state.value.canStart) return
        _state.update { it.copy(step = LoginStep.Starting, error = null) }
        job = viewModelScope.launch {
            val flow = try {
                login.start(_state.value.server)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(step = LoginStep.Server, error = LoginError.Failed(e)) }
                return@launch
            }
            _state.update { it.copy(step = LoginStep.Browser(flow), pageOpened = false) }
            poll(flow)
        }
    }

    private suspend fun poll(flow: LoginFlow) {
        val started = timeSource.markNow()
        var interval = POLL_INTERVAL
        while (started.elapsedNow() < LOGIN_TIMEOUT) {
            delay(interval)
            val result = try {
                login.poll(flow)
            } catch (e: CancellationException) {
                throw e
            } catch (e: CospendException) {
                when (e.kind) {
                    // Flaky connection while switching apps, or throttled: keep waiting.
                    CospendException.Kind.Network -> null
                    CospendException.Kind.RateLimited -> {
                        interval = (interval * 2).coerceAtMost(MAX_POLL_INTERVAL)
                        null
                    }
                    else -> {
                        _state.update { it.copy(step = LoginStep.Server, error = LoginError.Failed(e)) }
                        return
                    }
                }
            } ?: continue

            val replaced = logins.get(result.account.name)
            logins.save(result)
            // Logged in again: the old app password isn't needed anymore.
            if (replaced != null && replaced.appPassword != result.appPassword) {
                backgroundScope.launch { runCatching { login.revoke(replaced) } }
            }
            _state.update { it.copy(step = LoginStep.Done(result.account.name)) }
            return
        }
        _state.update { it.copy(step = LoginStep.Server, error = LoginError.TimedOut) }
    }

    fun cancel() {
        job?.cancel()
        job = null
        _state.update { it.copy(step = LoginStep.Server) }
    }

    fun onPageOpened() = _state.update { it.copy(pageOpened = true) }

    fun dismissError() = _state.update { it.copy(error = null) }

    private companion object {
        val POLL_INTERVAL = 2.seconds
        val MAX_POLL_INTERVAL = 30.seconds
        val LOGIN_TIMEOUT = 20.minutes
    }
}
