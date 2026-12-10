package de.flkaiser.cloudsplit.ui.login

import android.content.ActivityNotFoundException
import android.content.Context
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.flkaiser.cloudsplit.R
import de.flkaiser.cloudsplit.api.CospendException
import de.flkaiser.cloudsplit.api.LoginFlow
import de.flkaiser.cloudsplit.ui.common.appContainer
import de.flkaiser.cloudsplit.ui.common.errorMessage
import de.flkaiser.cloudsplit.ui.theme.CloudsplitTheme
import kotlinx.coroutines.launch

/** Logs in to a Nextcloud server in the browser, without the Nextcloud app. */
@Composable
fun NextcloudLoginScreen(onBack: () -> Unit, onLoggedIn: (accountName: String) -> Unit) {
    val container = appContainer()
    val viewModel = viewModel {
        NextcloudLoginViewModel(container.nextcloudLogin, container.appPasswordLogins, container.appScope)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val noBrowserMessage = stringResource(R.string.login_no_browser)

    fun openBrowser(flow: LoginFlow) {
        if (!context.openLoginPage(flow.loginUrl)) {
            scope.launch { snackbarHostState.showSnackbar(noBrowserMessage, withDismissAction = true) }
        }
    }

    val step = state.step
    LaunchedEffect(step, state.pageOpened) {
        when (step) {
            // Only once: after returning from the browser the screen must not open it again.
            is LoginStep.Browser -> if (!state.pageOpened) {
                viewModel.onPageOpened()
                openBrowser(step.flow)
            }
            is LoginStep.Done -> onLoggedIn(step.accountName)
            else -> Unit
        }
    }

    val error = state.error
    val errorText = error?.let { loginErrorMessage(it) }
    LaunchedEffect(error) {
        if (errorText != null) {
            snackbarHostState.showSnackbar(errorText, withDismissAction = true)
            viewModel.dismissError()
        }
    }

    NextcloudLoginContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onBack = {
            viewModel.cancel()
            onBack()
        },
        onServerChange = viewModel::setServer,
        onStart = viewModel::start,
        onOpenAgain = { (step as? LoginStep.Browser)?.let { openBrowser(it.flow) } },
        onCancel = viewModel::cancel,
    )
}

/** Opens the login page in a Custom Tab, or any browser. False if there is none. */
private fun Context.openLoginPage(url: String): Boolean = try {
    CustomTabsIntent.Builder().setShowTitle(true).build().launchUrl(this, url.toUri())
    true
} catch (e: ActivityNotFoundException) {
    false
}

@Composable
private fun loginErrorMessage(error: LoginError): String = when (error) {
    LoginError.TimedOut -> stringResource(R.string.login_timed_out)
    is LoginError.Failed -> when ((error.cause as? CospendException)?.kind) {
        // The generic texts talk about Cospend, but here it's about Nextcloud itself.
        CospendException.Kind.NotFound, CospendException.Kind.InvalidResponse ->
            stringResource(R.string.login_no_nextcloud)
        else -> errorMessage(error.cause)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NextcloudLoginContent(
    state: LoginUiState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onServerChange: (String) -> Unit,
    onStart: () -> Unit,
    onOpenAgain: () -> Unit,
    onCancel: () -> Unit,
) {
    val waiting = state.step is LoginStep.Browser || state.step is LoginStep.Done
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.login_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (!waiting) {
                Button(
                    onClick = onStart,
                    enabled = state.canStart,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(16.dp),
                ) {
                    if (state.step == LoginStep.Starting) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Text(stringResource(R.string.action_continue_in_browser))
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.padding(start = 8.dp).size(18.dp))
                    }
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (waiting) {
                Waiting(onOpenAgain, onCancel)
            } else {
                Text(
                    stringResource(R.string.login_text),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = state.server,
                    onValueChange = onServerChange,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = state.step == LoginStep.Server,
                    label = { Text(stringResource(R.string.join_server_label)) },
                    placeholder = { Text("cloud.example.com") },
                    leadingIcon = { Icon(Icons.Outlined.Dns, contentDescription = null) },
                    isError = state.serverInvalid,
                    supportingText = if (state.serverInvalid) {
                        { Text(stringResource(R.string.join_server_invalid)) }
                    } else null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { onStart() }),
                )
                Hint(Icons.Outlined.Lock, stringResource(R.string.login_privacy))
            }
        }
    }
}

@Composable
private fun Waiting(onOpenAgain: () -> Unit, onCancel: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator()
        Text(stringResource(R.string.login_waiting_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(
            stringResource(R.string.login_waiting_text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        OutlinedButton(onClick = onOpenAgain) {
            Text(stringResource(R.string.action_open_login_page))
            Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.padding(start = 8.dp).size(18.dp))
        }
        TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
    }
}

@Composable
private fun Hint(icon: ImageVector, text: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Preview
@Composable
private fun NextcloudLoginPreview() {
    CloudsplitTheme(dynamicColor = false) {
        NextcloudLoginContent(
            state = LoginUiState(server = "cloud.example.com"),
            snackbarHostState = remember { SnackbarHostState() },
            onBack = {}, onServerChange = {}, onStart = {}, onOpenAgain = {}, onCancel = {},
        )
    }
}

@Preview
@Composable
private fun NextcloudLoginWaitingPreview() {
    CloudsplitTheme(dynamicColor = false) {
        NextcloudLoginContent(
            state = LoginUiState(
                server = "cloud.example.com",
                step = LoginStep.Browser(LoginFlow("https://cloud.example.com/login", LoginFlow.Poll("t", "https://cloud.example.com/poll"))),
            ),
            snackbarHostState = remember { SnackbarHostState() },
            onBack = {}, onServerChange = {}, onStart = {}, onOpenAgain = {}, onCancel = {},
        )
    }
}
