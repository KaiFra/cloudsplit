package de.flkaiser.cloudsplit.ui.theme

import android.content.Context
import androidx.core.content.edit
import de.flkaiser.cloudsplit.api.NextcloudTheming
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where the app's colors come from. */
enum class ColorSource {
    /** Material You colors from the wallpaper (Android 12+), Cloudsplit's blue before that. */
    System,
    /** The theming color of a Nextcloud server. */
    Nextcloud,
    /** A color the user picked. */
    Custom,
}

/** What [CloudsplitTheme] needs to pick its colors. */
data class AppColors(
    val source: ColorSource = ColorSource.System,
    /** Seed color as `0xRRGGBB` for [ColorSource.Nextcloud] and [ColorSource.Custom], null for system colors. */
    val seed: Int? = null,
)

/**
 * The color setting, with the last known theming color of each Nextcloud server so the app starts in
 * the right colors offline. While the Nextcloud color is used, the colors of [knownServers] are
 * loaded again whenever the app starts or a server is added.
 *
 * @param knownServers servers the user has projects or logins on.
 */
class ThemeSettings(
    context: Context,
    private val theming: NextcloudTheming,
    knownServers: Flow<List<String>>,
    scope: CoroutineScope,
) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _source = MutableStateFlow(
        prefs.getString(KEY_SOURCE, null)?.let { name -> ColorSource.entries.firstOrNull { it.name == name } }
            ?: ColorSource.System,
    )
    val source: StateFlow<ColorSource> = _source.asStateFlow()

    private val _customColor = MutableStateFlow(prefs.getInt(KEY_CUSTOM, DEFAULT_CUSTOM))
    val customColor: StateFlow<Int> = _customColor.asStateFlow()

    private val _nextcloudServer = MutableStateFlow(prefs.getString(KEY_SERVER, null))
    /** Server whose color is used; null until one is chosen. */
    val nextcloudServer: StateFlow<String?> = _nextcloudServer.asStateFlow()

    private val _serverColors = MutableStateFlow(loadServerColors())
    /** Last known theming color per server URL. */
    val serverColors: StateFlow<Map<String, Int>> = _serverColors.asStateFlow()

    fun setSource(source: ColorSource) {
        prefs.edit { putString(KEY_SOURCE, source.name) }
        _source.value = source
    }

    fun setCustomColor(color: Int) {
        val rgb = color and 0xFFFFFF
        prefs.edit { putInt(KEY_CUSTOM, rgb) }
        _customColor.value = rgb
    }

    fun setNextcloudServer(serverUrl: String) {
        prefs.edit { putString(KEY_SERVER, serverUrl) }
        _nextcloudServer.value = serverUrl
    }

    /** Servers whose color can be used. */
    val servers: StateFlow<List<String>> = knownServers
        .map { it.distinct().sorted() }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** The server whose color is used: the chosen one, or the first one if none is chosen or it is gone. */
    val selectedServer: StateFlow<String?> = combine(_nextcloudServer, servers, ::effectiveServer)
        .stateIn(scope, SharingStarted.Eagerly, effectiveServer(_nextcloudServer.value, emptyList()))

    /** The colors to show now. */
    val colors: StateFlow<AppColors> =
        combine(_source, _customColor, selectedServer, _serverColors, ::appColors)
            .stateIn(
                scope, SharingStarted.Eagerly,
                appColors(_source.value, _customColor.value, selectedServer.value, _serverColors.value),
            )

    init {
        scope.launch {
            combine(_source, servers) { source, servers -> if (source == ColorSource.Nextcloud) servers else emptyList() }
                .distinctUntilChanged()
                .collectLatest { if (it.isNotEmpty()) refresh(it) }
        }
    }

    /** Loads the theming colors of [serverUrls] again; servers that can't be reached keep their last color. */
    suspend fun refresh(serverUrls: Collection<String>) {
        for (url in serverUrls) {
            val color = theming.color(url) ?: continue
            _serverColors.update { it + (url to color) }
        }
        prefs.edit { putString(KEY_SERVER_COLORS, _serverColors.value.entries.joinToString("\n") { "${it.value}|${it.key}" }) }
    }

    private fun effectiveServer(chosen: String?, servers: List<String>): String? =
        chosen?.takeIf { it in servers || servers.isEmpty() } ?: servers.firstOrNull()

    private fun appColors(source: ColorSource, customColor: Int, server: String?, serverColors: Map<String, Int>) =
        when (source) {
            ColorSource.System -> AppColors()
            ColorSource.Custom -> AppColors(source, customColor)
            // Until the server's color is known, the system colors are shown.
            ColorSource.Nextcloud -> AppColors(source, server?.let { serverColors[it] })
        }

    private fun loadServerColors(): Map<String, Int> =
        prefs.getString(KEY_SERVER_COLORS, null).orEmpty().lines().mapNotNull { line ->
            val color = line.substringBefore('|').toIntOrNull() ?: return@mapNotNull null
            line.substringAfter('|', "").takeIf { it.isNotEmpty() }?.let { it to color }
        }.toMap()

    companion object {
        /** Nextcloud blue, the color of the original app. */
        const val DEFAULT_CUSTOM = 0x0082C9

        private const val KEY_SOURCE = "color_source"
        private const val KEY_CUSTOM = "color_custom"
        private const val KEY_SERVER = "color_nextcloud_server"
        private const val KEY_SERVER_COLORS = "color_nextcloud_server_colors"
    }
}
