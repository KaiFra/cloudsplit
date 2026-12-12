package de.flkaiser.cloudsplit

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.flkaiser.cloudsplit.ui.CloudsplitApp
import de.flkaiser.cloudsplit.ui.theme.CloudsplitTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    /** Project link the app was opened with, cleared once the join screen took it. */
    private val incomingLink = MutableStateFlow<String?>(null)

    /** Project to open, e.g. from a notification; cleared once shown. */
    private val incomingProjectId = MutableStateFlow<Long?>(null)

    /** Project to add a bill to, from a launcher shortcut; cleared once the editor opened. */
    private val incomingNewBill = MutableStateFlow<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // On recreation the link was already handled.
        if (savedInstanceState == null) handleIntent(intent)
        val themeSettings = (application as CloudsplitApplication).container.themeSettings
        setContent {
            val colors by themeSettings.colors.collectAsStateWithLifecycle()
            CloudsplitTheme(colors = colors) {
                CloudsplitApp(
                    incomingLink = incomingLink,
                    onIncomingLinkHandled = { incomingLink.value = null },
                    incomingProjectId = incomingProjectId,
                    onIncomingProjectHandled = { incomingProjectId.value = null },
                    incomingNewBill = incomingNewBill,
                    onIncomingNewBillHandled = { incomingNewBill.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        if (intent.action == Intent.ACTION_VIEW) intent.dataString?.let { incomingLink.value = it }
        if (!intent.hasExtra(EXTRA_PROJECT_ID)) return
        val projectId = intent.getLongExtra(EXTRA_PROJECT_ID, 0)
        if (intent.action == ACTION_NEW_BILL) incomingNewBill.value = projectId else incomingProjectId.value = projectId
    }

    companion object {
        const val EXTRA_PROJECT_ID = "de.flkaiser.cloudsplit.PROJECT_ID"

        /** Launcher shortcut actions, with [EXTRA_PROJECT_ID]; see AppShortcuts. */
        const val ACTION_NEW_BILL = "de.flkaiser.cloudsplit.NEW_BILL"
        const val ACTION_OPEN_PROJECT = "de.flkaiser.cloudsplit.OPEN_PROJECT"
    }
}
