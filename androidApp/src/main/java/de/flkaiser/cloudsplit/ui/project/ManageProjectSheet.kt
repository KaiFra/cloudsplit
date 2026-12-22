package de.flkaiser.cloudsplit.ui.project

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import de.flkaiser.cloudsplit.R
import de.flkaiser.cloudsplit.data.MemberBalance
import de.flkaiser.cloudsplit.data.ProjectDetails
import de.flkaiser.cloudsplit.ui.common.Avatar

private enum class ManageStep { Menu, Rename, Archive, Delete }

/**
 * Rename, archive and delete a project. Admins do so for everyone; others can only archive it on
 * this device.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageProjectSheet(
    project: ProjectDetails,
    onRename: (String) -> Unit,
    onSetArchived: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var step by rememberSaveable { mutableStateOf(ManageStep.Menu) }
    when (step) {
        ManageStep.Menu -> ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(Modifier.padding(bottom = 24.dp)) {
                Text(project.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp))
                Text(
                    stringResource(if (project.canAdminister) R.string.manage_project_admin else R.string.manage_project_not_admin),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
                )
                if (project.canAdminister) {
                    Action(Icons.Outlined.Edit, stringResource(R.string.action_rename)) { step = ManageStep.Rename }
                }
                if (project.canChangeArchived) {
                    if (project.archived) {
                        Action(Icons.Outlined.Unarchive, stringResource(R.string.action_unarchive)) {
                            onSetArchived(false)
                            onDismiss()
                        }
                    } else {
                        Action(Icons.Outlined.Archive, stringResource(R.string.action_archive)) { step = ManageStep.Archive }
                    }
                }
                if (project.canAdminister) {
                    Action(
                        Icons.Outlined.DeleteForever,
                        stringResource(R.string.action_delete_project),
                        MaterialTheme.colorScheme.error,
                    ) { step = ManageStep.Delete }
                }
            }
        }
        ManageStep.Rename -> RenameDialog(project.name, onRename = { onRename(it); onDismiss() }, onDismiss = onDismiss)
        ManageStep.Archive -> ConfirmDialog(
            icon = Icons.Outlined.Archive,
            title = stringResource(R.string.archive_title),
            text = stringResource(if (project.canAdminister) R.string.archive_text else R.string.archive_text_here),
            action = stringResource(R.string.action_archive),
            onConfirm = { onSetArchived(true); onDismiss() },
            onDismiss = onDismiss,
        )
        ManageStep.Delete -> ConfirmDialog(
            icon = Icons.Outlined.DeleteForever,
            title = stringResource(R.string.delete_project_title, project.name),
            text = stringResource(R.string.delete_project_text),
            action = stringResource(R.string.action_delete_forever),
            actionColor = MaterialTheme.colorScheme.error,
            onConfirm = { onDelete(); onDismiss() },
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun Action(icon: ImageVector, text: String, color: Color = MaterialTheme.colorScheme.onSurface, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = { Icon(icon, contentDescription = null, tint = color) },
        headlineContent = { Text(text, color = color) },
    )
}

@Composable
private fun ConfirmDialog(
    icon: ImageVector,
    title: String,
    text: String,
    action: String,
    actionColor: Color = Color.Unspecified,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(icon, contentDescription = null) },
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(action, color = actionColor) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun RenameDialog(currentName: String, onRename: (String) -> Unit, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rename_project_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.create_project_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && name.trim() != currentName,
                onClick = { onRename(name.trim()) },
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Asks which member the user is. */
@Composable
fun OwnMemberDialog(members: List<MemberBalance>, ownMemberId: Long?, onChoose: (Long) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.own_member_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                members.sortedBy { it.name.lowercase() }.forEach { member ->
                    val selected = member.memberId == ownMemberId
                    ListItem(
                        modifier = Modifier.selectable(selected, role = Role.RadioButton, onClick = { onChoose(member.memberId) }),
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        leadingContent = { Avatar(member.name, member.color, userId = member.userId, size = 32.dp) },
                        headlineContent = { Text(member.name) },
                        trailingContent = { RadioButton(selected = selected, onClick = null) },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
