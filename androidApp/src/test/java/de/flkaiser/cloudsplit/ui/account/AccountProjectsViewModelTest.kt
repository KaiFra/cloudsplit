package de.flkaiser.cloudsplit.ui.account

import android.app.Application
import de.flkaiser.cloudsplit.api.AppPasswordLogin
import de.flkaiser.cloudsplit.api.CospendException
import de.flkaiser.cloudsplit.api.NextcloudLogin
import de.flkaiser.cloudsplit.nextcloud.AccountInfo
import de.flkaiser.cloudsplit.nextcloud.AppPasswordLogins
import de.flkaiser.cloudsplit.testing.FakeAndroidKeyStore
import de.flkaiser.cloudsplit.testing.FakeNextcloud
import de.flkaiser.cloudsplit.testing.MainDispatcherRule
import de.flkaiser.cloudsplit.testing.ServerProject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AccountProjectsViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    private val cloud = FakeNextcloud(main.dispatcher).apply {
        projects += ServerProject("flat", "Flat share")
        projects += ServerProject("old", "Archived", archived = true)
    }
    private val account = AccountInfo(FakeNextcloud.ACCOUNT, userId = FakeNextcloud.USER_ID, loggedIn = true)

    private fun open(account: AccountInfo? = this.account) = AccountProjectsViewModel(cloud.repository, account)

    private val AccountProjectsViewModel.ui get() = state.value
    private fun Throwable?.kind() = (this as CospendException).kind

    @Test
    fun listsTheAccountsProjects() = runTest {
        val id = cloud.joinByAccount()

        val viewModel = open()

        assertEquals(listOf("Flat share", "Trip", "Archived"), viewModel.ui.projects!!.map { it.name })
        assertEquals(listOf(null, id, null), viewModel.ui.projects!!.map { it.joinedProjectId })
        assertEquals("Neither joined nor archived", listOf("flat"), viewModel.ui.joinable.map { it.projectId })
        assertFalse(viewModel.ui.loading)
    }

    @Test
    fun aMissingAccountIsAnError() = runTest {
        val viewModel = open(account = null)

        assertEquals(CospendException.Kind.AccountUnavailable, viewModel.ui.loadError.kind())
        assertFalse(viewModel.ui.loading)
        assertEquals(emptyList<String>(), cloud.requests)
    }

    @Test
    fun aFailedReloadKeepsTheList() = runTest {
        cloud.failWith = { FakeNextcloud.OFFLINE }
        val viewModel = open()
        assertEquals(CospendException.Kind.Network, viewModel.ui.loadError.kind())
        assertNull(viewModel.ui.projects)

        cloud.failWith = { null }
        viewModel.load()
        assertNull(viewModel.ui.loadError)
        assertEquals(3, viewModel.ui.projects!!.size)

        cloud.failWith = { 500 }
        viewModel.load()
        assertNull(viewModel.ui.loadError)
        assertEquals(CospendException.Kind.Server, viewModel.ui.error.kind())
        assertEquals(3, viewModel.ui.projects!!.size)

        viewModel.dismissError()
        assertNull(viewModel.ui.error)
    }

    @Test
    fun joinsAProject() = runTest {
        val viewModel = open()
        cloud.hold = CompletableDeferred()

        viewModel.join("flat")
        viewModel.join("flat")
        assertEquals(setOf("flat"), viewModel.ui.joining)
        assertEquals(listOf("trip"), viewModel.ui.joinable.map { it.projectId })
        cloud.hold!!.complete(Unit)

        val joined = cloud.repository.observeProjects().first().single()
        assertEquals("Flat share", joined.name)
        assertEquals(joined.id, viewModel.ui.projects!!.single { it.projectId == "flat" }.joinedProjectId)
        assertEquals(emptySet<String>(), viewModel.ui.joining)
        assertEquals(1, cloud.requests.count { it == "GET projects/flat" })
    }

    @Test
    fun aProjectJoinedMeanwhileCountsAsJoined() = runTest {
        val viewModel = open()
        val id = cloud.joinByAccount()

        viewModel.join("trip")

        assertEquals(id, viewModel.ui.projects!!.single { it.projectId == "trip" }.joinedProjectId)
        assertNull(viewModel.ui.error)
    }

    @Test
    fun joinsAllAndReportsTheOneThatFailed() = runTest {
        val viewModel = open()
        cloud.failWith = { if (it == "GET projects/trip") 403 else null }

        viewModel.joinAll()

        assertEquals(listOf("Flat share"), cloud.repository.observeProjects().first().map { it.name })
        assertEquals(CospendException.Kind.Unauthorized, viewModel.ui.error.kind())
        assertEquals("Can be tried again", listOf("trip"), viewModel.ui.joinable.map { it.projectId })
    }

    @Test
    fun createsAProjectWithTheUserAsMember() = runTest {
        val viewModel = open()

        viewModel.createProject("Summer Trip", addMe = true)

        val created = cloud.projects.last()
        assertEquals("summer-trip" to "Summer Trip", created.id to created.name)
        assertEquals(listOf("Kai K." to "kai"), created.members.map { it.name to it.userId })
        assertEquals(cloud.repository.observeProjects().first().single().id, viewModel.ui.createdProjectId)
        assertFalse(viewModel.ui.creating)

        viewModel.createdProjectOpened()
        assertNull(viewModel.ui.createdProjectId)
    }

    @Test
    fun createsAnEmptyProject() = runTest {
        val viewModel = open()

        viewModel.createProject(" ", addMe = false)
        assertEquals("Needs a name", 3, cloud.projects.size)

        viewModel.createProject("Party", addMe = false)
        assertEquals(emptyList<Any>(), cloud.projects.last().members)
    }

    @Test
    fun showsWhyAProjectCouldNotBeCreated() = runTest {
        val viewModel = open()
        cloud.failWith = { 403 }

        viewModel.createProject("Party", addMe = true)

        assertEquals(CospendException.Kind.Unauthorized, viewModel.ui.error.kind())
        assertFalse(viewModel.ui.creating)
        assertNull(viewModel.ui.createdProjectId)
    }

    @Test
    fun loggingOutForgetsAndRevokesThePassword() = runTest {
        val logins = storedLogin()
        val viewModel = openWith(logins)

        viewModel.logOut()

        assertTrue(viewModel.ui.loggedOut)
        assertNull(logins.get(FakeNextcloud.ACCOUNT.name))
        assertEquals("DELETE ocs/v2.php/core/apppassword", cloud.requests.last())
    }

    @Test
    fun loggingOutWorksOffline() = runTest {
        val logins = storedLogin()
        val viewModel = openWith(logins)
        cloud.failWith = { FakeNextcloud.OFFLINE }

        viewModel.logOut()

        assertTrue(viewModel.ui.loggedOut)
        assertNull(logins.get(FakeNextcloud.ACCOUNT.name))
    }

    @Test
    fun accountsOfTheNextcloudAppCannotBeLoggedOut() = runTest {
        val viewModel = open(account.copy(loggedIn = false))

        viewModel.logOut()

        assertFalse(viewModel.ui.loggedOut)
    }

    private fun storedLogin(): AppPasswordLogins {
        FakeAndroidKeyStore.install()
        return AppPasswordLogins(RuntimeEnvironment.getApplication()).apply {
            save(AppPasswordLogin(FakeNextcloud.SERVER, "kai", "app-password", FakeNextcloud.USER_ID))
        }
    }

    private fun openWith(logins: AppPasswordLogins) =
        AccountProjectsViewModel(cloud.repository, account, logins, NextcloudLogin(cloud.client), main.appScope)
}
