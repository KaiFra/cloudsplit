package de.flkaiser.cloudsplit.ui.bill

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.flkaiser.cloudsplit.R
import de.flkaiser.cloudsplit.data.BillEditorData
import de.flkaiser.cloudsplit.data.DeletedBill
import de.flkaiser.cloudsplit.nextcloud.AvatarSource
import de.flkaiser.cloudsplit.data.REIMBURSEMENT_CATEGORY_ID
import de.flkaiser.cloudsplit.data.REIMBURSEMENT_ICON
import de.flkaiser.cloudsplit.ui.common.Avatar
import de.flkaiser.cloudsplit.ui.common.Format
import de.flkaiser.cloudsplit.ui.common.appContainer
import de.flkaiser.cloudsplit.ui.extras.Extra
import de.flkaiser.cloudsplit.ui.extras.ExtrasSheet
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditBillScreen(projectId: Long, billId: Long?, onClose: (deleted: DeletedBill?) -> Unit) {
    val container = appContainer()
    val extras by container.extrasSettings.shown.collectAsStateWithLifecycle()
    val viewModel = viewModel(key = "bill-$projectId-$billId") {
        EditBillViewModel(
            projectId, billId, container.repository, container.appScope, preferOwnPayer = Extra.OwnBalance in extras,
        )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.done) { if (state.done) onClose(state.deleted) }

    // No confirmation: the project screen offers to undo the deletion.
    EditBillContent(
        state = state,
        onClose = { onClose(null) },
        onDelete = viewModel::delete,
        onSave = viewModel::save,
        onChange = viewModel::update,
        onToggleOwer = viewModel::toggleOwer,
        onToggleAll = viewModel::toggleAllOwers,
        shownExtras = extras,
        onExtraChange = container.extrasSettings::setShown,
    )
}

