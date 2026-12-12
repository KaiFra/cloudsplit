package de.flkaiser.cloudsplit.ui.settings

import android.net.Uri
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.flkaiser.cloudsplit.R
import de.flkaiser.cloudsplit.ui.theme.ColorSource

/** What the color settings show. */
data class ColorSettingsState(
    val source: ColorSource,
    val customColor: Int,
    /** Servers whose theming color can be used. */
    val servers: List<String>,
    val selectedServer: String?,
    /** Last known theming color per server. */
    val serverColors: Map<String, Int>,
)

/** Colors offered for [ColorSource.Custom]; the hue slider covers everything in between. */
private val SWATCHES = listOf(
    0x0082C9, 0x3949AB, 0x5E35B1, 0x8E24AA, 0xD81B60, 0xE53935,
    0xF4511E, 0xF9A825, 0x7CB342, 0x43A047, 0x00897B, 0x6D4C41,
)

@Composable
fun ColorSection(
    state: ColorSettingsState,
    onSourceChange: (ColorSource) -> Unit,
    onServerChange: (String) -> Unit,
    onCustomColorChange: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.settings_color_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Text(
            stringResource(R.string.settings_color_text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        ElevatedCard(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Column(Modifier.selectableGroup()) {
                SourceItem(
                    label = stringResource(R.string.color_source_system),
                    text = stringResource(
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) R.string.color_source_system_text
                        else R.string.color_source_system_text_old,
                    ),
                    selected = state.source == ColorSource.System,
                    onClick = { onSourceChange(ColorSource.System) },
                )
                HorizontalDivider()
                val serverColor = state.selectedServer?.let { state.serverColors[it] }
                SourceItem(
                    label = stringResource(R.string.color_source_nextcloud),
                    text = when {
                        state.servers.isEmpty() -> stringResource(R.string.color_source_nextcloud_no_server)
                        state.source == ColorSource.Nextcloud && state.selectedServer != null && serverColor == null ->
                            stringResource(R.string.color_source_nextcloud_loading, host(state.selectedServer))
                        else -> stringResource(R.string.color_source_nextcloud_text)
                    },
                    selected = state.source == ColorSource.Nextcloud,
                    enabled = state.servers.isNotEmpty() || state.source == ColorSource.Nextcloud,
                    preview = serverColor,
                    onClick = { onSourceChange(ColorSource.Nextcloud) },
                )
                if (state.source == ColorSource.Nextcloud && state.servers.size > 1) {
                    Column(Modifier.selectableGroup().padding(start = 40.dp)) {
                        state.servers.forEach { server ->
                            SourceItem(
                                label = host(server),
                                text = null,
                                selected = server == state.selectedServer,
                                preview = state.serverColors[server],
                                onClick = { onServerChange(server) },
                            )
                        }
                    }
                }
                HorizontalDivider()
                SourceItem(
                    label = stringResource(R.string.color_source_custom),
                    text = stringResource(R.string.color_source_custom_text),
                    selected = state.source == ColorSource.Custom,
                    preview = state.customColor,
                    onClick = { onSourceChange(ColorSource.Custom) },
                )
                if (state.source == ColorSource.Custom) {
                    CustomColorPicker(state.customColor, onCustomColorChange)
                }
            }
        }
    }
}

@Composable
private fun SourceItem(
    label: String,
    text: String?,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    preview: Int? = null,
) {
    ListItem(
        modifier = Modifier.selectable(selected = selected, enabled = enabled, onClick = onClick, role = Role.RadioButton),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        leadingContent = { RadioButton(selected = selected, onClick = null, enabled = enabled) },
        headlineContent = { Text(label) },
        supportingContent = if (text != null) { { Text(text) } } else null,
        trailingContent = if (preview != null) { { ColorDot(preview, size = 24) } } else null,
    )
}

@Composable
private fun CustomColorPicker(color: Int, onColorChange: (Int) -> Unit) {
    Column(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SWATCHES.forEach { swatch ->
                val selected = swatch == color
                val description = stringResource(R.string.color_swatch, hex(swatch))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(rgb(swatch))
                        .selectable(selected = selected, onClick = { onColorChange(swatch) }, role = Role.RadioButton)
                        .semantics { contentDescription = description },
                ) {
                    if (selected) {
                        Icon(
                            Icons.Filled.Check, contentDescription = null,
                            tint = if (rgb(swatch).luminance() > 0.5f) Color.Black else Color.White,
                        )
                    }
                }
            }
        }
        Text(
            stringResource(R.string.color_hue) + " · " + hex(color),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Slider(
            value = hue(color),
            onValueChange = { onColorChange(fromHue(it)) },
            valueRange = 0f..359f,
        )
    }
}

@Composable
private fun ColorDot(color: Int, size: Int) {
    Box(
        Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(rgb(color))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
    )
}

private fun rgb(color: Int) = Color(color or 0xFF000000.toInt())

private fun hex(color: Int) = "#%06X".format(color and 0xFFFFFF)

private fun hue(color: Int): Float {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(color or 0xFF000000.toInt(), hsv)
    return hsv[0]
}

/** A strong but not glaring color of [hue], so the generated palette keeps its character. */
private fun fromHue(hue: Float): Int = android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.75f, 0.8f)) and 0xFFFFFF

private fun host(serverUrl: String): String {
    val uri = Uri.parse(serverUrl)
    return (uri.host ?: return serverUrl) + uri.path.orEmpty().trimEnd('/')
}
