package de.flkaiser.cloudsplit.ui.extras

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import de.flkaiser.cloudsplit.R

/** Shows and hides some [extras] right where they appear; the settings list all of them. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExtrasSheet(
    @StringRes title: Int,
    extras: List<Extra>,
    shown: Set<Extra>,
    onShownChange: (Extra, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text(
                stringResource(title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Text(
                stringResource(R.string.extras_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
            )
            ExtraSwitches(extras, shown, onShownChange)
        }
    }
}

/** One switch per extra. */
@Composable
fun ExtraSwitches(extras: List<Extra>, shown: Set<Extra>, onShownChange: (Extra, Boolean) -> Unit) {
    Column {
        extras.forEach { extra ->
            ListItem(
                modifier = Modifier.toggleable(
                    value = extra in shown,
                    role = Role.Switch,
                    onValueChange = { onShownChange(extra, it) },
                ),
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                headlineContent = { Text(stringResource(extra.title)) },
                supportingContent = { Text(stringResource(extra.text)) },
                trailingContent = { Switch(checked = extra in shown, onCheckedChange = null) },
            )
        }
    }
}
