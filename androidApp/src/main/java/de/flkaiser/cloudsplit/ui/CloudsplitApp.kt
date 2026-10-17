package de.flkaiser.cloudsplit.ui

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import de.flkaiser.cloudsplit.ui.join.JoinProjectScreen
import de.flkaiser.cloudsplit.ui.projects.ProjectsScreen
import kotlinx.serialization.Serializable

@Serializable
object ProjectsRoute

@Serializable
object JoinProjectRoute

@Composable
fun CloudsplitApp() {
    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = ProjectsRoute) {
        composable<ProjectsRoute> {
            ProjectsScreen(onJoinProject = { navController.navigate(JoinProjectRoute) })
        }
        composable<JoinProjectRoute> {
            JoinProjectScreen(onBack = { navController.popBackStack() })
        }
    }
}
