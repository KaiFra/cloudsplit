package de.flkaiser.cloudsplit.ui.project

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.flkaiser.cloudsplit.R
import de.flkaiser.cloudsplit.data.TrashedBill
import de.flkaiser.cloudsplit.nextcloud.AvatarSource
import de.flkaiser.cloudsplit.ui.common.Avatar
import de.flkaiser.cloudsplit.ui.common.Format
import de.flkaiser.cloudsplit.ui.common.LocalAvatarSource
import de.flkaiser.cloudsplit.ui.common.appContainer
import de.flkaiser.cloudsplit.ui.common.errorMessage

/** Bills deleted in the project, to restore them or delete them for good. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(projectId: Long, onBack: () -> Unit) {
    val container = appContainer()
    val viewModel = viewModel(key = "trash-$projectId") { TrashViewModel(projectId, container.repository) }
    val project by viewModel.project.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val canEdit = project?.canEdit == true
    val currency = project?.currencyName.orEmpty()

    val snackbarHostState = remember { SnackbarHostState() }
    var failure by remember { mutableStateOf<Throwable?>(null) }
    var restored by remember { mutableIntStateOf(0) }
    var confirmDelete by remember { mutableStateOf<TrashedBill?>(null) }
    var confirmEmpty by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                TrashEvent.Restored -> restored++
                is TrashEvent.Failed -> failure = event.error
            }
        }
    }
    val restoredText = stringResource(R.string.bill_restored)
    LaunchedEffect(restored) { if (restored > 0) snackbarHostState.showSnackbar(restoredText) }
    val failureText = failure?.let { errorMessage(it) }
    LaunchedEffect(failure) {
        if (failureText != null) {
            snackbarHostState.showSnackbar(failureText, withDismissAction = true)
            failure = null
        }
    }

    val bills = state.bills
    // Only bills on the server can be deleted for good; the others are restored or uploaded first.
    val serverBills = bills.orEmpty().count { !it.pending }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.trash_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (canEdit && serverBills > 0) {
                        IconButton(onClick = { confirmEmpty = true }, enabled = !state.loading) {
                            Icon(Icons.Outlined.DeleteSweep, stringResource(R.string.action_empty_trash))
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        CompositionLocalProvider(LocalAvatarSource provides project?.let { AvatarSource(it.serverUrl, it.accountName) }) {
            PullToRefreshBox(
                isRefreshing = state.loading,
                onRefresh = { viewModel.load(syncFirst = true) },
                modifier = Modifier.fillMaxSize().padding(padding),
            ) {
                val loadError = state.loadError
                when {
                    bills == null && loadError != null -> LoadError(errorMessage(loadError), onRetry = { viewModel.load() })
                    bills == null -> Unit
                    bills.isEmpty() -> EmptyState(Icons.Outlined.RestoreFromTrash, stringResource(R.string.trash_empty))
                    else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                        item {
                            Text(
                                stringResource(R.string.trash_info),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            )
                        }
                        items(bills, key = { (if (it.pending) "local-" else "remote-") + (it.localId ?: it.remoteId) }) { bill ->
                            TrashedBillRow(
                                bill = bill,
                                currency = currency,
                                enabled = !state.loading,
                                onRestore = if (canEdit) ({ viewModel.restore(bill) }) else null,
                                onDelete = if (canEdit && !bill.pending) ({ confirmDelete = bill }) else null,
                            )
                        }
                    }
                }
            }
        }
    }

    confirmDelete?.let { bill ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            icon = { Icon(Icons.Outlined.DeleteForever, contentDescription = null) },
            title = { Text(stringResource(R.string.delete_forever_title)) },
            text = { Text(stringResource(R.string.delete_forever_text, bill.what)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = null; viewModel.deleteForever(bill) }) {
                    Text(stringResource(R.string.action_delete_forever))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    if (confirmEmpty) {
        AlertDialog(
            onDismissRequest = { confirmEmpty = false },
            icon = { Icon(Icons.Outlined.DeleteSweep, contentDescription = null) },
            title = { Text(stringResource(R.string.empty_trash_title)) },
            text = { Text(pluralStringResource(R.plurals.empty_trash_text, serverBills, serverBills)) },
            confirmButton = {
                TextButton(onClick = { confirmEmpty = false; viewModel.emptyTrash() }) {
                    Text(stringResource(R.string.action_empty_trash))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmEmpty = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun TrashedBillRow(
    bill: TrashedBill,
    currency: String,
    enabled: Boolean,
    onRestore: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    val payerName = bill.payerName.ifEmpty { stringResource(R.string.trash_unknown_payer) }
    ListItem(
        leadingContent = { Avatar(payerName, bill.payerColor, userId = bill.payerUserId) },
        overlineContent = if (bill.pending) {
            { Text(stringResource(R.string.trash_pending)) }
        } else null,
        headlineContent = {
            Text(
                listOfNotNull(bill.categoryIcon?.takeIf { it.isNotBlank() }, bill.what).joinToString(" "),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Text(
                stringResource(R.string.bill_paid_by, payerName, Format.date(bill.timestamp)) + " · " +
                    Format.money(bill.amount, currency),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (bill.pending && onRestore == null) {
                    Icon(
                        Icons.Outlined.CloudOff,
                        stringResource(R.string.bill_not_synced),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (onRestore != null) {
                    IconButton(onClick = onRestore, enabled = enabled) {
                        Icon(Icons.Outlined.RestoreFromTrash, stringResource(R.string.action_restore))
                    }
                }
                if (onDelete != null) {
                    IconButton(onClick = onDelete, enabled = enabled) {
                        Icon(Icons.Outlined.DeleteForever, stringResource(R.string.action_delete_forever))
                    }
                }
            }
        },
    )
}

@Composable
private fun LoadError(text: String, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(top = 96.dp, start = 32.dp, end = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(Icons.Outlined.CloudOff, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
    }
}
