package de.flkaiser.cloudsplit

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import de.flkaiser.cloudsplit.link.ProjectLink
import de.flkaiser.cloudsplit.ui.CloudsplitApp
import de.flkaiser.cloudsplit.ui.theme.CloudsplitTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    /** Project link the app was opened with, cleared once the join screen took it. */
    private val incomingLink = MutableStateFlow<String?>(null)

    /** Project to open, e.g. from a notification; cleared once shown. */
    private val incomingProjectId = MutableStateFlow<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // On recreation the link was already handled.
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            CloudsplitTheme {
                CloudsplitApp(
                    incomingLink = incomingLink,
                    onIncomingLinkHandled = { incomingLink.value = null },
                    incomingProjectId = incomingProjectId,
                    onIncomingProjectHandled = { incomingProjectId.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString?.let { incomingLink.value = it }
            // A shared message: take the link out of it, or show the text so the join screen explains it's none.
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }?.let {
                incomingLink.value = ProjectLink.findLink(it) ?: it.trim()
            }
        }
        if (intent.hasExtra(EXTRA_PROJECT_ID)) incomingProjectId.value = intent.getLongExtra(EXTRA_PROJECT_ID, 0)
    }

    companion object {
        const val EXTRA_PROJECT_ID = "de.flkaiser.cloudsplit.PROJECT_ID"
    }
}