/** The bill editor without its view model, also used for the README screenshots. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditBillContent(
    state: EditBillUiState,
    onClose: () -> Unit,
    onDelete: () -> Unit,
    onSave: () -> Unit,
    onChange: ((BillForm) -> BillForm) -> Unit,
    onToggleOwer: (Long) -> Unit,
    onToggleAll: () -> Unit,
    shownExtras: Set<Extra> = emptySet(),
    onExtraChange: (Extra, Boolean) -> Unit = { _, _ -> },
) {
    var choosingFields by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (state.isNew) R.string.bill_new_title else R.string.bill_edit_title)) },
                navigationIcon = {
                    IconButton(onClick = onClose) { Icon(Icons.Filled.Close, stringResource(R.string.action_close)) }
                },
                actions = {
                    if (!state.isNew) {
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Outlined.Delete, stringResource(R.string.action_delete))
                        }
                    }
                    TextButton(onClick = onSave, enabled = state.data != null) {
                        Text(stringResource(R.string.action_save))
                    }
                },
            )
        },
    ) { padding ->
        val data = state.data ?: return@Scaffold
        BillFormContent(
            state = state,
            data = data,
            onChange = onChange,
            onToggleOwer = onToggleOwer,
            onToggleAll = onToggleAll,
            onSave = onSave,
            shownFields = state.visibleFields(shownExtras),
            onChooseFields = { choosingFields = true },
            modifier = Modifier.padding(padding),
        )
    }
    if (choosingFields) {
        ExtrasSheet(
            title = R.string.bill_fields_title,
            // A project without payment modes has nothing to choose there.
            extras = Extra.BILL_FIELDS.filter { it != Extra.BillPaymentMode || state.data?.paymentModes?.isNotEmpty() == true },
            shown = shownExtras,
            onShownChange = onExtraChange,
            onDismiss = { choosingFields = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BillFormContent(
    state: EditBillUiState,
    data: BillEditorData,
    onChange: ((BillForm) -> BillForm) -> Unit,
    onToggleOwer: (Long) -> Unit,
    onToggleAll: () -> Unit,
    onSave: () -> Unit,
    shownFields: Set<Extra>,
    onChooseFields: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val form = state.form
    val today = remember { LocalDate.now() }
    val avatarSource = remember(data.serverUrl, data.accountName) { AvatarSource(data.serverUrl, data.accountName) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (state.isNew) focus.requestFocus() }

    Column(
        modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        OutlinedTextField(
            value = form.what,
            onValueChange = { value -> onChange { it.copy(what = value) } },
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            label = { Text(stringResource(R.string.bill_what_label)) },
            isError = state.showErrors && state.whatMissing,
            supportingText = if (state.showErrors && state.whatMissing) {
                { Text(stringResource(R.string.bill_what_required)) }
            } else null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
        )
        AmountField(
            value = form.amount,
            onValueChange = { value -> onChange { it.copy(amount = value) } },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.bill_amount_label)) },
            trailingIcon = if (state.currencies.isNotEmpty()) {
                {
                    CurrencyPicker(data.currencyName, state.currencies, state.foreignCurrency) { currency ->
                        onChange { it.copy(currency = currency?.name) }
                    }
                }
            } else null,
            // An empty amount with own amounts is their sum, shown as a hint.
            placeholder = if (state.amountFromOwn && state.typedAmount != null && state.typedAmount > 0) {
                { Text(formatAmount(state.typedAmount)) }
            } else null,
            suffix = data.currencyName.takeIf { it.isNotBlank() && state.currencies.isEmpty() }?.let { { Text(it) } },
            isError = state.showErrors && (state.amountInvalid || state.ownExceedTotal),
            supportingText = amountSupportingText(state, data.currencyName),
            textStyle = MaterialTheme.typography.titleLarge,
        )

        SectionTitle(stringResource(R.string.bill_payer_title))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            state.members.forEach { member ->
                FilterChip(
                    selected = member.id == form.payerId,
                    onClick = { onChange { it.copy(payerId = member.id) } },
                    label = { Text(member.name) },
                    leadingIcon = { Avatar(member.name, member.color, userId = member.userId, source = avatarSource, size = 24.dp) },
                )
            }
        }

        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle(stringResource(R.string.bill_owers_title), Modifier.weight(1f))
                val everyone = state.members.all { it.id in form.owerIds }
                TextButton(onClick = onToggleAll) {
                    Text(stringResource(if (everyone) R.string.bill_owers_none else R.string.bill_owers_all))
                }
            }
            SplitModeRow(form.ownAmountsOn) { on -> onChange { it.copy(ownAmountsOn = on) } }
            if (form.ownAmountsOn) {
                Text(
                    if (state.rest > 0.0) {
                        stringResource(R.string.bill_own_rest, Format.money(state.rest, state.typedCurrencyName))
                    } else {
                        stringResource(R.string.bill_own_hint)
                    },
                    modifier = Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (state.showErrors && state.owersMissing) {
                Text(
                    stringResource(if (form.ownAmountsOn) R.string.bill_own_rest_owers_required else R.string.bill_owers_required),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            state.members.forEach { member ->
                val selected = member.id in form.owerIds
                val share = state.shares[member.id]
                ListItem(
                    modifier = Modifier.clickable { onToggleOwer(member.id) },
                    leadingContent = { Avatar(member.name, member.color, userId = member.userId, source = avatarSource, size = 32.dp) },
                    headlineContent = { Text(member.name) },
                    // With own amounts the field takes the room, so the total share moves below the name.
                    supportingContent = if (form.ownAmountsOn && share != null) {
                        { Text(stringResource(R.string.bill_own_share, Format.money(share, data.currencyName))) }
                    } else null,
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (form.ownAmountsOn) {
                                OwnAmountField(
                                    value = form.ownAmounts[member.id].orEmpty(),
                                    isError = member.id in state.ownInvalid,
                                    currencyName = state.typedCurrencyName,
                                    onValueChange = { value ->
                                        onChange { it.copy(ownAmounts = it.ownAmounts + (member.id to value)) }
                                    },
                                )
                            } else if (share != null) {
                                Text(
                                    Format.money(share, data.currencyName),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Checkbox(checked = selected, onCheckedChange = { onToggleOwer(member.id) })
                        }
                    },
                )
            }
        }

        DateField(form.timestamp) { timestamp -> onChange { it.copy(timestamp = timestamp) } }
        if (Extra.BillCategory in shownFields) {
            CategoryField(data, form.categoryId) { id -> onChange { it.copy(categoryId = id) } }
        }
        if (Extra.BillPaymentMode in shownFields && data.paymentModes.isNotEmpty()) {
            PaymentModeField(data, form.paymentModeId) { id -> onChange { it.copy(paymentModeId = id) } }
        }
        if (Extra.BillRepeat in shownFields) {
            RepeatSection(form.repeat, form.timestamp, today) { repeat -> onChange { it.copy(repeat = repeat) } }
        }
        if (Extra.BillComment in shownFields) {
            OutlinedTextField(
                value = form.comment,
                onValueChange = { value -> onChange { it.copy(comment = value) } },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.bill_comment_label)) },
                minLines = 2,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
        }
        TextButton(onClick = onChooseFields) {
            Icon(Icons.Outlined.Tune, contentDescription = null, Modifier.size(18.dp))
            Text(stringResource(R.string.action_choose_fields), Modifier.padding(start = 8.dp))
        }
        Button(onClick = onSave, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.action_save))
        }
    }
}

/** Read-only field that opens a date picker. Keeps the bill's time of day. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateField(timestamp: Long, onChange: (Long) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    Box {
        OutlinedTextField(
            value = Format.date(timestamp),
            onValueChange = {},
            readOnly = true,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.bill_date_label)) },
            trailingIcon = { Icon(Icons.Outlined.CalendarMonth, stringResource(R.string.bill_pick_date)) },
        )
        // The text field swallows clicks, so catch them on top of it.
        Box(Modifier.matchParentSize().clickable { picking = true })
    }
    if (picking) {
        val current = Instant.ofEpochSecond(timestamp).atZone(zone)
        val pickerState = rememberDatePickerState(
            // The picker works in UTC midnights.
            initialSelectedDateMillis = current.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        onChange(date.atTime(current.toLocalTime()).atZone(zone).toEpochSecond())
                    }
                    picking = false
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { picking = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        ) {
            DatePicker(pickerState)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryField(data: BillEditorData, categoryId: Long?, onChange: (Long?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val reimbursement = stringResource(R.string.category_reimbursement)
    val options = listOf(null to stringResource(R.string.bill_category_none)) +
        data.categories.map { it.id to listOfNotNull(it.icon?.takeIf(String::isNotBlank), it.name).joinToString(" ") } +
        (REIMBURSEMENT_CATEGORY_ID to "$REIMBURSEMENT_ICON $reimbursement")
    val selected = options.firstOrNull { it.first == categoryId } ?: (categoryId to categoryId.toString())

    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = selected.second,
            onValueChange = {},
            readOnly = true,
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
            label = { Text(stringResource(R.string.bill_category_label)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            supportingText = if (categoryId == REIMBURSEMENT_CATEGORY_ID) {
                { Text(stringResource(R.string.bill_reimbursement_hint)) }
            } else null,
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (id, name) ->
                DropdownMenuItem(text = { Text(name) }, onClick = { onChange(id); expanded = false })
            }
        }
    }
}

/** Equal split, or own amounts per member on top of an equally split rest. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SplitModeRow(ownAmountsOn: Boolean, onChange: (Boolean) -> Unit) {
    val labels = listOf(R.string.bill_split_equal, R.string.bill_split_own)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        labels.forEachIndexed { index, label ->
            SegmentedButton(
                selected = ownAmountsOn == (index == 1),
                onClick = { onChange(index == 1) },
                shape = SegmentedButtonDefaults.itemShape(index, labels.size),
            ) { Text(stringResource(label)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PaymentModeField(data: BillEditorData, paymentModeId: Long?, onChange: (Long?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val options = listOf(null to stringResource(R.string.bill_payment_mode_none)) +
        data.paymentModes.map { it.id to listOfNotNull(it.icon?.takeIf(String::isNotBlank), it.name).joinToString(" ") }
    val selected = options.firstOrNull { it.first == paymentModeId } ?: options.first()

    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = selected.second,
            onValueChange = {},
            readOnly = true,
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
            label = { Text(stringResource(R.string.bill_payment_mode_label)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (id, name) ->
                DropdownMenuItem(text = { Text(name) }, onClick = { onChange(id); expanded = false })
            }
        }
    }
}

/** An error, or what gets saved when it differs from what's typed: "= 38,64 € · 1 USD = 0,92 €". */
private fun amountSupportingText(state: EditBillUiState, currencyName: String): (@Composable () -> Unit)? {
    if (state.showErrors && state.amountInvalid) return { Text(stringResource(R.string.bill_amount_invalid)) }
    if (state.ownExceedTotal) {
        return { Text(stringResource(R.string.bill_own_exceed_total, Format.money(-state.rest, state.typedCurrencyName))) }
    }
    val foreign = state.foreignCurrency
    val result = state.amountResult
    if (result == null && foreign == null) {
        return if (state.amountFromOwn) { { Text(stringResource(R.string.bill_amount_from_own)) } } else null
    }
    return {
        val parts = listOfNotNull(
            stringResource(R.string.bill_amount_from_own).takeIf { state.amountFromOwn },
            result?.let { stringResource(R.string.bill_amount_result, Format.money(it, currencyName)) },
            foreign?.let { exchangeRateText(it, currencyName) },
        )
        Text(parts.joinToString(" · "))
    }
}

@Composable
private fun OwnAmountField(value: String, isError: Boolean, currencyName: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.width(120.dp),
        placeholder = { Text(formatAmount(0.0)) },
        suffix = currencyName.takeIf { it.isNotBlank() }?.let { { Text(it) } },
        isError = isError,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
    )
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
}
