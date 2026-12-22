package de.flkaiser.cloudsplit.ui.settings

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.flkaiser.cloudsplit.R
import de.flkaiser.cloudsplit.sync.SyncSettings
import de.flkaiser.cloudsplit.ui.common.appContainer
import de.flkaiser.cloudsplit.ui.extras.Extra
import de.flkaiser.cloudsplit.ui.extras.ExtraSwitches
import de.flkaiser.cloudsplit.ui.theme.CloudsplitTheme
import de.flkaiser.cloudsplit.ui.theme.ColorSource
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val settings = appContainer().syncSettings
    val interval by settings.intervalMinutes.collectAsStateWithLifecycle()
    val theme = appContainer().themeSettings
    val source by theme.source.collectAsStateWithLifecycle()
    val customColor by theme.customColor.collectAsStateWithLifecycle()
    val servers by theme.servers.collectAsStateWithLifecycle()
    val selectedServer by theme.selectedServer.collectAsStateWithLifecycle()
    val serverColors by theme.serverColors.collectAsStateWithLifecycle()
    val extras = appContainer().extrasSettings
    val shownExtras by extras.shown.collectAsStateWithLifecycle()
    val context = LocalContext.current
    SettingsContent(
        intervalMinutes = interval,
        colors = ColorSettingsState(source, customColor, servers, selectedServer, serverColors),
        shownExtras = shownExtras,
        onExtraChange = extras::setShown,
        onBack = onBack,
        onIntervalChange = settings::setIntervalMinutes,
        onColorSourceChange = theme::setSource,
        onServerChange = theme::setNextcloudServer,
        onCustomColorChange = theme::setCustomColor,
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
    colors: ColorSettingsState,
    shownExtras: Set<Extra>,
    onExtraChange: (Extra, Boolean) -> Unit,
    onBack: () -> Unit,
    onIntervalChange: (Int) -> Unit,
    onColorSourceChange: (ColorSource) -> Unit,
    onServerChange: (String) -> Unit,
    onCustomColorChange: (Int) -> Unit,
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
            ColorSection(colors, onColorSourceChange, onServerChange, onCustomColorChange)
            Text(
                stringResource(R.string.extras_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
            )
            Text(
                stringResource(R.string.extras_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            ElevatedCard(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                ExtraSwitches(Extra.entries, shownExtras, onExtraChange)
            }
            Text(
                stringResource(R.string.settings_sync_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
            )
            ElevatedCard(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                IntervalSlider(intervalMinutes, onIntervalChange)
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

/** The interval as a slider from most often to never; the label above shows the chosen value. */
@Composable
private fun IntervalSlider(intervalMinutes: Int, onIntervalChange: (Int) -> Unit) {
    val options = SyncSettings.OPTIONS
    val index = options.indexOf(intervalMinutes).coerceAtLeast(0)
    val label = intervalLabel(options[index])
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Text(
            stringResource(R.string.settings_sync_text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Slider(
            value = index.toFloat(),
            onValueChange = { value ->
                val minutes = options[value.roundToInt().coerceIn(options.indices)]
                if (minutes != intervalMinutes) onIntervalChange(minutes)
            },
            valueRange = 0f..options.lastIndex.toFloat(),
            steps = options.size - 2,
            modifier = Modifier.semantics { stateDescription = label },
        )
    }
}

@Preview
@Composable
private fun SettingsPreview() {
    CloudsplitTheme(dynamicColor = false) {
        SettingsContent(
            intervalMinutes = 30,
            colors = ColorSettingsState(
                source = ColorSource.Nextcloud,
                customColor = 0x0082C9,
                servers = listOf("https://cloud.example.com", "https://nc.example.org"),
                selectedServer = "https://cloud.example.com",
                serverColors = mapOf("https://cloud.example.com" to 0x0082C9, "https://nc.example.org" to 0x43A047),
            ),
            shownExtras = setOf(Extra.OwnBalance), onExtraChange = { _, _ -> },
            onBack = {}, onIntervalChange = {}, onColorSourceChange = {}, onServerChange = {}, onCustomColorChange = {},
            onOpenNotificationSettings = {},
        )
    }
}
