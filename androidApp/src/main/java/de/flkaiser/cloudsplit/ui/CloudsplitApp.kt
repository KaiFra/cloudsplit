package de.flkaiser.cloudsplit.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import de.flkaiser.cloudsplit.ui.about.AboutScreen
import de.flkaiser.cloudsplit.ui.account.AccountProjectsScreen
import de.flkaiser.cloudsplit.ui.bill.EditBillScreen
import de.flkaiser.cloudsplit.ui.join.JoinProjectScreen
import de.flkaiser.cloudsplit.ui.project.ProjectScreen
import de.flkaiser.cloudsplit.ui.projects.ProjectsScreen
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

@Serializable
object ProjectsRoute

/** @param link share link to prefill, e.g. when the app was opened with one. */
@Serializable
data class JoinProjectRoute(val link: String? = null)

@Serializable
data class ProjectRoute(val projectId: Long)

@Serializable
object AboutRoute

/** @param billId local id of the bill to edit, null for a new one. */
@Serializable
data class EditBillRoute(val projectId: Long, val billId: Long? = null)

/** @param accountName name of a Nextcloud app account, see NextcloudAccount. */
@Serializable
data class AccountProjectsRoute(val accountName: String)

@Composable
fun CloudsplitApp(incomingLink: StateFlow<String?>, onIncomingLinkHandled: () -> Unit) {
    val navController = rememberNavController()
    val link by incomingLink.collectAsStateWithLifecycle()
    LaunchedEffect(link) {
        link?.let {
            navController.navigate(JoinProjectRoute(it)) { popUpTo<ProjectsRoute>() }
            onIncomingLinkHandled()
        }
    }
    NavHost(navController = navController, startDestination = ProjectsRoute) {
        composable<ProjectsRoute> {
            ProjectsScreen(
                onJoinProject = { navController.navigate(JoinProjectRoute()) },
                onOpenProject = { navController.navigate(ProjectRoute(it)) },
                onAbout = { navController.navigate(AboutRoute) },
            )
        }
        composable<AboutRoute> {
            AboutScreen(onBack = { navController.popBackStack() })
        }
        composable<JoinProjectRoute> { entry ->
            JoinProjectScreen(
                initialLink = entry.toRoute<JoinProjectRoute>().link,
                onBack = { navController.popBackStack() },
                onJoined = { projectId ->
                    navController.navigate(ProjectRoute(projectId)) {
                        popUpTo<ProjectsRoute>()
                    }
                },
                onAccountChosen = { navController.navigate(AccountProjectsRoute(it)) },
            )
        }
        composable<ProjectRoute> { entry ->
            val projectId = entry.toRoute<ProjectRoute>().projectId
            ProjectScreen(
                projectId = projectId,
                onBack = { navController.popBackStack() },
                onAddBill = { navController.navigate(EditBillRoute(projectId)) },
                onOpenBill = { navController.navigate(EditBillRoute(projectId, it)) },
            )
        }
        composable<EditBillRoute> { entry ->
            val route = entry.toRoute<EditBillRoute>()
            EditBillScreen(
                projectId = route.projectId,
                billId = route.billId,
                onClose = { navController.popBackStack() },
            )
        }
        composable<AccountProjectsRoute> { entry ->
            AccountProjectsScreen(
                accountName = entry.toRoute<AccountProjectsRoute>().accountName,
                onBack = { navController.popBackStack() },
                onOpenProject = { projectId ->
                    navController.navigate(ProjectRoute(projectId)) { popUpTo<ProjectsRoute>() }
                },
            )
        }
    }
}
