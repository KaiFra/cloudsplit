package de.flkaiser.cloudsplit.ui.project

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.flkaiser.cloudsplit.R
import de.flkaiser.cloudsplit.data.BillFilter
import de.flkaiser.cloudsplit.data.BillItem
import de.flkaiser.cloudsplit.data.REIMBURSEMENT_CATEGORY_ID
import de.flkaiser.cloudsplit.ui.common.Avatar
import de.flkaiser.cloudsplit.ui.common.Format
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

private class FilterOption(val id: Long, val label: String, val leading: (@Composable () -> Unit)?)

/**
 * Search field and filter chips above the bill list. Payers, categories and payment modes are offered from the
 * project's bills; [onChange] with null closes the search.
 */
@Composable
internal fun BillFilterBar(
    bills: List<BillItem>,
    shown: List<BillItem>,
    filter: BillFilter,
    currency: String,
    onChange: (BillFilter?) -> Unit,
) {
    // Kept here so typing doesn't wait for the round trip through the view model.
    var query by rememberSaveable { mutableStateOf(filter.query) }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // Only a freshly opened search takes the focus, not one restored after rotating.
    LaunchedEffect(Unit) { if (filter.isEmpty) focusRequester.requestFocus() }

    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it; onChange(filter.copy(query = it)) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focusRequester),
            placeholder = { Text(stringResource(R.string.bills_search_hint)) },
            leadingIcon = {
                IconButton(onClick = { onChange(null) }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_close_search))
                }
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = ""; onChange(filter.copy(query = "")) }) {
                        Icon(Icons.Filled.Clear, stringResource(R.string.action_clear))
                    }
                }
            },
            singleLine = true,
            shape = MaterialTheme.shapes.extraLarge,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        )

        val payers = remember(bills) {
            bills.distinctBy { it.payerId }.sortedBy { it.payerName.lowercase() }
        }
        val reimbursement = stringResource(R.string.category_reimbursement)
        val noCategory = stringResource(R.string.bill_category_none)
        val categories = remember(bills, reimbursement, noCategory) {
            bills.distinctBy { it.categoryId }
                .map { bill ->
                    val label = when (bill.categoryId) {
                        null -> noCategory
                        REIMBURSEMENT_CATEGORY_ID -> reimbursement
                        else -> bill.categoryName.orEmpty()
                    }
                    val icon = bill.categoryIcon?.takeIf { it.isNotBlank() }
                    val leading: (@Composable () -> Unit)? = if (icon != null) ({ Text(icon) }) else null
                    FilterOption(bill.categoryId ?: BillFilter.NO_CATEGORY, label, leading)
                }
                // Named categories first, then reimbursements, then bills without category.
                .sortedWith(compareBy({ it.id == BillFilter.NO_CATEGORY }, { it.id == REIMBURSEMENT_CATEGORY_ID }, { it.label.lowercase() }))
        }

        val noPaymentMode = stringResource(R.string.bill_payment_mode_none)
        val paymentModes = remember(bills, noPaymentMode) {
            bills.distinctBy { it.paymentModeId }
                .map { bill ->
                    val icon = bill.paymentModeIcon?.takeIf { it.isNotBlank() }
                    val leading: (@Composable () -> Unit)? = if (icon != null) ({ Text(icon) }) else null
                    FilterOption(bill.paymentModeId ?: BillFilter.NO_PAYMENT_MODE, bill.paymentModeName ?: noPaymentMode, leading)
                }
                .sortedWith(compareBy({ it.id == BillFilter.NO_PAYMENT_MODE }, { it.label.lowercase() }))
        }
        val anyRepeating = remember(bills) { bills.any { it.repeats } }

        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MultiSelectChip(
                title = stringResource(R.string.filter_payer),
                options = payers.map { bill ->
                    FilterOption(bill.payerId, bill.payerName) {
                        Avatar(bill.payerName, bill.payerColor, userId = bill.payerUserId, size = 24.dp)
                    }
                },
                selected = filter.payerIds,
                onSelectedChange = { onChange(filter.copy(payerIds = it)) },
            )
            if (categories.size > 1) {
                MultiSelectChip(
                    title = stringResource(R.string.filter_category),
                    options = categories,
                    selected = filter.categoryIds,
                    onSelectedChange = { onChange(filter.copy(categoryIds = it)) },
                )
            }
            if (paymentModes.size > 1) {
                MultiSelectChip(
                    title = stringResource(R.string.filter_payment_mode),
                    options = paymentModes,
                    selected = filter.paymentModeIds,
                    onSelectedChange = { onChange(filter.copy(paymentModeIds = it)) },
                )
            }
            DateChip(filter, onChange = { from, until -> onChange(filter.copy(from = from, until = until)) })
            if (anyRepeating || filter.repeatingOnly) {
                FilterChip(
                    selected = filter.repeatingOnly,
                    onClick = { onChange(filter.copy(repeatingOnly = !filter.repeatingOnly)) },
                    label = { Text(stringResource(R.string.filter_repeating)) },
                    leadingIcon = { Icon(Icons.Outlined.Repeat, null, Modifier.size(FilterChipDefaults.IconSize)) },
                )
            }
        }

        if (!filter.isEmpty) {
            Text(
                pluralStringResource(
                    R.plurals.bills_found, shown.size, shown.size, Format.money(shown.sumOf { it.amount }, currency),
                ),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun MultiSelectChip(
    title: String,
    options: List<FilterOption>,
    selected: Set<Long>,
    onSelectedChange: (Set<Long>) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val chosen = options.filter { it.id in selected }
    val label = when {
        chosen.isEmpty() -> title
        chosen.size == 1 -> chosen.single().label
        else -> stringResource(R.string.filter_more, chosen.first().label, chosen.size - 1)
    }
    Box {
        FilterChip(
            selected = chosen.isNotEmpty(),
            onClick = { open = true },
            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null, Modifier.size(FilterChipDefaults.IconSize)) },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                val checked = option.id in selected
                DropdownMenuItem(
                    text = { Text(option.label) },
                    leadingIcon = option.leading,
                    trailingIcon = { Checkbox(checked = checked, onCheckedChange = null) },
                    onClick = { onSelectedChange(if (checked) selected - option.id else selected + option.id) },
                )
            }
            if (selected.isNotEmpty()) {
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_clear)) },
                    onClick = { onSelectedChange(emptySet()); open = false },
                )
            }
        }
    }
}

