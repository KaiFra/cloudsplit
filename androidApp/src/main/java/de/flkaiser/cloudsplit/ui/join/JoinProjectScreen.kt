package de.flkaiser.cloudsplit.ui.join

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.flkaiser.cloudsplit.R
import de.flkaiser.cloudsplit.link.NextcloudAccount
import de.flkaiser.cloudsplit.link.ProjectLink
import de.flkaiser.cloudsplit.nextcloud.AccountPickResult
import de.flkaiser.cloudsplit.nextcloud.PickNextcloudAccount
import de.flkaiser.cloudsplit.ui.common.appContainer
import de.flkaiser.cloudsplit.ui.common.errorMessage
import de.flkaiser.cloudsplit.ui.theme.CloudsplitTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

@Composable
fun JoinProjectScreen(
    initialLink: String?,
    onBack: () -> Unit,
    onJoined: (projectId: Long) -> Unit,
    onAccountChosen: (accountName: String) -> Unit,
    onLogin: () -> Unit,
) {
    val container = appContainer()
    val viewModel = viewModel {
        JoinProjectViewModel(container.repository, initialLink, container.appPasswordLogins.accounts)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val recentAccounts by viewModel.recentAccounts.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val pickAccount = rememberLauncherForActivityResult(PickNextcloudAccount()) { result ->
        when (result) {
            is AccountPickResult.Picked -> onAccountChosen(result.accountName)
            is AccountPickResult.Failed -> scope.launch { snackbarHostState.showSnackbar(result.message, withDismissAction = true) }
            AccountPickResult.Cancelled -> Unit
        }
    }
    val context = LocalContext.current
    val alreadyJoinedMessage = stringResource(R.string.join_already_joined)

    LaunchedEffect(state.joinedProjectId) {
        val projectId = state.joinedProjectId ?: return@LaunchedEffect
        if (state.alreadyJoined) Toast.makeText(context, alreadyJoinedMessage, Toast.LENGTH_SHORT).show()
        onJoined(projectId)
    }

    val error = state.error
    val errorText = error?.let { errorMessage(it) }
    LaunchedEffect(error) {
        if (errorText != null) {
            snackbarHostState.showSnackbar(errorText, withDismissAction = true)
            viewModel.dismissError()
        }
    }

    JoinProjectContent(
        state = state,
        recentAccounts = recentAccounts,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onChooseAccount = { pickAccount.launch(Unit) },
        onLogin = onLogin,
        onRecentAccount = { onAccountChosen(it.name) },
        onModeChange = viewModel::setMode,
        onLinkTextChange = viewModel::setLinkText,
        onLinkPasswordChange = viewModel::setLinkPassword,
        onServerChange = viewModel::setServer,
        onProjectIdChange = viewModel::setProjectId,
        onPasswordChange = viewModel::setPassword,
        onJoin = viewModel::join,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JoinProjectContent(
    state: JoinUiState,
    recentAccounts: List<NextcloudAccount>,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onChooseAccount: () -> Unit,
    onLogin: () -> Unit,
    onRecentAccount: (NextcloudAccount) -> Unit,
    onModeChange: (JoinMode) -> Unit,
    onLinkTextChange: (String) -> Unit,
    onLinkPasswordChange: (String) -> Unit,
    onServerChange: (String) -> Unit,
    onProjectIdChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onJoin: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.join_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            Button(
                onClick = onJoin,
                enabled = state.result != null && !state.joining,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(16.dp),
            ) {
                if (state.joining) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.join_joining), Modifier.padding(start = 12.dp))
                } else {
                    Text(stringResource(R.string.action_join))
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
            AccountCard(recentAccounts, onLogin, onChooseAccount, onRecentAccount)
            Text(
                stringResource(R.string.join_or_link),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )

            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                JoinMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = state.mode == mode,
                        onClick = { onModeChange(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index, JoinMode.entries.size),
                        // The default check mark slides in next to the selected label, which shifts the
                        // labels sideways and wraps "Enter manually" onto a second line on narrow screens,
                        // so the whole row jumps. The filled background already marks the selection.
                        icon = {},
                    ) {
                        Text(
                            stringResource(
                                when (mode) {
                                    JoinMode.Link -> R.string.join_mode_link
                                    JoinMode.Manual -> R.string.join_mode_manual
                                }
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            when (state.mode) {
                JoinMode.Link -> LinkInput(state, onLinkTextChange, onLinkPasswordChange)
                JoinMode.Manual -> ManualInput(state, onServerChange, onProjectIdChange, onPasswordChange)
            }

            AnimatedVisibility(visible = state.result != null) {
                state.result?.let { ProjectSummary(it) }
            }
        }
    }
}

/**
 * Joining with a Nextcloud account lists all its projects, no share link needed: logged in here with
 * Login Flow v2, or an account of the Nextcloud app.
 */
@Composable
private fun AccountCard(
    recentAccounts: List<NextcloudAccount>,
    onLogin: () -> Unit,
    onChooseAccount: () -> Unit,
    onRecentAccount: (NextcloudAccount) -> Unit,
) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.AccountCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.join_account_title), style = MaterialTheme.typography.titleMedium)
            }
            Text(
                stringResource(R.string.join_account_text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            recentAccounts.forEach { account ->
                AssistChip(
                    onClick = { onRecentAccount(account) },
                    label = { Text(account.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Outlined.Cloud, contentDescription = null, Modifier.size(18.dp)) },
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onLogin) { Text(stringResource(R.string.action_log_in)) }
                OutlinedButton(onClick = onChooseAccount) { Text(stringResource(R.string.action_nextcloud_app)) }
            }
        }
    }
}

