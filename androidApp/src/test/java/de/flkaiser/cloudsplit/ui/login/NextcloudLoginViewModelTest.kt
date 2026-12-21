package de.flkaiser.cloudsplit.ui.login

import android.app.Application
import de.flkaiser.cloudsplit.api.AppPasswordLogin
import de.flkaiser.cloudsplit.api.CospendException
import de.flkaiser.cloudsplit.api.NextcloudLogin
import de.flkaiser.cloudsplit.nextcloud.AppPasswordLogins
import de.flkaiser.cloudsplit.testing.FakeAndroidKeyStore
import de.flkaiser.cloudsplit.testing.FakeNextcloud
import de.flkaiser.cloudsplit.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class NextcloudLoginViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    private val cloud = FakeNextcloud(main.dispatcher)
    private lateinit var logins: AppPasswordLogins

    @Before
    fun setUp() {
        FakeAndroidKeyStore.install()
        logins = AppPasswordLogins(RuntimeEnvironment.getApplication())
    }

    private fun TestScope.open() =
        NextcloudLoginViewModel(NextcloudLogin(cloud.client), logins, main.appScope, testScheduler.timeSource)

    private fun polls() = cloud.requests.count { it.endsWith("poll") }
    private fun failPolls(status: Int?) {
        cloud.failWith = { if (it.endsWith("poll")) status else null }
    }

    @Test
    fun checksTheServerAddress() = runTest {
        val viewModel = open()
        assertFalse(viewModel.state.value.canStart)
        assertFalse("Nothing typed yet", viewModel.state.value.serverInvalid)

        viewModel.setServer("cloud")
        assertTrue(viewModel.state.value.serverInvalid)
        viewModel.start()
        assertEquals(emptyList<String>(), cloud.requests)

        viewModel.setServer("cloud.example.com")
        assertTrue(viewModel.state.value.canStart)
    }

    @Test
    fun logsInThroughTheBrowser() = runTest {
        val viewModel = open()
        viewModel.setServer("cloud.example.com")

        viewModel.start()
        val step = viewModel.state.value.step as LoginStep.Browser
        assertEquals(FakeNextcloud.LOGIN_PAGE, step.flow.loginUrl)
        assertFalse(viewModel.state.value.pageOpened)
        viewModel.onPageOpened()
        assertTrue(viewModel.state.value.pageOpened)

        advanceTimeBy(10_000)
        assertEquals("Still waiting for the user", step, viewModel.state.value.step)

        cloud.loginResult = "kai" to "app-password"
        advanceTimeBy(2_001)

        assertEquals(LoginStep.Done("kai@cloud.example.com"), viewModel.state.value.step)
        val saved = AppPasswordLogin(FakeNextcloud.SERVER, "kai", "app-password", userId = "kai")
        assertEquals(saved, logins.get("kai@cloud.example.com"))
        assertEquals("Survives a restart", saved, AppPasswordLogins(RuntimeEnvironment.getApplication()).get("kai@cloud.example.com"))
    }

    @Test
    fun loggingInAgainRevokesTheOldPassword() = runTest {
        logins.save(AppPasswordLogin(FakeNextcloud.SERVER, "kai", "old", userId = "kai"))
        cloud.loginResult = "kai" to "new"
        val viewModel = open()
        viewModel.setServer("cloud.example.com")

        viewModel.start()
        advanceTimeBy(2_001)

        assertEquals("new", logins.logins.value.single().appPassword)
        assertEquals("DELETE ocs/v2.php/core/apppassword", cloud.requests.last())
    }

    @Test
    fun showsWhyTheLoginCouldNotStart() = runTest {
        cloud.failWith = { 404 }
        val viewModel = open()
        viewModel.setServer("cloud.example.com")

        viewModel.start()

        assertEquals(LoginStep.Server, viewModel.state.value.step)
        val error = viewModel.state.value.error as LoginError.Failed
        assertEquals(CospendException.Kind.NotFound, (error.cause as CospendException).kind)
        assertTrue("Can try again", viewModel.state.value.canStart)

        viewModel.dismissError()
        assertNull(viewModel.state.value.error)
    }

    @Test
    fun keepsWaitingWithoutAConnection() = runTest {
        val viewModel = open()
        viewModel.setServer("cloud.example.com")
        viewModel.start()

        failPolls(FakeNextcloud.OFFLINE)
        advanceTimeBy(6_001)
        assertEquals(3, polls())
        assertTrue(viewModel.state.value.step is LoginStep.Browser)

        failPolls(null)
        cloud.loginResult = "kai" to "app-password"
        advanceTimeBy(2_000)
        assertTrue(viewModel.state.value.step is LoginStep.Done)
    }

    @Test
    fun asksLessOftenWhenThrottled() = runTest {
        val viewModel = open()
        viewModel.setServer("cloud.example.com")
        viewModel.start()

        failPolls(429)
        // After 2 s, then 4, 8, 16, and never more than 30 s apart.
        advanceTimeBy(30_001)
        assertEquals(4, polls())
        advanceTimeBy(60_000)
        assertEquals(6, polls())
        assertTrue(viewModel.state.value.step is LoginStep.Browser)
    }

    @Test
    fun givesUpOnOtherErrors() = runTest {
        val viewModel = open()
        viewModel.setServer("cloud.example.com")
        viewModel.start()

        failPolls(500)
        advanceTimeBy(60_000)

        assertEquals(1, polls())
        assertEquals(LoginStep.Server, viewModel.state.value.step)
        assertTrue(viewModel.state.value.error is LoginError.Failed)
    }

    @Test
    fun timesOutAfterTwentyMinutes() = runTest {
        val viewModel = open()
        viewModel.setServer("cloud.example.com")
        viewModel.start()

        advanceTimeBy(19 * 60_000)
        assertTrue(viewModel.state.value.step is LoginStep.Browser)
        advanceTimeBy(60_001)

        assertEquals(LoginStep.Server, viewModel.state.value.step)
        assertEquals(LoginError.TimedOut, viewModel.state.value.error)
        assertEquals(20 * 60_000L + 1, currentTime)
    }

    @Test
    fun cancellingStopsAsking() = runTest {
        val viewModel = open()
        viewModel.setServer("cloud.example.com")
        viewModel.start()

        viewModel.cancel()
        cloud.loginResult = "kai" to "app-password"
        advanceTimeBy(60_000)

        assertEquals(0, polls())
        assertEquals(LoginStep.Server, viewModel.state.value.step)
        assertNull(viewModel.state.value.error)
        assertTrue(logins.logins.value.isEmpty())
    }
}
