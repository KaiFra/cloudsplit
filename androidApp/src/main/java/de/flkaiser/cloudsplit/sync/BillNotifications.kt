package de.flkaiser.cloudsplit.sync

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import de.flkaiser.cloudsplit.MainActivity
import de.flkaiser.cloudsplit.R
import de.flkaiser.cloudsplit.data.NewBill
import de.flkaiser.cloudsplit.data.SyncResult
import de.flkaiser.cloudsplit.ui.common.Format

/**
 * Per project, one notification about bills that others added and one about bills they changed or
 * deleted. Each kind has its own channel, so they can be turned off separately in the system settings.
 */
object BillNotifications {
    private const val CHANNEL_NEW = "new_bills"
    private const val CHANNEL_CHANGES = "bill_changes"
    private const val TAG_NEW = "project"
    private const val TAG_CHANGES = "project_changes"
    private const val MAX_LINES = 5

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_NEW,
                context.getString(R.string.notification_channel_new_bills),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply { description = context.getString(R.string.notification_channel_new_bills_description) },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_CHANGES,
                context.getString(R.string.notification_channel_bill_changes),
                NotificationManager.IMPORTANCE_LOW,
            ).apply { description = context.getString(R.string.notification_channel_bill_changes_description) },
        )
    }

    fun show(context: Context, projectId: Long, result: SyncResult) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return

        val newLines = result.newBills.map { line(context, it, result.currencyName) }
        if (newLines.isNotEmpty()) {
            val title = context.resources.getQuantityString(
                R.plurals.notification_new_bills_title, newLines.size, newLines.size, result.projectName,
            )
            notify(context, manager, CHANNEL_NEW, TAG_NEW, projectId, result.projectName, title, newLines)
        }

        val changeLines = result.changedBills.map {
            context.getString(R.string.notification_bill_changed, line(context, it, result.currencyName))
        } + result.deletedBills.map {
            context.getString(R.string.notification_bill_deleted, line(context, it, result.currencyName))
        }
        if (changeLines.isNotEmpty()) {
            val title = context.resources.getQuantityString(
                R.plurals.notification_bill_changes_title, changeLines.size, changeLines.size, result.projectName,
            )
            notify(context, manager, CHANNEL_CHANGES, TAG_CHANGES, projectId, result.projectName, title, changeLines)
        }
    }

    private fun line(context: Context, bill: NewBill, currency: String): String =
        context.getString(R.string.notification_bill_line, bill.payerName, Format.money(bill.amount, currency), bill.what)

    /** A single line shows under the project name, several as a list under [title]. */
    private fun notify(
        context: Context,
        manager: NotificationManagerCompat,
        channel: String,
        tag: String,
        projectId: Long,
        projectName: String,
        title: String,
        lines: List<String>,
    ) {
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(openProjectIntent(context, projectId))
            .setAutoCancel(true)
            .setNumber(lines.size)
        if (lines.size == 1) {
            builder
                .setContentTitle(projectName)
                .setContentText(lines.single())
                .setStyle(NotificationCompat.BigTextStyle().bigText(lines.single()))
        } else {
            val style = NotificationCompat.InboxStyle().setBigContentTitle(title)
            lines.take(MAX_LINES).forEach { style.addLine(it) }
            if (lines.size > MAX_LINES) {
                style.setSummaryText(context.getString(R.string.notification_more, lines.size - MAX_LINES))
            }
            builder
                .setContentTitle(title)
                .setContentText(lines.joinToString(" · "))
                .setStyle(style)
        }
        try {
            manager.notify(tag, projectId.toInt(), builder.build())
        } catch (e: SecurityException) {
            // Permission revoked in the meantime.
        }
    }

    private fun openProjectIntent(context: Context, projectId: Long): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_PROJECT_ID, projectId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            context, projectId.toInt(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
