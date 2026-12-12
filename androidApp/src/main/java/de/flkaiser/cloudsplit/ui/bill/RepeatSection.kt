package de.flkaiser.cloudsplit.ui.bill

import androidx.annotation.PluralsRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.flkaiser.cloudsplit.R
import de.flkaiser.cloudsplit.domain.BillRepeat
import de.flkaiser.cloudsplit.domain.CivilDate
import de.flkaiser.cloudsplit.domain.RepeatFrequency
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Most "every N" Cospend's web UI offers. */
private const val MAX_INTERVAL = 99

/**
 * How the bill repeats: frequency, "every N", an optional end date and who later copies are for.
 * [timestamp] is the bill's date, for the next copy's date.
 */
@Composable
internal fun RepeatSection(
    repeat: BillRepeat,
    timestamp: Long,
    today: LocalDate,
    onChange: (BillRepeat) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FrequencyField(repeat.frequency) { frequency ->
            onChange(repeat.copy(frequency = frequency, interval = if (frequency.hasInterval) repeat.interval else 1))
        }
        if (!repeat.repeats) return@Column

        if (repeat.frequency.hasInterval) IntervalStepper(repeat) { onChange(repeat.copy(interval = it)) }
        UntilField(repeat.until) { onChange(repeat.copy(until = it)) }
        ListItem(
            modifier = Modifier.clickable { onChange(repeat.copy(includeNewMembers = !repeat.includeNewMembers)) },
            headlineContent = { Text(stringResource(R.string.bill_repeat_all_members)) },
            supportingContent = { Text(stringResource(R.string.bill_repeat_all_members_hint)) },
            trailingContent = {
                Switch(checked = repeat.includeNewMembers, onCheckedChange = { onChange(repeat.copy(includeNewMembers = it)) })
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )

        val next = repeat.nextAfter(Instant.ofEpochSecond(timestamp).atZone(ZoneId.systemDefault()).toLocalDate().toCivil())
        Text(
            when {
                next == null -> stringResource(R.string.bill_repeat_ended)
                next.toLocalDate() <= today -> stringResource(R.string.bill_repeat_past)
                else -> stringResource(R.string.bill_repeat_next, formatDate(next.toLocalDate()))
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (next == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FrequencyField(frequency: RepeatFrequency, onChange: (RepeatFrequency) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = stringResource(frequency.label()),
            onValueChange = {},
            readOnly = true,
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
            label = { Text(stringResource(R.string.bill_repeat_label)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            RepeatFrequency.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(stringResource(option.label())) },
                    onClick = { onChange(option); expanded = false },
                )
            }
        }
    }
}

@Composable
private fun IntervalStepper(repeat: BillRepeat, onChange: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            pluralStringResource(repeat.frequency.everyPlural(), repeat.interval, repeat.interval),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        FilledTonalIconButton(onClick = { onChange(repeat.interval - 1) }, enabled = repeat.interval > 1) {
            Icon(Icons.Filled.Remove, stringResource(R.string.repeat_more_often))
        }
        FilledTonalIconButton(onClick = { onChange(repeat.interval + 1) }, enabled = repeat.interval < MAX_INTERVAL) {
            Icon(Icons.Filled.Add, stringResource(R.string.repeat_less_often))
        }
    }
}

/** Read-only field that opens a date picker; null repeats forever. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UntilField(until: CivilDate?, onChange: (CivilDate?) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    Box {
        OutlinedTextField(
            value = until?.let { formatDate(it.toLocalDate()) } ?: stringResource(R.string.bill_repeat_forever),
            onValueChange = {},
            readOnly = true,
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.bill_repeat_until_label)) },
            leadingIcon = { Icon(Icons.Outlined.Event, null) },
        )
        // The text field swallows clicks, so catch them on top of it, leaving room for the clear button.
        Box(Modifier.matchParentSize().padding(end = if (until != null) 48.dp else 0.dp).clickable { picking = true })
        if (until != null) {
            IconButton(onClick = { onChange(null) }, modifier = Modifier.align(Alignment.CenterEnd).padding(top = 8.dp)) {
                Icon(Icons.Filled.Clear, stringResource(R.string.bill_repeat_clear_until))
            }
        }
    }
    if (picking) {
        val pickerState = rememberDatePickerState(
            // The picker works in UTC midnights.
            initialSelectedDateMillis = until?.toLocalDate()?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        onChange(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toCivil())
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

private fun RepeatFrequency.label(): Int = when (this) {
    RepeatFrequency.NEVER -> R.string.repeat_never
    RepeatFrequency.DAILY -> R.string.repeat_daily
    RepeatFrequency.WEEKLY -> R.string.repeat_weekly
    RepeatFrequency.BIWEEKLY -> R.string.repeat_biweekly
    RepeatFrequency.SEMI_MONTHLY -> R.string.repeat_semi_monthly
    RepeatFrequency.MONTHLY -> R.string.repeat_monthly
    RepeatFrequency.YEARLY -> R.string.repeat_yearly
}

@PluralsRes
private fun RepeatFrequency.everyPlural(): Int = when (this) {
    RepeatFrequency.DAILY -> R.plurals.repeat_every_days
    RepeatFrequency.WEEKLY -> R.plurals.repeat_every_weeks
    RepeatFrequency.YEARLY -> R.plurals.repeat_every_years
    else -> R.plurals.repeat_every_months
}

private fun formatDate(date: LocalDate): String = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(date)

private fun LocalDate.toCivil() = CivilDate(year, monthValue, dayOfMonth)

private fun CivilDate.toLocalDate(): LocalDate = LocalDate.of(year, month, day)
