package de.flkaiser.cloudsplit.widget

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import de.flkaiser.cloudsplit.MainActivity
import de.flkaiser.cloudsplit.R

/**
 * Launcher shortcuts (long press on the app icon) for the projects opened last: a new bill in
 * projects that can be edited, else just the project.
 */
object AppShortcuts {

    fun projectOpened(context: Context, projectId: Long, projectName: String, canEdit: Boolean) {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(if (canEdit) MainActivity.ACTION_NEW_BILL else MainActivity.ACTION_OPEN_PROJECT)
            .putExtra(MainActivity.EXTRA_PROJECT_ID, projectId)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val shortcut = ShortcutInfoCompat.Builder(context, id(projectId))
            .setShortLabel(projectName.ifBlank { context.getString(R.string.app_name) })
            .setLongLabel(
                if (canEdit) context.getString(R.string.shortcut_new_bill, projectName) else projectName,
            )
            .setIcon(IconCompat.createWithResource(context, if (canEdit) R.drawable.ic_shortcut_add else R.drawable.ic_shortcut_project))
            .setIntent(intent)
            .build()
        // Keeps the shortcuts of the most recently used projects, up to the launcher's limit.
        ShortcutManagerCompat.pushDynamicShortcut(context, shortcut)
    }

    fun projectLeft(context: Context, projectId: Long) {
        ShortcutManagerCompat.removeDynamicShortcuts(context, listOf(id(projectId)))
        ShortcutManagerCompat.disableShortcuts(
            context, listOf(id(projectId)), context.getString(R.string.shortcut_project_gone),
        )
    }

    private fun id(projectId: Long) = "project-$projectId"
}
