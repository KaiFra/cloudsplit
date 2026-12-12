package de.flkaiser.cloudsplit.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import de.flkaiser.cloudsplit.data.DeletedBill
import de.flkaiser.cloudsplit.ui.about.AboutScreen
import de.flkaiser.cloudsplit.ui.account.AccountProjectsScreen
import de.flkaiser.cloudsplit.ui.bill.EditBillScreen
import de.flkaiser.cloudsplit.ui.join.JoinProjectScreen
import de.flkaiser.cloudsplit.ui.login.NextcloudLoginScreen
import de.flkaiser.cloudsplit.ui.members.MembersScreen
import de.flkaiser.cloudsplit.ui.project.ProjectScreen
import de.flkaiser.cloudsplit.ui.project.TrashScreen
import de.flkaiser.cloudsplit.ui.projects.ProjectsScreen
import de.flkaiser.cloudsplit.ui.settings.SettingsScreen
import de.flkaiser.cloudsplit.ui.common.appContainer
import kotlinx.coroutines.flow.MutableStateFlow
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

@Serializable
object SettingsRoute

/** @param billId local id of the bill to edit, null for a new one. */
@Serializable
data class EditBillRoute(val projectId: Long, val billId: Long? = null)

@Serializable
data class TrashRoute(val projectId: Long)

@Serializable
data class MembersRoute(val projectId: Long)

/** @param createProject open "New project" in the account once logged in. */
@Serializable
data class NextcloudLoginRoute(val createProject: Boolean = false)

/** Hands a bill deleted in the editor to the project screen, which offers to undo it. */
private const val DELETED_BILL_KEY = "deleted_bill"

private fun DeletedBill.toLongArray() = longArrayOf(projectId, billId, remoteId ?: -1)

private fun LongArray.toDeletedBill() = DeletedBill(this[0], this[1], this[2].takeIf { it >= 0 })

/** @param accountName name of a logged-in or Nextcloud app account, see NextcloudAccount. */
/** @param createProject open "New project" right away. */
@Serializable
data class AccountProjectsRoute(val accountName: String, val createProject: Boolean = false)

@Composable
fun CloudsplitApp(
    incomingLink: StateFlow<String?>,
    onIncomingLinkHandled: () -> Unit,
    incomingProjectId: StateFlow<Long?>,
    onIncomingProjectHandled: () -> Unit,
    incomingNewBill: StateFlow<Long?> = MutableStateFlow(null),
    onIncomingNewBillHandled: () -> Unit = {},
) {
    val navController = rememberNavController()
    val link by incomingLink.collectAsStateWithLifecycle()
    LaunchedEffect(link) {
        link?.let {
            navController.navigate(JoinProjectRoute(it)) { popUpTo<ProjectsRoute>() }
            onIncomingLinkHandled()
        }
    }
    val openProjectId by incomingProjectId.collectAsStateWithLifecycle()
    LaunchedEffect(openProjectId) {
        openProjectId?.let {
            navController.navigate(ProjectRoute(it)) { popUpTo<ProjectsRoute>() }
            onIncomingProjectHandled()
        }
    }
    val repository = appContainer().repository
    val newBillProjectId by incomingNewBill.collectAsStateWithLifecycle()
    LaunchedEffect(newBillProjectId) {
        newBillProjectId?.let { projectId ->
            // A shortcut can outlive its project.
            if (projectId in repository.projectIds()) {
                navController.navigate(ProjectRoute(projectId)) { popUpTo<ProjectsRoute>() }
                navController.navigate(EditBillRoute(projectId))
            }
            onIncomingNewBillHandled()
        }
    }
    // Asked once per app start when a project is opened, so only people with projects are asked.
    var notificationPermissionAsked by rememberSaveable { mutableStateOf(false) }
    NavHost(navController = navController, startDestination = ProjectsRoute) {
        composable<ProjectsRoute> {
            ProjectsScreen(
                onJoinProject = { navController.navigate(JoinProjectRoute()) },
                onOpenProject = { navController.navigate(ProjectRoute(it)) },
                onSettings = { navController.navigate(SettingsRoute) },
                onAbout = { navController.navigate(AboutRoute) },
            )
        }
        composable<SettingsRoute> {
            SettingsScreen(onBack = { navController.popBackStack() })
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
                onAccountChosen = { accountName, create ->
                    navController.navigate(AccountProjectsRoute(accountName, createProject = create))
                },
                onLogin = { create -> navController.navigate(NextcloudLoginRoute(createProject = create)) },
            )
        }
        composable<NextcloudLoginRoute> { entry ->
            val createProject = entry.toRoute<NextcloudLoginRoute>().createProject
            NextcloudLoginScreen(
                onBack = { navController.popBackStack() },
                onLoggedIn = { accountName ->
                    // Back from the projects goes to the join screen, not to the login.
                    navController.navigate(AccountProjectsRoute(accountName, createProject)) {
                        popUpTo<NextcloudLoginRoute> { inclusive = true }
                    }
                },
            )
        }
        composable<ProjectRoute> { entry ->
            val projectId = entry.toRoute<ProjectRoute>().projectId
            if (!notificationPermissionAsked) {
                RequestNotificationPermission(onAsked = { notificationPermissionAsked = true })
            }
            val deletedBill by entry.savedStateHandle.getStateFlow<LongArray?>(DELETED_BILL_KEY, null)
                .collectAsStateWithLifecycle()
            ProjectScreen(
                projectId = projectId,
                onBack = { navController.popBackStack() },
                onAddBill = { navController.navigate(EditBillRoute(projectId)) },
                onOpenBill = { navController.navigate(EditBillRoute(projectId, it)) },
                onOpenTrash = { navController.navigate(TrashRoute(projectId)) },
                onOpenMembers = { navController.navigate(MembersRoute(projectId)) },
                deletedBill = deletedBill?.toDeletedBill(),
                onDeletedBillShown = { entry.savedStateHandle[DELETED_BILL_KEY] = null },
            )
        }
        composable<EditBillRoute> { entry ->
            val route = entry.toRoute<EditBillRoute>()
            EditBillScreen(
                projectId = route.projectId,
                billId = route.billId,
                onClose = { deleted ->
                    if (deleted != null) {
                        navController.previousBackStackEntry?.savedStateHandle?.set(DELETED_BILL_KEY, deleted.toLongArray())
                    }
                    navController.popBackStack()
                },
            )
        }
        composable<TrashRoute> { entry ->
            TrashScreen(
                projectId = entry.toRoute<TrashRoute>().projectId,
                onBack = { navController.popBackStack() },
            )
        }
        composable<MembersRoute> { entry ->
            MembersScreen(
                projectId = entry.toRoute<MembersRoute>().projectId,
                onBack = { navController.popBackStack() },
            )
        }
        composable<AccountProjectsRoute> { entry ->
            val route = entry.toRoute<AccountProjectsRoute>()
            AccountProjectsScreen(
                accountName = route.accountName,
                startCreating = route.createProject,
                onBack = { navController.popBackStack() },
                onOpenProject = { projectId ->
                    navController.navigate(ProjectRoute(projectId)) { popUpTo<ProjectsRoute>() }
                },
                // A new project has no members yet besides maybe the creator, so they come first.
                onProjectCreated = { projectId ->
                    navController.navigate(ProjectRoute(projectId)) { popUpTo<ProjectsRoute>() }
                    navController.navigate(MembersRoute(projectId))
                },
            )
        }
    }
}

/** Notifications about new bills need the permission since Android 13. */
@Composable
private fun RequestNotificationPermission(onAsked: () -> Unit) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onAsked() }
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) onAsked() else launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}