@Composable
private fun DateChip(filter: BillFilter, onChange: (from: Long?, until: Long?) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val from = filter.from
    val until = filter.until
    val label = when {
        from == null || until == null -> stringResource(R.string.filter_date)
        // until is exclusive: a second before it is the last day.
        Format.date(from) == Format.date(until - 1) -> Format.date(from)
        else -> "${Format.date(from)} - ${Format.date(until - 1)}"
    }
    FilterChip(
        selected = from != null,
        onClick = { open = true },
        label = { Text(label, maxLines = 1) },
        trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null, Modifier.size(FilterChipDefaults.IconSize)) },
    )
    if (open) {
        DateRangeDialog(
            from = from,
            until = until,
            onSelect = { start, end -> open = false; onChange(start, end) },
            onDismiss = { open = false },
        )
    }
}

/** Picks whole days in the user's time zone; [onSelect] gets the start of the first and of the day after the last. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateRangeDialog(from: Long?, until: Long?, onSelect: (Long?, Long?) -> Unit, onDismiss: () -> Unit) {
    val zone = ZoneId.systemDefault()
    // The picker works in UTC midnights.
    fun LocalDate.toPickerMillis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    fun Long.pickerDay() = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()
    fun Long.localDay() = Instant.ofEpochSecond(this).atZone(zone).toLocalDate()

    val state = rememberDateRangePickerState(
        initialSelectedStartDateMillis = from?.localDay()?.toPickerMillis(),
        initialSelectedEndDateMillis = until?.localDay()?.minusDays(1)?.toPickerMillis(),
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = state.selectedStartDateMillis != null,
                onClick = {
                    val start = state.selectedStartDateMillis?.pickerDay() ?: return@TextButton
                    val end = state.selectedEndDateMillis?.pickerDay() ?: start
                    onSelect(start.atStartOfDay(zone).toEpochSecond(), end.plusDays(1).atStartOfDay(zone).toEpochSecond())
                },
            ) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = {
            Row {
                if (from != null) {
                    TextButton(onClick = { onSelect(null, null) }) { Text(stringResource(R.string.action_clear)) }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            }
        },
    ) {
        DateRangePicker(state, Modifier.weight(1f))
    }
}
