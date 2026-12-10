package de.flkaiser.cloudsplit.sync

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** How often projects sync in the background, in minutes; [OFF] for never. */
class SyncSettings(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _intervalMinutes = MutableStateFlow(
        prefs.getInt(KEY_INTERVAL, DEFAULT_MINUTES).takeIf { it in OPTIONS } ?: DEFAULT_MINUTES,
    )
    val intervalMinutes: StateFlow<Int> = _intervalMinutes.asStateFlow()

    fun setIntervalMinutes(minutes: Int) {
        require(minutes in OPTIONS) { "Unsupported interval $minutes" }
        prefs.edit { putInt(KEY_INTERVAL, minutes) }
        _intervalMinutes.value = minutes
        applySchedule()
    }

    /** Schedules or cancels the background sync to match the setting. */
    fun applySchedule() = SyncWorker.schedule(appContext, _intervalMinutes.value)

    companion object {
        const val OFF = 0
        const val DEFAULT_MINUTES = 15

        /** 15 minutes is the shortest interval Android allows for periodic work. */
        val OPTIONS = listOf(15, 30, 60, 120, 240, OFF)

        private const val KEY_INTERVAL = "sync_interval_minutes"
    }
}
