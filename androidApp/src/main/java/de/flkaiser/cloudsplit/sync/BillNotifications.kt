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
import de.flkaiser.cloudsplit.data.SyncResult
import de.flkaiser.cloudsplit.ui.common.Format

/** One notification per project about bills that others added. */
object BillNotifications {
    private const val CHANNEL_ID = "new_bills"
    private const val TAG = "project"
    private const val MAX_LINES = 5

    fun createChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_new_bills),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply { description = context.getString(R.string.notification_channel_new_bills_description) }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun show(context: Context, projectId: Long, result: SyncResult) {
        val bills = result.newBills
        if (bills.isEmpty()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return

        val lines = bills.map {
            context.getString(
                R.string.notification_bill_line, it.payerName, Format.money(it.amount, result.currencyName), it.what,
            )
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(openProjectIntent(context, projectId))
            .setAutoCancel(true)
            .setNumber(bills.size)
        if (bills.size == 1) {
            builder
                .setContentTitle(result.projectName)
                .setContentText(lines.single())
                .setStyle(NotificationCompat.BigTextStyle().bigText(lines.single()))
        } else {
            val title = context.resources.getQuantityString(
                R.plurals.notification_new_bills_title, bills.size, bills.size, result.projectName,
            )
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
            manager.notify(TAG, projectId.toInt(), builder.build())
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
