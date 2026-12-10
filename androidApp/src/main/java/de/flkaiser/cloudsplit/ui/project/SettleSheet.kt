package de.flkaiser.cloudsplit.ui.project

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.Done
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.flkaiser.cloudsplit.R
import de.flkaiser.cloudsplit.data.ProjectBalances
import de.flkaiser.cloudsplit.domain.Settlement
import de.flkaiser.cloudsplit.domain.Transfer
import de.flkaiser.cloudsplit.ui.common.Avatar
import de.flkaiser.cloudsplit.ui.common.Format

/**
 * Who pays whom to settle the project: either the fewest payments, or all payments through one
 * member (a treasurer). The payments themselves happen outside the app; they can be recorded as
 * reimbursement bills afterwards.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettleSheet(
    projectName: String,
    balances: ProjectBalances,
    currency: String,
    canRecord: Boolean,
    onRecord: (List<Transfer>) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    /** Null for the optimal plan. */
    var centerId by rememberSaveable { mutableStateOf<Long?>(null) }
    var confirmRecord by rememberSaveable { mutableStateOf(false) }

    val membersById = balances.members.associateBy { it.memberId }
    val balanceMap = balances.members.associate { it.memberId to it.balanceCents }
    val transfers = centerId?.let { Settlement.centeredOn(it, balanceMap) } ?: balances.settlement
    val name = { id: Long -> membersById[id]?.name.orEmpty() }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
        ) {
            Text(
                stringResource(R.string.settle_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Text(
                stringResource(R.string.settle_mode_label),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp),
            )
            FlowRow(
                Modifier.padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = centerId == null,
                    onClick = { centerId = null },
                    label = { Text(stringResource(R.string.settle_mode_optimal)) },
                )
                balances.members.filter { it.activated }.forEach { member ->
                    FilterChip(
                        selected = centerId == member.memberId,
                        onClick = { centerId = member.memberId },
                        label = { Text(stringResource(R.string.settle_mode_via, member.name)) },
                        leadingIcon = { Avatar(member.name, member.color, userId = member.userId, size = 24.dp) },
                    )
                }
            }
            Text(
                stringResource(if (centerId == null) R.string.settle_mode_optimal_hint else R.string.settle_mode_via_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp),
            )

            if (transfers.isEmpty()) {
                ListItem(
                    modifier = Modifier.padding(top = 8.dp, start = 8.dp),
                    leadingContent = {
                        Icon(Icons.Outlined.TaskAlt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    },
                    headlineContent = { Text(stringResource(R.string.settlement_done)) },
                )
                return@Column
            }

            Column(Modifier.padding(top = 8.dp, start = 8.dp, end = 8.dp)) {
                transfers.forEach { transfer ->
                    val from = membersById[transfer.fromMemberId]
                    val to = membersById[transfer.toMemberId]
                    ListItem(
                        leadingContent = { Avatar(from?.name.orEmpty(), from?.color, userId = from?.userId) },
                        headlineContent = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(from?.name.orEmpty())
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = stringResource(R.string.settlement_pays),
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(to?.name.orEmpty())
                            }
                        },
                        trailingContent = {
                            Text(Format.cents(transfer.amountCents, currency), style = MaterialTheme.typography.titleMedium)
                        },
                    )
                }
            }

            val shareTitle = stringResource(R.string.settle_share_title, projectName)
            val shareLines = transfers.map {
                stringResource(R.string.settle_share_line, name(it.fromMemberId), name(it.toMemberId), Format.cents(it.amountCents, currency))
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        val text = shareTitle + "\n" + shareLines.joinToString("\n") { "• $it" }
                        val send = Intent(Intent.ACTION_SEND)
                            .setType("text/plain")
                            .putExtra(Intent.EXTRA_SUBJECT, shareTitle)
                            .putExtra(Intent.EXTRA_TEXT, text)
                        context.startActivity(Intent.createChooser(send, shareTitle))
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Outlined.Share, contentDescription = null, Modifier.size(18.dp))
                    Text(stringResource(R.string.action_share), Modifier.padding(start = 8.dp))
                }
                if (canRecord) {
                    Button(onClick = { confirmRecord = true }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.Done, contentDescription = null, Modifier.size(18.dp))
                        Text(stringResource(R.string.settle_record), Modifier.padding(start = 8.dp))
                    }
                }
            }

            if (confirmRecord) {
                AlertDialog(
                    onDismissRequest = { confirmRecord = false },
                    title = { Text(stringResource(R.string.settle_record_title)) },
                    text = {
                        Text(pluralStringResource(R.plurals.settle_record_text, transfers.size, transfers.size))
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            confirmRecord = false
                            onRecord(transfers)
                            onDismiss()
                        }) { Text(stringResource(R.string.settle_record)) }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmRecord = false }) { Text(stringResource(R.string.action_cancel)) }
                    },
                )
            }
        }
    }
}
