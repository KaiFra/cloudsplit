package de.flkaiser.cloudsplit.ui

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import de.flkaiser.cloudsplit.ui.join.JoinProjectScreen
import de.flkaiser.cloudsplit.ui.project.ProjectScreen
import de.flkaiser.cloudsplit.ui.projects.ProjectsScreen
import kotlinx.serialization.Serializable

@Serializable
object ProjectsRoute

@Serializable
object JoinProjectRoute

@Serializable
data class ProjectRoute(val projectId: Long)

@Composable
fun CloudsplitApp() {
    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = ProjectsRoute) {
        composable<ProjectsRoute> {
            ProjectsScreen(
                onJoinProject = { navController.navigate(JoinProjectRoute) },
                onOpenProject = { navController.navigate(ProjectRoute(it)) },
            )
        }
        composable<JoinProjectRoute> {
            JoinProjectScreen(
                onBack = { navController.popBackStack() },
                onJoined = { projectId ->
                    navController.navigate(ProjectRoute(projectId)) {
                        popUpTo<ProjectsRoute>()
                    }
                },
            )
        }
        composable<ProjectRoute> { entry ->
            ProjectScreen(
                projectId = entry.toRoute<ProjectRoute>().projectId,
                onBack = { navController.popBackStack() },
            )
        }
    }
}
