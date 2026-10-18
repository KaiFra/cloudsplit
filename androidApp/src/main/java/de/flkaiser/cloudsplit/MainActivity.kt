package de.flkaiser.cloudsplit

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import de.flkaiser.cloudsplit.ui.CloudsplitApp
import de.flkaiser.cloudsplit.ui.theme.CloudsplitTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    /** Project link the app was opened with, cleared once the join screen took it. */
    private val incomingLink = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // On recreation the link was already handled.
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            CloudsplitTheme {
                CloudsplitApp(incomingLink = incomingLink, onIncomingLinkHandled = { incomingLink.value = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        if (intent.action == Intent.ACTION_VIEW) intent.dataString?.let { incomingLink.value = it }
    }
}
