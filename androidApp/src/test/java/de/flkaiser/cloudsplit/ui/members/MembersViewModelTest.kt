package de.flkaiser.cloudsplit.ui.members

import de.flkaiser.cloudsplit.api.CospendException
import de.flkaiser.cloudsplit.data.MemberDraft
import de.flkaiser.cloudsplit.data.NextcloudUser
import de.flkaiser.cloudsplit.testing.FakeNextcloud
import de.flkaiser.cloudsplit.testing.MainDispatcherRule
import de.flkaiser.cloudsplit.testing.collected
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MembersViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    private val cloud = FakeNextcloud(main.dispatcher)

    private fun TestScope.open(projectId: Long, ownUserId: String? = null) =
        MembersViewModel(projectId, cloud.repository, ownUserId = { ownUserId }).also {
            collected(it.project)
            collected(it.members)
            collected(it.userSuggestions)
        }

    /** Types into the name field and waits until typing counts as finished. */
    private fun TestScope.type(viewModel: MembersViewModel, text: String) {
        viewModel.searchUsers(text)
        advanceTimeBy(301)
    }

    private fun MembersViewModel.names() = members.value!!.map { it.name }
    private fun searches() = cloud.requests.count { "autocomplete" in it }

    @Test
    fun addsChangesAndRemovesMembers() = runTest {
        val viewModel = open(cloud.joinByLink())
        assertEquals("Deactivated ones too", listOf("Alice", "Bob", "Carol"), viewModel.names())

        viewModel.add(MemberDraft("Dave", weight = 1.5))
        assertEquals(listOf("Alice", "Bob", "Carol", "Dave"), viewModel.names())
        assertEquals(1.5, cloud.project.members.last().weight, 0.0)

        val dave = viewModel.members.value!!.last()
        viewModel.edit(dave.id, MemberDraft("David", weight = 1.0, activated = false))
        assertEquals("David", viewModel.members.value!!.last().name)
        assertFalse(viewModel.members.value!!.last().activated)

        viewModel.remove(dave.id)
        assertEquals(listOf("Alice", "Bob", "Carol"), viewModel.names())
        assertFalse(viewModel.busy.value)
    }

    @Test
    fun refreshShowsMembersAddedElsewhere() = runTest {
        val viewModel = open(cloud.joinByLink())
        cloud.project.members.removeAll { it.name == "Carol" }

        viewModel.refresh()

        assertEquals(listOf("Alice", "Bob"), viewModel.names())
    }

    @Test
    fun oneChangeAtATime() = runTest {
        val viewModel = open(cloud.joinByLink())
        cloud.hold = CompletableDeferred()

        viewModel.add(MemberDraft("Dave", 1.0))
        assertTrue(viewModel.busy.value)
        viewModel.add(MemberDraft("Eve", 1.0))
        cloud.hold!!.complete(Unit)

        assertFalse(viewModel.busy.value)
        assertEquals(listOf("Alice", "Bob", "Carol", "Dave"), viewModel.names())
    }

    @Test
    fun tellsWhyAChangeFailed() = runTest {
        val viewModel = open(cloud.joinByLink())
        val errors = collected(viewModel.errors)
        cloud.failWith = { 400 }

        viewModel.add(MemberDraft("Alice", 1.0))

        assertEquals(CospendException.Kind.Rejected, (errors.single() as CospendException).kind)
        assertFalse(viewModel.busy.value)
        assertEquals(listOf("Alice", "Bob", "Carol"), viewModel.names())
    }

    @Test
    fun suggestsUsersOnceTypingPauses() = runTest {
        cloud.users += mapOf("lisa" to "Lisa L.", "tom" to "Tom T.")
        val viewModel = open(cloud.joinByAccount())

        viewModel.searchUsers("l")
        advanceTimeBy(200)
        viewModel.searchUsers("li")
        advanceTimeBy(200)
        assertEquals(0, searches())
        advanceTimeBy(101)

        assertEquals(1, searches())
        assertEquals(listOf(NextcloudUser("lisa", "Lisa L.")), viewModel.userSuggestions.value)

        type(viewModel, " ")
        assertEquals(emptyList<NextcloudUser>(), viewModel.userSuggestions.value)
        assertEquals(1, searches())
    }

    @Test
    fun suggestsTheUserThemselvesFirst() = runTest {
        // Nextcloud's search usually leaves them out; if not, they still show only once.
        cloud.users += mapOf("kaiser" to "Karl Kaiser", "kai" to "Kai K.")
        val viewModel = open(cloud.joinByAccount(), ownUserId = "kai")

        type(viewModel, "KA")
        assertEquals(listOf("kai", "kaiser"), viewModel.userSuggestions.value.map { it.id })

        type(viewModel, "karl")
        assertEquals(listOf("kaiser"), viewModel.userSuggestions.value.map { it.id })
    }

    @Test
    fun projectsJoinedByLinkHaveNoSuggestions() = runTest {
        cloud.users += "lisa" to "Lisa L."
        val viewModel = open(cloud.joinByLink())

        type(viewModel, "lisa")

        assertEquals(emptyList<NextcloudUser>(), viewModel.userSuggestions.value)
        assertEquals(0, searches())
    }

    @Test
    fun reportsAFailingSearchOnlyOnceUntilItWorksAgain() = runTest {
        cloud.users += "lisa" to "Lisa L."
        val viewModel = open(cloud.joinByAccount())
        val errors = collected(viewModel.errors)

        cloud.failWith = { FakeNextcloud.OFFLINE }
        type(viewModel, "l")
        type(viewModel, "li")
        assertEquals(1, errors.size)

        cloud.failWith = { null }
        type(viewModel, "lis")
        assertEquals(1, viewModel.userSuggestions.value.size)

        cloud.failWith = { FakeNextcloud.OFFLINE }
        type(viewModel, "lisa")
        assertEquals(2, errors.size)
        assertEquals(emptyList<NextcloudUser>(), viewModel.userSuggestions.value)
    }
}
