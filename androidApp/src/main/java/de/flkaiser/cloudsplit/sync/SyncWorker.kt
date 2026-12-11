package de.flkaiser.cloudsplit.sync

import android.app.ActivityManager
import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import de.flkaiser.cloudsplit.CloudsplitApplication
import de.flkaiser.cloudsplit.api.CospendException
import java.util.concurrent.TimeUnit

/**
 * Syncs all projects in the background and notifies about bills others added, changed or deleted.
 *
 * Cospend can't push changes to share link users, so this polls. It stays cheap: Android batches
 * the runs with other apps' jobs, and a project without changes costs one small request.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val repository = (applicationContext as CloudsplitApplication).container.repository
        // While the app is open, new bills show up on screen anyway.
        val notify = !isAppInForeground()
        for (projectId in repository.projectIds()) {
            val result = try {
                repository.syncInBackground(projectId)
            } catch (e: CospendException) {
                // Server unreachable or share revoked; try again next time.
                null
            } ?: continue
            if (notify) BillNotifications.show(applicationContext, projectId, result)
        }
        return Result.success()
    }

    private fun isAppInForeground(): Boolean {
        val info = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(info)
        return info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    companion object {
        private const val WORK_NAME = "sync"

        /** Syncs every [intervalMinutes], or cancels the sync for [SyncSettings.OFF]. Use [SyncSettings]. */
        fun schedule(context: Context, intervalMinutes: Int) {
            val workManager = WorkManager.getInstance(context)
            if (intervalMinutes == SyncSettings.OFF) {
                workManager.cancelUniqueWork(WORK_NAME)
                return
            }
            val request = PeriodicWorkRequestBuilder<SyncWorker>(intervalMinutes.toLong(), TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .setRequiresBatteryNotLow(true)
                        .build(),
                )
                .build()
            // UPDATE keeps the schedule of an already enqueued sync but applies a changed interval.
            workManager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }
    }
}
