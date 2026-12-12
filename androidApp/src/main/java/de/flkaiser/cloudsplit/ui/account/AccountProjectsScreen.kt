package de.flkaiser.cloudsplit.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.NoAccounts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.flkaiser.cloudsplit.R
import de.flkaiser.cloudsplit.api.CospendException
import de.flkaiser.cloudsplit.data.DiscoveredProject
import de.flkaiser.cloudsplit.link.NextcloudAccount
import de.flkaiser.cloudsplit.nextcloud.AccountInfo
import de.flkaiser.cloudsplit.nextcloud.AvatarSource
import de.flkaiser.cloudsplit.ui.common.Avatar
import de.flkaiser.cloudsplit.ui.common.appContainer
import de.flkaiser.cloudsplit.ui.common.errorDetails
import de.flkaiser.cloudsplit.ui.common.errorMessage
import de.flkaiser.cloudsplit.ui.common.errorSummary
import de.flkaiser.cloudsplit.ui.theme.CloudsplitTheme

/** The Cospend projects of a Nextcloud app account, to join them without share links. */
@Composable
fun AccountProjectsScreen(
    accountName: String,
    onBack: () -> Unit,
    onOpenProject: (projectId: Long) -> Unit,
    onProjectCreated: (projectId: Long) -> Unit = onOpenProject,
    /** Opens the "New project" dialog right away, when the user came here to create one. */
    startCreating: Boolean = false,
) {
    val container = appContainer()
    val viewModel = viewModel(key = "account-$accountName") {
        AccountProjectsViewModel(
            container.repository,
            container.nextcloudAccounts.get(accountName),
            container.appPasswordLogins,
            container.nextcloudLogin,
            container.appScope,
        )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var confirmLogOut by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.loggedOut) {
        if (state.loggedOut) onBack()
    }
    LaunchedEffect(state.createdProjectId) {
        state.createdProjectId?.let {
            viewModel.createdProjectOpened()
            onProjectCreated(it)
        }
    }
    var creatingProject by rememberSaveable { mutableStateOf(startCreating) }
    if (creatingProject && viewModel.account != null) {
        CreateProjectDialog(
            userId = viewModel.account.userId,
            onCreate = { name, addMe ->
                creatingProject = false
                viewModel.createProject(name, addMe)
            },
            onDismiss = { creatingProject = false },
        )
    }
    if (confirmLogOut && viewModel.account != null) {
        AlertDialog(
            onDismissRequest = { confirmLogOut = false },
            title = { Text(stringResource(R.string.log_out_title)) },
            text = { Text(stringResource(R.string.log_out_text, viewModel.account.displayName)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmLogOut = false
                    viewModel.logOut()
                }) { Text(stringResource(R.string.action_log_out)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmLogOut = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    val error = state.error
    val errorText = error?.let { errorMessage(it) }
    LaunchedEffect(error) {
        if (errorText != null) {
            snackbarHostState.showSnackbar(errorText, withDismissAction = true)
            viewModel.dismissError()
        }
    }

    AccountProjectsContent(
        account = viewModel.account,
        state = state,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onRefresh = viewModel::load,
        onJoin = viewModel::join,
        onJoinAll = viewModel::joinAll,
        onOpenProject = onOpenProject,
        onLogOut = { confirmLogOut = true },
        onCreateProject = { creatingProject = true },
    )
}

@Composable
private fun CreateProjectDialog(userId: String, onCreate: (name: String, addMe: Boolean) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var addMe by rememberSaveable { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.CreateNewFolder, contentDescription = null) },
        title = { Text(stringResource(R.string.create_project_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.create_project_name)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    Modifier.fillMaxWidth().toggleable(value = addMe, role = Role.Checkbox, onValueChange = { addMe = it }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = addMe, onCheckedChange = null)
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.create_project_add_me, userId))
                }
                Text(
                    stringResource(R.string.create_project_info),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name.trim(), addMe) }, enabled = name.isNotBlank()) {
                Text(stringResource(R.string.action_create))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountProjectsContent(
    account: AccountInfo?,
    state: AccountProjectsUiState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onJoin: (String) -> Unit,
    onJoinAll: () -> Unit,
    onOpenProject: (Long) -> Unit,
    onLogOut: () -> Unit,
    onCreateProject: () -> Unit = {},
) {
    Scaffold(
        floatingActionButton = {
            if (account != null && state.projects != null) {
                ExtendedFloatingActionButton(
                    onClick = { if (!state.creating) onCreateProject() },
                    icon = {
                        if (state.creating) {
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Filled.Add, contentDescription = null)
                        }
                    },
                    text = { Text(stringResource(R.string.action_new_project)) },
                )
            }
        },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.account_projects_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (state.joinable.size > 1) {
                        TextButton(onClick = onJoinAll) { Text(stringResource(R.string.action_join_all)) }
                    }
                    if (account != null) {
                        IconButton(onClick = onRefresh, enabled = !state.loading) {
                            Icon(Icons.Filled.Refresh, stringResource(R.string.action_refresh))
                        }
                    }
                    if (account?.loggedIn == true) {
                        IconButton(onClick = onLogOut) {
                            Icon(Icons.AutoMirrored.Filled.Logout, stringResource(R.string.action_log_out))
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        val projects = state.projects
        when {
            projects == null && state.loading -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                CircularProgressIndicator()
            }
            projects == null -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                LoadFailed(
                    account = account,
                    error = state.loadError ?: CospendException(CospendException.Kind.Server),
                    onRetry = onRefresh,
                    onChooseAccount = onBack,
                )
            }
            account == null -> Unit
            else -> LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp,
                    top = padding.calculateTopPadding() + 8.dp,
                    bottom = padding.calculateBottomPadding() + 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "account") { AccountHeader(account) }
                if (projects.isEmpty()) {
                    item(key = "empty") {
                        Message(
                            Icons.Outlined.Inventory2,
                            stringResource(R.string.account_projects_empty_title),
                            stringResource(R.string.account_projects_empty_text),
                        )
                    }
                }
                items(projects, key = { it.projectId }) { project ->
                    ProjectCard(
                        project,
                        joining = project.projectId in state.joining,
                        onJoin = { onJoin(project.projectId) },
                        onOpen = { project.joinedProjectId?.let(onOpenProject) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountHeader(account: AccountInfo) {
    ListItem(
        leadingContent = {
            Avatar(
                account.userId, colorHex = null, userId = account.userId,
                source = AvatarSource(account.account.serverUrl, account.account.name),
            )
        },
        headlineContent = { Text(account.userId, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(account.account.serverUrl.substringAfter("://"), maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
    )
}

@Composable
private fun ProjectCard(project: DiscoveredProject, joining: Boolean, onJoin: () -> Unit, onOpen: () -> Unit) {
    val joined = project.joinedProjectId != null
    ElevatedCard(onClick = if (joined) onOpen else onJoin, enabled = !joining, modifier = Modifier.fillMaxWidth()) {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            leadingContent = { Avatar(project.name, colorHex = null) },
            headlineContent = { Text(project.name, style = MaterialTheme.typography.titleMedium) },
            supportingContent = {
                val members = pluralStringResource(R.plurals.project_members, project.activeMemberCount, project.activeMemberCount)
                Text(if (project.archived) "$members · ${stringResource(R.string.account_project_archived)}" else members)
            },
            trailingContent = {
                when {
                    joining -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    joined -> FilledTonalButton(onClick = onOpen) {
                        Text(stringResource(R.string.action_open))
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.padding(start = 8.dp).size(18.dp))
                    }
                    else -> Button(onClick = onJoin) { Text(stringResource(R.string.action_join)) }
                }
            },
        )
    }
}

/**
 * Why the projects couldn't be loaded, in place of the list, with what the user can do about it.
 * [account] null if it is gone: then only choosing an account again helps.
 */
@Composable
private fun LoadFailed(account: AccountInfo?, error: Throwable, onRetry: () -> Unit, onChooseAccount: () -> Unit) {
    val kind = (error as? CospendException)?.kind
    val unavailable = account == null || kind == CospendException.Kind.AccountUnavailable
    Message(
        icon = if (unavailable) Icons.Outlined.NoAccounts else Icons.Outlined.CloudOff,
        title = stringResource(if (unavailable) R.string.account_unavailable_title else R.string.account_projects_failed),
        text = when {
            account == null -> stringResource(R.string.error_account_unavailable)
            unavailable && account.loggedIn -> stringResource(R.string.account_unavailable_login)
            unavailable -> stringResource(R.string.account_unavailable_app)
            // The generic text asks to check the server address, which the user didn't type here.
            kind == CospendException.Kind.NotFound -> stringResource(R.string.account_projects_no_cospend)
            else -> errorSummary(error)
        },
        // The reason the Nextcloud app or the server gave, for when the text above doesn't help.
        details = if (account == null) null else errorDetails(error),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (unavailable) {
                OutlinedButton(onClick = onChooseAccount) { Text(stringResource(R.string.action_choose_account)) }
            }
            if (account != null) {
                Button(onClick = onRetry) {
                    Icon(Icons.Filled.Refresh, contentDescription = null, Modifier.size(ButtonDefaults.IconSize))
                    Text(stringResource(R.string.action_retry), Modifier.padding(start = ButtonDefaults.IconSpacing))
                }
            }
        }
    }
}

@Composable
private fun Message(
    icon: ImageVector,
    title: String,
    text: String?,
    modifier: Modifier = Modifier,
    details: String? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(96.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(24.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        if (text != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (details != null) {
            Spacer(Modifier.height(16.dp))
            Text(
                details,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        if (action != null) {
            Spacer(Modifier.height(24.dp))
            action()
        }
    }
}

@Preview
@Composable
private fun AccountProjectsFailedPreview() {
    CloudsplitTheme(dynamicColor = false) {
        AccountProjectsContent(
            account = AccountInfo(NextcloudAccount("kai@cloud.example.com", "https://cloud.example.com"), "kai"),
            state = AccountProjectsUiState(
                loading = false,
                loadError = CospendException(CospendException.Kind.AccountUnavailable, "Token mismatch"),
            ),
            snackbarHostState = remember { SnackbarHostState() },
            onBack = {}, onRefresh = {}, onJoin = {}, onJoinAll = {}, onOpenProject = {}, onLogOut = {},
        )
    }
}

@Preview
@Composable
private fun AccountProjectsPreview() {
    CloudsplitTheme(dynamicColor = false) {
        AccountProjectsContent(
            account = AccountInfo(NextcloudAccount("kai@cloud.example.com", "https://cloud.example.com"), "kai"),
            state = AccountProjectsUiState(
                loading = false,
                projects = listOf(
                    DiscoveredProject("trip", "Holiday in Italy", 4, archived = false, joinedProjectId = 1),
                    DiscoveredProject("flat", "Flat", 3, archived = false, joinedProjectId = null),
                    DiscoveredProject("old", "Old flat", 2, archived = true, joinedProjectId = null),
                ),
                joining = setOf("flat"),
            ),
            snackbarHostState = remember { SnackbarHostState() },
            onBack = {}, onRefresh = {}, onJoin = {}, onJoinAll = {}, onOpenProject = {}, onLogOut = {},
        )
    }
}
