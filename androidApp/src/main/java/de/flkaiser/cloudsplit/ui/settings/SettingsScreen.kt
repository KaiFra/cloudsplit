package de.flkaiser.cloudsplit.ui.settings

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.flkaiser.cloudsplit.R
import de.flkaiser.cloudsplit.sync.SyncSettings
import de.flkaiser.cloudsplit.ui.common.appContainer
import de.flkaiser.cloudsplit.ui.theme.CloudsplitTheme

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val settings = appContainer().syncSettings
    val interval by settings.intervalMinutes.collectAsStateWithLifecycle()
    val context = LocalContext.current
    SettingsContent(
        intervalMinutes = interval,
        onBack = onBack,
        onIntervalChange = settings::setIntervalMinutes,
        onOpenNotificationSettings = {
            context.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
            )
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsContent(
    intervalMinutes: Int,
    onBack: () -> Unit,
    onIntervalChange: (Int) -> Unit,
    onOpenNotificationSettings: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(R.string.settings_sync_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Text(
                stringResource(R.string.settings_sync_text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            ElevatedCard(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Column(Modifier.selectableGroup()) {
                    SyncSettings.OPTIONS.forEachIndexed { index, minutes ->
                        if (index > 0) HorizontalDivider()
                        IntervalItem(
                            label = intervalLabel(minutes),
                            selected = minutes == intervalMinutes,
                            onClick = { onIntervalChange(minutes) },
                        )
                    }
                }
            }
            ElevatedCard(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
                ListItem(
                    modifier = Modifier.clickable(onClick = onOpenNotificationSettings),
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    leadingContent = {
                        Icon(Icons.Outlined.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    },
                    headlineContent = { Text(stringResource(R.string.settings_notifications)) },
                    supportingContent = { Text(stringResource(R.string.settings_notifications_text)) },
                )
            }
        }
    }
}

@Composable
private fun intervalLabel(minutes: Int): String = when {
    minutes == SyncSettings.OFF -> stringResource(R.string.sync_interval_off)
    minutes < 60 -> pluralStringResource(R.plurals.sync_interval_minutes, minutes, minutes)
    else -> pluralStringResource(R.plurals.sync_interval_hours, minutes / 60, minutes / 60)
}

@Composable
private fun IntervalItem(label: String, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        leadingContent = { RadioButton(selected = selected, onClick = null) },
        headlineContent = { Text(label) },
    )
}

@Preview
@Composable
private fun SettingsPreview() {
    CloudsplitTheme(dynamicColor = false) {
        SettingsContent(intervalMinutes = 30, onBack = {}, onIntervalChange = {}, onOpenNotificationSettings = {})
    }
}
