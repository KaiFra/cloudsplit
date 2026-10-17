package de.flkaiser.moneybuster

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import de.flkaiser.moneybuster.ui.projects.ProjectsScreen
import de.flkaiser.moneybuster.ui.theme.MoneyBusterTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            MoneyBusterTheme {
                ProjectsScreen(onJoinProject = {})
            }
        }
    }
}
