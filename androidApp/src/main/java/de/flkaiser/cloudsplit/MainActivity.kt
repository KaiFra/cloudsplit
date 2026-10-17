package de.flkaiser.cloudsplit

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import de.flkaiser.cloudsplit.ui.CloudsplitApp
import de.flkaiser.cloudsplit.ui.theme.CloudsplitTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            CloudsplitTheme {
                CloudsplitApp()
            }
        }
    }
}
