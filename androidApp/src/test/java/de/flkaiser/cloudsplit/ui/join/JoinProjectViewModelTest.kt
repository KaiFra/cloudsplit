package de.flkaiser.cloudsplit.ui.join

import de.flkaiser.cloudsplit.api.CospendException
import de.flkaiser.cloudsplit.link.AccountProjectLink
import de.flkaiser.cloudsplit.link.NextcloudAccount
import de.flkaiser.cloudsplit.link.ProjectLink
import de.flkaiser.cloudsplit.nextcloud.AccountInfo
import de.flkaiser.cloudsplit.testing.FakeNextcloud
import de.flkaiser.cloudsplit.testing.MainDispatcherRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class JoinProjectViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    private val cloud = FakeNextcloud(main.dispatcher)
    private val webLink = "https://cloud.example.com/index.php/apps/cospend/s/trip"
    private val appLink = "cospend://cloud.example.com/trip/secret"

    @Test
    fun joinsWithTheLinkItWasOpenedWith() = runTest {
        val viewModel = JoinProjectViewModel(cloud.repository, initialLink = appLink)
        assertEquals(FakeNextcloud.LINK, viewModel.state.value.result)

        viewModel.join()

        val id = cloud.repository.observeProjects().first().single().id
        assertEquals(id, viewModel.state.value.joinedProjectId)
        assertFalse(viewModel.state.value.alreadyJoined)
        assertFalse(viewModel.state.value.joining)
    }

    @Test
    fun opensAProjectThatWasAlreadyJoined() = runTest {
        val id = cloud.joinByLink()
        val viewModel = JoinProjectViewModel(cloud.repository, initialLink = appLink)

        viewModel.join()

        assertEquals(id, viewModel.state.value.joinedProjectId)
        assertTrue(viewModel.state.value.alreadyJoined)
        assertNull(viewModel.state.value.error)
    }

    @Test
    fun findsTheLinkInAPastedMessage() {
        val viewModel = JoinProjectViewModel(cloud.repository)

        viewModel.setLinkText("Join our trip: $webLink, see you!")
        assertEquals(webLink, viewModel.state.value.linkText)

        viewModel.setLinkText("no link in here")
        assertEquals("no link in here", viewModel.state.value.linkText)
        assertTrue(viewModel.state.value.linkInvalid)
        assertNull(viewModel.state.value.result)
    }

    @Test
    fun usesTheExtraPasswordOnlyForLinksWithoutOne() {
        val viewModel = JoinProjectViewModel(cloud.repository)
        viewModel.setLinkPassword("typed")

        viewModel.setLinkText(webLink)
        assertEquals("typed", viewModel.state.value.result!!.password)

        viewModel.setLinkText(appLink)
        assertEquals("secret", viewModel.state.value.result!!.password)
    }

    @Test
    fun recognizesOldLinksThatNeedAnAccount() {
        val viewModel = JoinProjectViewModel(cloud.repository)

        viewModel.setLinkText("cospend://cloud.example.com/our-trip/")

        assertEquals(AccountProjectLink("https://cloud.example.com", "our-trip"), viewModel.state.value.accountLink)
        assertNull(viewModel.state.value.result)
    }

    @Test
    fun switchingToManualCarriesTheLinkOver() {
        val viewModel = JoinProjectViewModel(cloud.repository)
        viewModel.setLinkText(webLink)
        viewModel.setLinkPassword("typed")

        viewModel.setMode(JoinMode.Manual)

        val state = viewModel.state.value
        assertEquals(Triple("https://cloud.example.com", "trip", "typed"), Triple(state.server, state.projectId, state.password))
        assertEquals(ProjectLink("https://cloud.example.com", "trip", "typed"), state.result)
    }

    @Test
    fun switchingToManualKeepsWhatWasTypedThere() {
        val viewModel = JoinProjectViewModel(cloud.repository, initialLink = appLink)
        viewModel.setServer("other.example.com")

        viewModel.setMode(JoinMode.Manual)

        assertEquals("other.example.com", viewModel.state.value.server)
        assertEquals("", viewModel.state.value.projectId)
    }

    @Test
    fun checksManualInput() {
        val viewModel = JoinProjectViewModel(cloud.repository)
        viewModel.setMode(JoinMode.Manual)
        assertFalse("Nothing typed yet", viewModel.state.value.serverInvalid)

        viewModel.setServer("cloud")
        viewModel.setProjectId("trip")
        assertTrue(viewModel.state.value.serverInvalid)
        assertNull(viewModel.state.value.result)

        viewModel.setServer("cloud.example.com/")
        viewModel.setPassword("secret")
        assertEquals(FakeNextcloud.LINK, viewModel.state.value.result)
    }

    @Test
    fun aScannedLinkShowsInTheLinkInput() {
        val viewModel = JoinProjectViewModel(cloud.repository)
        viewModel.setMode(JoinMode.Manual)

        viewModel.setScannedLink(appLink)

        assertEquals(JoinMode.Link, viewModel.state.value.mode)
        assertEquals(FakeNextcloud.LINK, viewModel.state.value.result)
    }

    @Test
    fun showsWhyJoiningFailedUntilDismissed() = runTest {
        cloud.failWith = { 401 }
        val viewModel = JoinProjectViewModel(cloud.repository, initialLink = appLink)

        viewModel.join()

        val state = viewModel.state.value
        assertEquals(CospendException.Kind.Unauthorized, (state.error as CospendException).kind)
        assertFalse(state.joining)
        assertNull(state.joinedProjectId)

        viewModel.dismissError()
        assertNull(viewModel.state.value.error)
    }

    @Test
    fun joinsOnlyOnceAndOnlyWithValidInput() = runTest {
        val viewModel = JoinProjectViewModel(cloud.repository)
        viewModel.join()
        assertEquals(emptyList<String>(), cloud.requests)

        viewModel.setLinkText(appLink)
        cloud.hold = CompletableDeferred()
        viewModel.join()
        assertTrue(viewModel.state.value.joining)
        viewModel.join()
        cloud.hold!!.complete(Unit)

        assertEquals(listOf("GET projects/trip", "GET projects/trip/bills"), cloud.requests)
    }

    @Test
    fun offersUsedAndLoggedInAccountsOnce() = runTest {
        cloud.joinByAccount()
        val used = FakeNextcloud.ACCOUNT
        val other = NextcloudAccount("Anna@home.example.com", "https://home.example.com")
        val viewModel = JoinProjectViewModel(
            cloud.repository,
            loggedInAccounts = flowOf(listOf(used, other)),
            accountInfo = { name -> if (name == used.name) AccountInfo(used, "kai", loggedIn = true) else null },
        )

        val accounts = viewModel.recentAccounts.first { it.isNotEmpty() }

        assertEquals(
            listOf(RecentAccount(other, userId = null, loggedIn = false), RecentAccount(used, userId = "kai", loggedIn = true)),
            accounts,
        )
        assertEquals("Anna" to "home.example.com", accounts.first().let { it.user to it.host })
    }

    @Test
    fun accountNamesMayBeEmailAddresses() {
        fun user(name: String) = RecentAccount(NextcloudAccount(name, "https://cloud.example.com"), null, false).user
        assertEquals("kai@mail.example", user("kai@mail.example@cloud.example.com"))
        assertEquals("kai", user("kai@old.example.com"))
    }
}
