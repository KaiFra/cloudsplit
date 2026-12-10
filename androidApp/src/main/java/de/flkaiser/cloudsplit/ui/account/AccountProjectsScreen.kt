package de.flkaiser.cloudsplit.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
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
import de.flkaiser.cloudsplit.data.DiscoveredProject
import de.flkaiser.cloudsplit.link.NextcloudAccount
import de.flkaiser.cloudsplit.nextcloud.AccountInfo
import de.flkaiser.cloudsplit.nextcloud.AvatarSource
import de.flkaiser.cloudsplit.ui.common.Avatar
import de.flkaiser.cloudsplit.ui.common.appContainer
import de.flkaiser.cloudsplit.ui.common.errorMessage
import de.flkaiser.cloudsplit.ui.theme.CloudsplitTheme

/** The Cospend projects of a Nextcloud app account, to join them without share links. */
@Composable
fun AccountProjectsScreen(accountName: String, onBack: () -> Unit, onOpenProject: (projectId: Long) -> Unit) {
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
        // Without an account the screen itself explains it.
        if (errorText != null && viewModel.account != null) {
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
) {
    Scaffold(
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
            account == null -> Message(
                Icons.Outlined.CloudOff,
                stringResource(R.string.account_unavailable_title),
                stringResource(R.string.error_account_unavailable),
                Modifier.padding(padding),
            )
            projects == null && state.loading -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                CircularProgressIndicator()
            }
            projects == null -> Message(
                Icons.Outlined.CloudOff,
                stringResource(R.string.account_projects_failed),
                text = null,
                modifier = Modifier.padding(padding),
                action = { Button(onClick = onRefresh) { Text(stringResource(R.string.action_retry)) } },
            )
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

@Composable
private fun Message(
    icon: ImageVector,
    title: String,
    text: String?,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        if (text != null) {
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        action?.invoke()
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
