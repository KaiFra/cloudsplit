package de.flkaiser.cloudsplit.ui.members

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PersonRemove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.background
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.flkaiser.cloudsplit.R
import de.flkaiser.cloudsplit.api.CospendException
import de.flkaiser.cloudsplit.data.MemberDraft
import de.flkaiser.cloudsplit.data.MemberOption
import de.flkaiser.cloudsplit.data.NextcloudUser
import de.flkaiser.cloudsplit.nextcloud.AvatarSource
import de.flkaiser.cloudsplit.ui.common.Avatar
import de.flkaiser.cloudsplit.ui.common.LocalAvatarSource
import de.flkaiser.cloudsplit.ui.common.appContainer
import de.flkaiser.cloudsplit.ui.common.errorDetails
import de.flkaiser.cloudsplit.ui.common.errorMessage
import de.flkaiser.cloudsplit.ui.common.parseColor

/** Colors offered for members, like Cospend's palette. */
private val MEMBER_COLORS = listOf(
    "#e53935", "#d81b60", "#8e24aa", "#5e35b1", "#3949ab", "#1e88e5", "#039be5", "#00897b",
    "#43a047", "#7cb342", "#fdd835", "#fb8c00", "#f4511e", "#6d4c41", "#757575", "#546e7a",
)

/** Members of a project: maintainers can add, change and remove them, everyone else can look. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MembersScreen(projectId: Long, onBack: () -> Unit) {
    val container = appContainer()
    val viewModel = viewModel(key = "members-$projectId") {
        MembersViewModel(projectId, container.repository) { container.nextcloudAccounts.get(it)?.userId }
    }
    val project by viewModel.project.collectAsStateWithLifecycle()
    val members by viewModel.members.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val userSuggestions by viewModel.userSuggestions.collectAsStateWithLifecycle()
    val avatarSource = project?.let { AvatarSource(it.serverUrl, it.accountName) }
    val canManage = project?.canManageMembers == true

    val snackbarHostState = remember { SnackbarHostState() }
    var failure by remember { mutableStateOf<Throwable?>(null) }
    LaunchedEffect(viewModel) { viewModel.errors.collect { failure = it } }
    // A rejected member change isn't kept on the device like a bill, so it gets its own message.
    val failureText = failure?.let { error ->
        if ((error as? CospendException)?.kind == CospendException.Kind.Rejected) {
            stringResource(R.string.member_change_rejected) + (errorDetails(error)?.let { "\n($it)" } ?: "")
        } else {
            errorMessage(error)
        }
    }
    LaunchedEffect(failure) {
        if (failureText != null) {
            snackbarHostState.showSnackbar(failureText, withDismissAction = true)
            failure = null
        }
    }

    // Member being edited: null for none, id -1 for a new one.
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var confirmRemove by remember { mutableStateOf<MemberOption?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.members_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (canManage) {
                ExtendedFloatingActionButton(
                    onClick = { if (!busy) editingId = NEW_MEMBER },
                    icon = { Icon(Icons.Outlined.PersonAdd, contentDescription = null) },
                    text = { Text(stringResource(R.string.action_add_member)) },
                )
            }
        },
    ) { padding ->
        CompositionLocalProvider(LocalAvatarSource provides avatarSource) {
            PullToRefreshBox(
                isRefreshing = busy,
                onRefresh = viewModel::refresh,
                modifier = Modifier.fillMaxSize().padding(padding),
            ) {
                val list = members.orEmpty()
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 88.dp)) {
                    item {
                        Text(
                            stringResource(if (canManage) R.string.members_info else R.string.members_info_read_only),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                    items(list, key = { it.id }) { member ->
                        MemberRow(member, onClick = if (canManage) ({ if (!busy) editingId = member.id }) else null)
                    }
                    if (members != null && list.isEmpty()) {
                        item {
                            Column(
                                Modifier.fillMaxWidth().padding(top = 64.dp, start = 32.dp, end = 32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                Icon(Icons.Outlined.Groups, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
                                Text(stringResource(R.string.members_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    editingId?.let { id ->
        val member = members.orEmpty().firstOrNull { it.id == id }
        if (id != NEW_MEMBER && member == null) return@let
        val others = members.orEmpty().filter { it.id != id }
        CompositionLocalProvider(LocalAvatarSource provides avatarSource) {
            MemberDialog(
                member = member,
                takenNames = others.map { it.name.trim().lowercase() }.toSet(),
                // Only projects of a Nextcloud account can look up users.
                canLinkUsers = project?.accountName != null,
                userSuggestions = userSuggestions.filter { user -> others.none { it.userId == user.id } },
                onSearchUsers = viewModel::searchUsers,
                onSave = { draft ->
                    editingId = null
                    viewModel.searchUsers("")
                    if (member == null) viewModel.add(draft) else viewModel.edit(member.id, draft)
                },
                onRemove = member?.let { { editingId = null; confirmRemove = it } },
                onDismiss = { editingId = null; viewModel.searchUsers("") },
            )
        }
    }

    confirmRemove?.let { member ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            icon = { Icon(Icons.Outlined.PersonRemove, contentDescription = null) },
            title = { Text(stringResource(R.string.remove_member_title, member.name)) },
            text = { Text(stringResource(R.string.remove_member_text)) },
            confirmButton = {
                TextButton(onClick = { confirmRemove = null; viewModel.remove(member.id) }) {
                    Text(stringResource(R.string.action_remove))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRemove = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

private const val NEW_MEMBER = -1L

@Composable
private fun MemberRow(member: MemberOption, onClick: (() -> Unit)?) {
    val details = buildList {
        add(stringResource(R.string.member_weight, formatWeight(member.weight)))
        if (!member.activated) add(stringResource(R.string.member_state_deactivated))
        member.userId?.let { add(stringResource(R.string.member_linked_user, it)) }
    }.joinToString(" · ")
    ListItem(
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
        leadingContent = { Avatar(member.name, member.color, userId = member.userId) },
        headlineContent = {
            Text(
                member.name,
                color = if (member.activated) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        supportingContent = { Text(details) },
    )
}

private fun formatWeight(weight: Double): String =
    if (weight == Math.floor(weight)) weight.toLong().toString() else weight.toString()

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemberDialog(
    member: MemberOption?,
    takenNames: Set<String>,
    canLinkUsers: Boolean,
    userSuggestions: List<NextcloudUser>,
    onSearchUsers: (String) -> Unit,
    onSave: (MemberDraft) -> Unit,
    onRemove: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(member?.name.orEmpty()) }
    var weight by rememberSaveable { mutableStateOf(member?.let { formatWeight(it.weight) } ?: "1") }
    var activated by rememberSaveable { mutableStateOf(member?.activated ?: true) }
    var color by rememberSaveable { mutableStateOf(member?.color) }
    // Nextcloud user the member is linked with, null for none.
    var linkedUser by rememberSaveable { mutableStateOf(member?.userId) }

    LaunchedEffect(name, linkedUser) { if (canLinkUsers && linkedUser == null) onSearchUsers(name) }

    val weightValue = weight.replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 }
    val nameTaken = name.trim().lowercase() in takenNames
    val valid = name.isNotBlank() && !nameTaken && weightValue != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (member == null) R.string.add_member_title else R.string.edit_member_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.member_name_label)) },
                    singleLine = true,
                    isError = nameTaken,
                    supportingText = when {
                        nameTaken -> {
                            { Text(stringResource(R.string.member_name_taken)) }
                        }
                        canLinkUsers && linkedUser == null -> {
                            { Text(stringResource(R.string.member_name_help_users)) }
                        }
                        else -> null
                    },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    modifier = Modifier.fillMaxWidth(),
                )
                val linked = linkedUser
                if (linked != null) {
                    LinkedUserRow(linked, color, onUnlink = { linkedUser = null })
                } else if (canLinkUsers && name.isNotBlank()) {
                    userSuggestions.take(MAX_SUGGESTIONS).forEach { user ->
                        UserSuggestion(user, color) {
                            linkedUser = user.id
                            name = user.displayName
                        }
                    }
                }
                OutlinedTextField(
                    value = weight,
                    onValueChange = { weight = it },
                    label = { Text(stringResource(R.string.member_weight_label)) },
                    singleLine = true,
                    isError = weightValue == null,
                    supportingText = { Text(stringResource(R.string.member_weight_help)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.member_color_label), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MEMBER_COLORS.forEach { hex -> ColorDot(hex, selected = color.equals(hex, ignoreCase = true)) { color = hex } }
                }
                if (member != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.member_active_label))
                            Text(
                                stringResource(R.string.member_active_help),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = activated, onCheckedChange = { activated = it })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = valid,
                onClick = {
                    // null keeps the link as it is, "" removes it.
                    val userId = when (linkedUser) {
                        member?.userId -> null
                        null -> ""
                        else -> linkedUser
                    }
                    onSave(MemberDraft(name.trim(), weightValue ?: 1.0, activated, color, userId))
                },
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            Row {
                if (onRemove != null) {
                    TextButton(onClick = onRemove) { Text(stringResource(R.string.action_remove)) }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            }
        },
    )
}

private const val MAX_SUGGESTIONS = 5

/** The Nextcloud user a member is linked with, with a button to unlink it. */
@Composable
private fun LinkedUserRow(userId: String, color: String?, onUnlink: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Avatar(userId, color, userId = userId, size = 32.dp)
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.member_user_label), style = MaterialTheme.typography.labelMedium)
            Text(userId, style = MaterialTheme.typography.bodyMedium)
        }
        IconButton(onClick = onUnlink) {
            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.member_user_unlink))
        }
    }
}

/** A Nextcloud user matching the typed name; tapping it links the member with the user. */
@Composable
private fun UserSuggestion(user: NextcloudUser, color: String?, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Avatar(user.displayName, color, userId = user.id, size = 32.dp)
        Column(Modifier.weight(1f)) {
            Text(user.displayName, style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(R.string.member_user_suggestion, user.id),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ColorDot(hex: String, selected: Boolean, onClick: () -> Unit) {
    val color = parseColor(hex) ?: return
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(color)
            .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(Icons.Filled.Check, contentDescription = null, tint = if (color.luminance() > 0.5f) Color.Black else Color.White)
        }
    }
}
