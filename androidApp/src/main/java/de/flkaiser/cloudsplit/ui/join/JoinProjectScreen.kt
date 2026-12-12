package de.flkaiser.cloudsplit.ui.join

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.flkaiser.cloudsplit.R
import de.flkaiser.cloudsplit.link.NextcloudAccount
import de.flkaiser.cloudsplit.link.ProjectLink
import de.flkaiser.cloudsplit.nextcloud.AccountPickResult
import de.flkaiser.cloudsplit.nextcloud.AvatarSource
import de.flkaiser.cloudsplit.nextcloud.PickNextcloudAccount
import de.flkaiser.cloudsplit.ui.common.Avatar
import de.flkaiser.cloudsplit.ui.common.appContainer
import de.flkaiser.cloudsplit.ui.common.errorMessage
import de.flkaiser.cloudsplit.ui.theme.CloudsplitTheme
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun JoinProjectScreen(
    initialLink: String?,
    onBack: () -> Unit,
    onJoined: (projectId: Long) -> Unit,
    // create: open "New project" in the account instead of only listing its projects.
    onAccountChosen: (accountName: String, create: Boolean) -> Unit,
    onLogin: (create: Boolean) -> Unit,
) {
    val container = appContainer()
    val viewModel = viewModel {
        JoinProjectViewModel(
            container.repository,
            initialLink,
            container.appPasswordLogins.accounts,
            container.nextcloudAccounts::get,
        )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val recentAccounts by viewModel.recentAccounts.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // Whether the account picked in the Nextcloud app is for a new project rather than for joining.
    var createAfterPick by rememberSaveable { mutableStateOf(false) }
    val pickAccount = rememberLauncherForActivityResult(PickNextcloudAccount()) { result ->
        when (result) {
            is AccountPickResult.Picked -> onAccountChosen(result.accountName, createAfterPick)
            is AccountPickResult.Failed -> scope.launch { snackbarHostState.showSnackbar(result.message, withDismissAction = true) }
            AccountPickResult.Cancelled -> Unit
        }
    }
    val context = LocalContext.current
    val alreadyJoinedMessage = stringResource(R.string.join_already_joined)

    var scanning by rememberSaveable { mutableStateOf(false) }
    val cameraDeniedMessage = stringResource(R.string.scan_camera_denied)
    val openSettingsLabel = stringResource(R.string.scan_open_settings)
    val requestCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            scanning = true
        } else {
            scope.launch {
                val result = snackbarHostState.showSnackbar(
                    cameraDeniedMessage, actionLabel = openSettingsLabel, duration = SnackbarDuration.Long,
                )
                // Once denied twice, Android no longer asks; the permission can only be granted in the settings.
                if (result == SnackbarResult.ActionPerformed) {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    )
                }
            }
        }
    }
    val onScan: () -> Unit = {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            scanning = true
        } else {
            requestCamera.launch(Manifest.permission.CAMERA)
        }
    }
    if (scanning) {
        QrScannerDialog(
            onScanned = {
                scanning = false
                viewModel.setScannedLink(it)
            },
            onDismiss = { scanning = false },
        )
    }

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

    var choosingCreateAccount by rememberSaveable { mutableStateOf(false) }
    if (choosingCreateAccount) {
        CreateAccountDialog(
            recentAccounts = recentAccounts,
            onRecentAccount = {
                choosingCreateAccount = false
                onAccountChosen(it.account.name, true)
            },
            onLogin = {
                choosingCreateAccount = false
                onLogin(true)
            },
            onChooseAccount = {
                choosingCreateAccount = false
                createAfterPick = true
                pickAccount.launch(Unit)
            },
            onDismiss = { choosingCreateAccount = false },
        )
    }

    JoinProjectContent(
        state = state,
        recentAccounts = recentAccounts,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onCreateProject = {
            // With a single account there is nothing to choose.
            val only = recentAccounts.singleOrNull()
            if (only != null) onAccountChosen(only.account.name, true) else choosingCreateAccount = true
        },
        onChooseAccount = {
            createAfterPick = false
            pickAccount.launch(Unit)
        },
        onLogin = { onLogin(false) },
        onRecentAccount = { onAccountChosen(it.account.name, false) },
        onModeChange = viewModel::setMode,
        onLinkTextChange = viewModel::setLinkText,
        onScan = onScan,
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
    recentAccounts: List<RecentAccount>,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onCreateProject: () -> Unit,
    onChooseAccount: () -> Unit,
    onLogin: () -> Unit,
    onRecentAccount: (RecentAccount) -> Unit,
    onModeChange: (JoinMode) -> Unit,
    onLinkTextChange: (String) -> Unit,
    onScan: () -> Unit,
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
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        ) {
            SectionTitle(stringResource(R.string.add_new_title))
            SectionText(stringResource(R.string.add_new_text))
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                AddAccountItem(
                    Icons.Outlined.CreateNewFolder,
                    stringResource(R.string.add_new_create),
                    stringResource(R.string.add_new_create_text),
                    ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    onCreateProject,
                )
            }

            SectionTitle(stringResource(R.string.join_account_title), Modifier.padding(top = 32.dp))
            SectionText(stringResource(R.string.join_account_text))
            AccountList(recentAccounts, onRecentAccount, onLogin, onChooseAccount)

            SectionTitle(stringResource(R.string.join_or_link), Modifier.padding(top = 32.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp)) {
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

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (state.mode) {
                    JoinMode.Link -> LinkInput(state, onLinkTextChange, onScan, onLinkPasswordChange)
                    JoinMode.Manual -> ManualInput(state, onServerChange, onProjectIdChange, onPasswordChange)
                }
            }

            AnimatedVisibility(visible = state.result != null) {
                state.result?.let { ProjectSummary(it, Modifier.padding(top = 8.dp)) }
            }

            Button(
                onClick = onJoin,
                enabled = state.result != null && !state.joining,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            ) {
                if (state.joining) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.join_joining), Modifier.padding(start = 12.dp))
                } else {
                    Text(stringResource(R.string.action_join))
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(bottom = 4.dp),
    )
}

