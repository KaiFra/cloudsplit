package de.flkaiser.cloudsplit.ui.project

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import de.flkaiser.cloudsplit.R

/** Shown after a CSV export: open the folder it was saved in, or share the file. */
@Composable
internal fun ExportDoneDialog(onOpenFolder: () -> Unit, onShare: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.CheckCircle, contentDescription = null) },
        title = { Text(stringResource(R.string.export_done)) },
        text = { Text(stringResource(R.string.export_done_text)) },
        confirmButton = { TextButton(onClick = onShare) { Text(stringResource(R.string.action_share)) } },
        dismissButton = { TextButton(onClick = onOpenFolder) { Text(stringResource(R.string.action_open_folder)) } },
    )
}

internal object ExportedFile {

    fun share(context: Context, uri: Uri) {
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/csv")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        start(context, Intent.createChooser(send, null))
    }

    /**
     * Opens the system file manager in the folder of [uri]. Providers that can't name the folder (or
     * devices without a file manager for it) get the file itself opened instead.
     */
    fun openFolder(context: Context, uri: Uri) {
        val folder = try {
            DocumentsContract.findDocumentPath(context.contentResolver, uri)?.path
                ?.takeIf { it.size >= 2 }
                ?.let { DocumentsContract.buildDocumentUri(uri.authority, it[it.size - 2]) }
        } catch (e: Exception) {
            null
        }
        if (folder != null) {
            val view = Intent(Intent.ACTION_VIEW)
                .setDataAndType(folder, DocumentsContract.Document.MIME_TYPE_DIR)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            try {
                context.startActivity(view)
                return
            } catch (e: ActivityNotFoundException) {
                // falls through to the file
            } catch (e: SecurityException) {
                // falls through to the file
            }
        }
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "text/csv")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        start(context, view)
    }

    private fun start(context: Context, intent: Intent) {
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, R.string.export_no_app, Toast.LENGTH_SHORT).show()
        }
    }
}