private val INVALID_LINK_DELAY = 1.seconds

@Composable
private fun LinkInput(
    state: JoinUiState,
    onLinkTextChange: (String) -> Unit,
    onLinkPasswordChange: (String) -> Unit,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    // Don't flag a link while it's still being typed, only once the input settled.
    var inputSettled by remember { mutableStateOf(true) }
    LaunchedEffect(state.linkText) {
        inputSettled = false
        delay(INVALID_LINK_DELAY)
        inputSettled = true
    }
    val showInvalid = state.linkInvalid && inputSettled

    Text(
        stringResource(R.string.join_link_hint),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedTextField(
        value = state.linkText,
        onValueChange = onLinkTextChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.join_link_label)) },
        leadingIcon = { Icon(Icons.Outlined.Link, contentDescription = null) },
        trailingIcon = {
            if (state.linkText.isEmpty()) {
                IconButton(onClick = {
                    scope.launch {
                        val text = clipboard.getClipEntry()?.clipData
                            ?.takeIf { it.itemCount > 0 }
                            ?.getItemAt(0)?.text?.toString()
                        if (text != null) onLinkTextChange(text)
                    }
                }) {
                    Icon(Icons.Filled.ContentPaste, stringResource(R.string.action_paste))
                }
            } else {
                IconButton(onClick = { onLinkTextChange("") }) {
                    Icon(Icons.Filled.Close, stringResource(R.string.action_clear))
                }
            }
        },
        isError = showInvalid,
        supportingText = if (showInvalid) {
            {
                val accountLink = state.accountLink
                Text(
                    if (accountLink != null) {
                        stringResource(R.string.join_link_needs_account, accountLink.projectId)
                    } else {
                        stringResource(R.string.join_link_invalid)
                    }
                )
            }
        } else null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
    )
    // Web share links never contain the password, but the share may still have one.
    if (state.parsedLink?.password?.isEmpty() == true) {
        PasswordField(
            value = state.linkPassword,
            onValueChange = onLinkPasswordChange,
            label = stringResource(R.string.join_password_optional_label),
        )
    }
}

@Composable
private fun ManualInput(
    state: JoinUiState,
    onServerChange: (String) -> Unit,
    onProjectIdChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = state.server,
        onValueChange = onServerChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.join_server_label)) },
        placeholder = { Text("cloud.example.com") },
        leadingIcon = { Icon(Icons.Outlined.Dns, contentDescription = null) },
        isError = state.serverInvalid,
        supportingText = if (state.serverInvalid) {
            { Text(stringResource(R.string.join_server_invalid)) }
        } else null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
    )
    OutlinedTextField(
        value = state.projectId,
        onValueChange = onProjectIdChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.join_project_label)) },
        leadingIcon = { Icon(Icons.Outlined.Folder, contentDescription = null) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
    )
    PasswordField(
        value = state.password,
        onValueChange = onPasswordChange,
        label = stringResource(R.string.join_password_label),
    )
}

@Composable
private fun PasswordField(value: String, onValueChange: (String) -> Unit, label: String) {
    var visible by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        leadingIcon = { Icon(Icons.Outlined.Key, contentDescription = null) },
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    stringResource(if (visible) R.string.action_hide_password else R.string.action_show_password),
                )
            }
        },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
    )
}

@Composable
private fun ProjectSummary(link: ProjectLink) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.join_summary_title), style = MaterialTheme.typography.titleMedium)
            SummaryRow(Icons.Outlined.Dns, stringResource(R.string.join_server_label), link.serverUrl)
            SummaryRow(Icons.Outlined.Folder, stringResource(R.string.join_project_label), link.projectId)
            SummaryRow(
                Icons.Outlined.Key,
                stringResource(R.string.join_password_label),
                stringResource(if (link.password.isEmpty()) R.string.join_password_none else R.string.join_password_set),
            )
            if (!link.isSecure) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Text(
                        stringResource(R.string.join_insecure_warning),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryRow(icon: ImageVector, label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Preview
@Composable
private fun JoinProjectPreview() {
    CloudsplitTheme(dynamicColor = false) {
        JoinProjectContent(
            state = JoinUiState(linkText = "https://cloud.example.com/index.php/apps/cospend/s/abc123"),
            recentAccounts = listOf(NextcloudAccount("kai@cloud.example.com", "https://cloud.example.com")),
            snackbarHostState = remember { SnackbarHostState() },
            onBack = {}, onChooseAccount = {}, onLogin = {}, onRecentAccount = {}, onModeChange = {}, onLinkTextChange = {}, onLinkPasswordChange = {},
            onServerChange = {}, onProjectIdChange = {}, onPasswordChange = {}, onJoin = {},
        )
    }
}
