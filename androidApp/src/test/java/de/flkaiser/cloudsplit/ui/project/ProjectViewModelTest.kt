package de.flkaiser.cloudsplit.ui.project

import de.flkaiser.cloudsplit.api.CospendException
import de.flkaiser.cloudsplit.data.BillFilter
import de.flkaiser.cloudsplit.data.REIMBURSEMENT_CATEGORY_ID
import de.flkaiser.cloudsplit.testing.FakeNextcloud
import de.flkaiser.cloudsplit.testing.MainDispatcherRule
import de.flkaiser.cloudsplit.testing.ServerBill
import de.flkaiser.cloudsplit.testing.collected
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class ProjectViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    private val cloud = FakeNextcloud(main.dispatcher)
    private val pizza = ServerBill(10, "Pizza", 30.0, payer = 1, owers = listOf(1, 2), categoryId = 5)
    private val hotel = ServerBill(11, "Hotel", 60.0, payer = 2, owers = listOf(1, 2))

    /** Opens the joined project's screen. */
    private fun TestScope.open(projectId: Long) = ProjectViewModel(projectId, cloud.repository).also {
        collected(it.project)
        collected(it.bills)
        collected(it.balances)
        collected(it.statistics)
    }

    private fun ProjectViewModel.billNames() = bills.value!!.map { it.what }

    @Test
    fun syncsWhenOpened() = runTest {
        val id = cloud.joinByLink()
        cloud.project.bills += pizza
        cloud.project.name = "Trip to Rome"

        val viewModel = open(id)

        assertEquals("Trip to Rome", viewModel.project.value!!.name)
        assertEquals(listOf("Pizza"), viewModel.billNames())
        assertEquals(SyncUiState(), viewModel.sync.value)
        assertEquals(
            mapOf("Alice" to 1500L, "Bob" to -1500L),
            viewModel.balances.value!!.members.associate { it.name to it.balanceCents },
        )
    }

    @Test
    fun refreshRunsOnlyOnceAtATime() = runTest {
        val id = cloud.joinByLink()
        val viewModel = open(id)
        cloud.requests.clear()
        cloud.hold = CompletableDeferred()

        viewModel.refresh()
        viewModel.refresh()

        assertTrue(viewModel.sync.value.refreshing)
        cloud.hold!!.complete(Unit)
        assertFalse(viewModel.sync.value.refreshing)
        assertEquals(listOf("GET projects/trip", "GET projects/trip/bills"), cloud.requests)
    }

    @Test
    fun failedRefreshKeepsTheBillsAndShowsWhyUntilDismissed() = runTest {
        cloud.project.bills += pizza
        val id = cloud.joinByLink()
        cloud.failWith = { FakeNextcloud.OFFLINE }

        val viewModel = open(id)

        assertEquals(CospendException.Kind.Network, (viewModel.sync.value.error as CospendException).kind)
        assertFalse(viewModel.sync.value.refreshing)
        assertEquals(listOf("Pizza"), viewModel.billNames())

        viewModel.dismissError()
        assertNull(viewModel.sync.value.error)

        cloud.failWith = { 401 }
        viewModel.refresh()
        assertEquals(CospendException.Kind.Unauthorized, (viewModel.sync.value.error as CospendException).kind)

        cloud.failWith = { null }
        viewModel.refresh()
        assertNull("A sync that works clears the error", viewModel.sync.value.error)
    }

    @Test
    fun undoesADeletionThatWasNotUploaded() = runTest {
        cloud.project.bills += pizza
        val viewModel = open(cloud.joinByLink())
        val deleted = cloud.repository.deleteBill(viewModel.bills.value!!.single().id)!!
        assertEquals(emptyList<String>(), viewModel.billNames())

        viewModel.undoDelete(deleted)

        assertEquals(listOf("Pizza"), viewModel.billNames())
        assertFalse("Uploaded as unchanged", viewModel.bills.value!!.single().pending)
        assertEquals(listOf(pizza), cloud.project.bills)
    }

    @Test
    fun undoesADeletionFromTheServersTrashBin() = runTest {
        cloud.project.bills += pizza
        val viewModel = open(cloud.joinByLink())
        val deleted = cloud.repository.deleteBill(viewModel.bills.value!!.single().id)!!
        viewModel.refresh()
        assertEquals(1, cloud.project.trash.size)

        viewModel.undoDelete(deleted)

        assertEquals(listOf("Pizza"), viewModel.billNames())
        assertEquals(listOf(pizza), cloud.project.activeBills)
        assertEquals(SyncUiState(), viewModel.sync.value)
    }

    @Test
    fun showsWhyADeletionCouldNotBeUndone() = runTest {
        cloud.project.bills += pizza
        val viewModel = open(cloud.joinByLink())
        val deleted = cloud.repository.deleteBill(viewModel.bills.value!!.single().id)!!
        viewModel.refresh()
        cloud.failWith = { if (it.startsWith("PUT")) 403 else null }
        cloud.requests.clear()

        viewModel.undoDelete(deleted)

        assertEquals(CospendException.Kind.Unauthorized, (viewModel.sync.value.error as CospendException).kind)
        assertFalse(viewModel.sync.value.refreshing)
        assertEquals("No refresh that would hide the error", listOf("PUT projects/trip/bills/10"), cloud.requests)
        assertEquals(emptyList<String>(), viewModel.billNames())
    }

    @Test
    fun recordsSettlementAsReimbursementAndUploadsIt() = runTest {
        cloud.project.bills += pizza
        val viewModel = open(cloud.joinByLink())

        viewModel.recordSettlement(viewModel.balances.value!!.settlement, "Settled up")

        val payment = cloud.project.bills.single { it.id != pizza.id }
        assertEquals("Settled up", payment.what)
        assertEquals(15.0, payment.amount, 0.0)
        assertEquals("Bob pays Alice", 2L to listOf(1L), payment.payer to payment.owers)
        assertEquals(REIMBURSEMENT_CATEGORY_ID, payment.categoryId)
        assertTrue(viewModel.balances.value!!.members.all { it.balanceCents == 0L })
        assertTrue(viewModel.balances.value!!.settlement.isEmpty())
        assertEquals("Paying back isn't spending", 3000L, viewModel.statistics.value!!.totalCents)
    }

    @Test
    fun statisticsGroupSpendingByMonth() = runTest {
        fun day(month: Int) = LocalDate.of(2026, month, 15).atTime(12, 0).toEpochSecond(ZoneOffset.UTC)
        cloud.project.bills += listOf(
            pizza.copy(timestamp = day(5)),
            hotel.copy(timestamp = day(5)),
            ServerBill(12, "Taxi", 8.0, payer = 1, owers = listOf(1), timestamp = day(6)),
        )

        val statistics = open(cloud.joinByLink()).statistics.value!!

        assertEquals(9800L, statistics.totalCents)
        assertEquals("Newest first", listOf(800L, 9000L), statistics.months.map { it.totalCents })
        assertEquals(
            mapOf("Food" to 3000L, null to 6800L),
            statistics.categories.associate { it.name to it.totalCents },
        )
    }

    @Test
    fun keepsTheBillFilterUntilTheSearchIsClosed() = runTest {
        val viewModel = open(cloud.joinByLink())
        assertNull(viewModel.billFilter.value)

        val filter = BillFilter()
        viewModel.setBillFilter(filter)
        assertEquals(filter, viewModel.billFilter.value)

        viewModel.setBillFilter(null)
        assertNull(viewModel.billFilter.value)
    }

    @Test
    fun leavingRemovesTheProjectOnlyFromThisDevice() = runTest {
        cloud.project.bills += pizza
        val viewModel = open(cloud.joinByLink())
        cloud.requests.clear()

        viewModel.leave()

        assertTrue(viewModel.sync.value.left)
        assertNull(viewModel.project.value)
        assertTrue(cloud.repository.observeProjects().first().isEmpty())
        assertEquals(emptyList<String>(), cloud.requests)
    }

    @Test
    fun adminsRenameAndArchiveForEveryone() = runTest {
        val viewModel = open(cloud.joinByAccount())

        viewModel.rename("Rome")
        assertEquals("Rome", cloud.project.name)
        assertEquals("Rome", viewModel.project.value!!.name)

        viewModel.setArchived(true)
        assertTrue(cloud.project.archived)
        assertTrue(viewModel.project.value!!.archived)
        viewModel.setArchived(false)
        assertFalse(cloud.project.archived)
        assertFalse(viewModel.project.value!!.archived)
        assertEquals(SyncUiState(), viewModel.sync.value)
    }

    @Test
    fun othersArchiveOnTheirDevice() = runTest {
        cloud.project.accessLevel = 2
        val viewModel = open(cloud.joinByLink())

        viewModel.setArchived(true)

        assertTrue(viewModel.project.value!!.archivedHere)
        assertFalse(cloud.project.archived)
    }

    @Test
    fun deletingForEveryoneClosesTheProject() = runTest {
        val viewModel = open(cloud.joinByLink())
        cloud.failWith = { FakeNextcloud.OFFLINE }
        viewModel.deleteForEveryone()
        assertFalse(viewModel.sync.value.left)
        assertEquals(CospendException.Kind.Network, (viewModel.sync.value.error as CospendException).kind)
        assertEquals(1, cloud.repository.projectIds().size)

        cloud.failWith = { null }
        viewModel.deleteForEveryone()
        assertTrue(viewModel.sync.value.left)
        assertTrue(cloud.projects.isEmpty())
        assertTrue(cloud.repository.projectIds().isEmpty())
    }

    @Test
    fun statisticsCountTheChosenPeriod() = runTest {
        cloud.project.bills += listOf(pizza, hotel.copy(timestamp = pizza.timestamp + 40 * 86_400))
        val viewModel = open(cloud.joinByLink())
        assertEquals(9000, viewModel.statistics.value!!.totalCents)

        viewModel.setStatsPeriod(StatsPeriod.Custom(pizza.timestamp - 86_400, pizza.timestamp + 86_400))
        assertEquals(3000, viewModel.statistics.value!!.totalCents)
        assertEquals(listOf(3000L), viewModel.statistics.value!!.days.map { it.totalCents })

        viewModel.setStatsPeriod(StatsPeriod.All)
        assertEquals(2, viewModel.statistics.value!!.billCount)
    }

    @Test
    fun periodsCoverWholeDays() {
        val today = LocalDate.of(2026, 1, 15)
        fun days(period: StatsPeriod) = period.days(today, ZoneOffset.UTC)
        assertNull(days(StatsPeriod.All))
        assertEquals(LocalDate.of(2026, 1, 1) to LocalDate.of(2026, 1, 31), days(StatsPeriod.ThisMonth))
        assertEquals(LocalDate.of(2025, 12, 1) to LocalDate.of(2025, 12, 31), days(StatsPeriod.LastMonth))
        assertEquals(LocalDate.of(2026, 1, 1) to LocalDate.of(2026, 12, 31), days(StatsPeriod.ThisYear))
        val range = StatsPeriod.Custom(0, 2 * 86_400)
        assertEquals(LocalDate.of(1970, 1, 1) to LocalDate.of(1970, 1, 2), days(range))
        assertEquals(0L..172_799L, range.timestamps(today, ZoneOffset.UTC))
    }
}