@Composable
private fun SectionText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 12.dp),
    )
}

/**
 * Joining with a Nextcloud account lists all its projects, no share link needed: accounts used before,
 * then the two ways to add one (Login Flow v2 in the browser, or an account of the Nextcloud app), all as
 * rows of one list.
 */
@Composable
private fun AccountList(
    recentAccounts: List<RecentAccount>,
    onRecentAccount: (RecentAccount) -> Unit,
    onLogin: () -> Unit,
    onChooseAccount: () -> Unit,
) {
    val colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            recentAccounts.forEach { recent ->
                ListItem(
                    modifier = Modifier.clickable { onRecentAccount(recent) },
                    colors = colors,
                    leadingContent = {
                        Avatar(
                            recent.user, colorHex = null, userId = recent.userId,
                            source = AvatarSource(recent.account.serverUrl, recent.account.name),
                        )
                    },
                    headlineContent = { Text(recent.user, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = {
                        val kind = stringResource(
                            if (recent.loggedIn) R.string.join_account_logged_in else R.string.join_account_app
                        )
                        Text("${recent.host} · $kind", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                )
            }
            if (recentAccounts.isNotEmpty()) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            AddAccountItem(
                Icons.AutoMirrored.Outlined.Login,
                stringResource(R.string.join_log_in),
                stringResource(R.string.join_log_in_text),
                colors,
                onLogin,
            )
            AddAccountItem(
                Icons.Outlined.PhoneAndroid,
                stringResource(R.string.join_use_app),
                stringResource(R.string.join_use_app_text),
                colors,
                onChooseAccount,
            )
        }
    }
}

/** Asks in which Nextcloud account a new project goes: one used before, or a new login. */
@Composable
private fun CreateAccountDialog(
    recentAccounts: List<RecentAccount>,
    onRecentAccount: (RecentAccount) -> Unit,
    onLogin: () -> Unit,
    onChooseAccount: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.CreateNewFolder, contentDescription = null) },
        title = { Text(stringResource(R.string.add_new_choose_account)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.add_new_choose_account_text))
                AccountList(recentAccounts, onRecentAccount, onLogin, onChooseAccount)
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
private fun AddAccountItem(
    icon: ImageVector,
    title: String,
    text: String,
    colors: ListItemColors,
    onClick: () -> Unit,
) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        colors = colors,
        leadingContent = {
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        },
        headlineContent = { Text(title) },
        supportingContent = { Text(text) },
    )
}

private val INVALID_LINK_DELAY = 1.seconds

@Composable
private fun LinkInput(
    state: JoinUiState,
    onLinkTextChange: (String) -> Unit,
    onScan: () -> Unit,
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
        supportingText = {
            val accountLink = state.accountLink
            Text(
                when {
                    !showInvalid -> stringResource(R.string.join_link_hint)
                    accountLink != null -> stringResource(R.string.join_link_needs_account, accountLink.projectId)
                    else -> stringResource(R.string.join_link_invalid)
                }
            )
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
    )
    if (state.parsedLink == null) {
        FilledTonalButton(onClick = onScan, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Outlined.QrCodeScanner, contentDescription = null, Modifier.size(18.dp))
            Text(stringResource(R.string.join_scan_qr), Modifier.padding(start = 8.dp))
        }
    }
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
private fun ProjectSummary(link: ProjectLink, modifier: Modifier = Modifier) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth(),
    ) {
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
            recentAccounts = listOf(
                RecentAccount(NextcloudAccount("kai@cloud.example.com", "https://cloud.example.com"), "kai", loggedIn = true),
            ),
            snackbarHostState = remember { SnackbarHostState() },
            onBack = {}, onCreateProject = {}, onChooseAccount = {}, onLogin = {}, onRecentAccount = {}, onModeChange = {}, onLinkTextChange = {}, onScan = {}, onLinkPasswordChange = {},
            onServerChange = {}, onProjectIdChange = {}, onPasswordChange = {}, onJoin = {},
        )
    }
}
