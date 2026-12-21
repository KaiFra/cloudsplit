package de.flkaiser.cloudsplit.ui.project

import de.flkaiser.cloudsplit.api.CospendException
import de.flkaiser.cloudsplit.testing.FakeNextcloud
import de.flkaiser.cloudsplit.testing.MainDispatcherRule
import de.flkaiser.cloudsplit.testing.ServerBill
import de.flkaiser.cloudsplit.testing.collected
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TrashViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    private val cloud = FakeNextcloud(main.dispatcher)
    private val pizza = ServerBill(10, "Pizza", 30.0, payer = 1, owers = listOf(1, 2), categoryId = 5)
    private val taxi = ServerBill(11, "Taxi", 8.0, payer = 2, owers = listOf(2))

    private fun TrashViewModel.billNames() = state.value.bills!!.map { it.what }

    /** Deletes the bill on this device, without uploading that. */
    private suspend fun deleteLocally(projectId: Long, what: String) {
        val bill = cloud.repository.observeBills(projectId).first().single { it.what == what }
        cloud.repository.deleteBill(bill.id)
    }

    @Test
    fun listsBillsNewestFirst() = runTest {
        cloud.project.bills += listOf(pizza.copy(inTrash = true), taxi.copy(inTrash = true), ServerBill(12, "Hotel", 60.0, 1, listOf(1)))

        val viewModel = TrashViewModel(cloud.joinByLink(), cloud.repository)

        assertEquals(listOf("Taxi", "Pizza"), viewModel.billNames())
        assertEquals("Bob", viewModel.state.value.bills!!.first().payerName)
        assertEquals("🍕", viewModel.state.value.bills!!.last().categoryIcon)
        assertFalse(viewModel.state.value.loading)
    }

    @Test
    fun uploadsDeletionsBeforeLoading() = runTest {
        cloud.project.bills += pizza
        val id = cloud.joinByLink()
        deleteLocally(id, "Pizza")

        val viewModel = TrashViewModel(id, cloud.repository)

        assertEquals(listOf("Pizza"), cloud.project.trash.map { it.what })
        assertFalse(viewModel.state.value.bills!!.single().pending)
    }

    @Test
    fun showsWhyLoadingFailedAndRecovers() = runTest {
        cloud.project.bills += pizza.copy(inTrash = true)
        val id = cloud.joinByLink()
        cloud.failWith = { FakeNextcloud.OFFLINE }

        val viewModel = TrashViewModel(id, cloud.repository)
        assertNull(viewModel.state.value.bills)
        assertFalse(viewModel.state.value.loading)
        assertEquals(CospendException.Kind.Network, (viewModel.state.value.loadError as CospendException).kind)

        cloud.failWith = { null }
        viewModel.load()
        assertEquals(listOf("Pizza"), viewModel.billNames())
        assertNull(viewModel.state.value.loadError)
    }

    @Test
    fun restoresABillFromTheServer() = runTest {
        cloud.project.bills += pizza.copy(inTrash = true)
        val id = cloud.joinByLink()
        val viewModel = TrashViewModel(id, cloud.repository)
        val events = collected(viewModel.events)

        viewModel.restore(viewModel.state.value.bills!!.single())

        assertEquals(listOf(TrashEvent.Restored), events)
        assertEquals(emptyList<String>(), viewModel.billNames())
        assertEquals(listOf(pizza), cloud.project.activeBills)
        assertEquals(listOf("Pizza"), cloud.repository.observeBills(id).first().map { it.what })
    }

    @Test
    fun restoresADeletionThatCouldNotBeUploaded() = runTest {
        cloud.project.bills += pizza
        val id = cloud.joinByLink()
        deleteLocally(id, "Pizza")
        cloud.failWith = { if (it.startsWith("DELETE")) 500 else null }
        val viewModel = TrashViewModel(id, cloud.repository)
        val events = collected(viewModel.events)
        val bill = viewModel.state.value.bills!!.single()
        assertTrue(bill.pending)

        viewModel.restore(bill)

        assertEquals(listOf(TrashEvent.Restored), events)
        assertEquals(emptyList<String>(), viewModel.billNames())
        val restored = cloud.repository.observeBills(id).first().single()
        assertFalse("Uploaded right away", restored.pending)
        assertEquals(listOf(pizza), cloud.project.bills)
    }

    @Test
    fun deletesOneBillForGood() = runTest {
        cloud.project.bills += listOf(pizza.copy(inTrash = true), taxi.copy(inTrash = true))
        val viewModel = TrashViewModel(cloud.joinByLink(), cloud.repository)
        val events = collected(viewModel.events)

        viewModel.deleteForever(viewModel.state.value.bills!!.single { it.what == "Pizza" })

        assertEquals(listOf("Taxi"), viewModel.billNames())
        assertEquals(listOf("Taxi"), cloud.project.bills.map { it.what })
        assertTrue(events.isEmpty())
    }

    @Test
    fun emptiesTheTrash() = runTest {
        cloud.project.bills += listOf(pizza.copy(inTrash = true), taxi)
        val viewModel = TrashViewModel(cloud.joinByLink(), cloud.repository)

        viewModel.emptyTrash()

        assertEquals(emptyList<String>(), viewModel.billNames())
        assertEquals(listOf(taxi), cloud.project.bills)
    }

    @Test
    fun tellsWhyAChangeFailedAndKeepsTheList() = runTest {
        cloud.project.bills += pizza.copy(inTrash = true)
        val viewModel = TrashViewModel(cloud.joinByLink(), cloud.repository)
        val events = collected(viewModel.events)
        cloud.failWith = { if (it.startsWith("GET")) null else 403 }

        viewModel.emptyTrash()

        val error = (events.single() as TrashEvent.Failed).error as CospendException
        assertEquals(CospendException.Kind.Unauthorized, error.kind)
        assertEquals(listOf("Pizza"), viewModel.billNames())
        assertFalse(viewModel.state.value.loading)
    }

    @Test
    fun ignoresChangesWhileOneIsRunning() = runTest {
        cloud.project.bills += pizza.copy(inTrash = true)
        val viewModel = TrashViewModel(cloud.joinByLink(), cloud.repository)
        cloud.requests.clear()
        cloud.hold = CompletableDeferred()

        viewModel.deleteForever(viewModel.state.value.bills!!.single())
        assertTrue(viewModel.state.value.loading)
        viewModel.emptyTrash()
        cloud.hold!!.complete(Unit)

        assertEquals(listOf("DELETE projects/trip/bills/10", "GET projects/trip/bills"), cloud.requests)
        assertFalse(viewModel.state.value.loading)
    }
}
