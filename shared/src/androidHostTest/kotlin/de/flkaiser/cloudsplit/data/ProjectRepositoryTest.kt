package de.flkaiser.cloudsplit.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import de.flkaiser.cloudsplit.api.CospendApi
import de.flkaiser.cloudsplit.api.Fixtures
import de.flkaiser.cloudsplit.api.createCospendHttpClient
import de.flkaiser.cloudsplit.db.CloudsplitDatabase
import de.flkaiser.cloudsplit.domain.Transfer
import de.flkaiser.cloudsplit.link.ProjectLink
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ProjectRepositoryTest {

    private val link = ProjectLink("https://cloud.example.com", "trip", "secret")

    // Alice paid 30 for Alice and Bob; Bob paid 60 for everyone (Carol has weight 2).
    private var billsResponse = Fixtures.bills(
        1700000100, listOf(10, 11),
        Fixtures.bill(10, 30.0, payer = 1, owers = listOf(1, 2), what = "Pizza"),
        Fixtures.bill(11, 60.0, payer = 2, owers = listOf(1, 2, 3), what = "Hotel"),
    )
    private val requestedUrls = mutableListOf<String>()

    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties().apply { put("foreign_keys", "true") })
        .also { CloudsplitDatabase.Schema.create(it) }

    private val repository = ProjectRepository(
        db = CloudsplitDatabase(driver),
        api = CospendApi(createCospendHttpClient(MockEngine { request ->
            requestedUrls += request.url.toString()
            val body = if (request.url.encodedPath.endsWith("/bills")) billsResponse else Fixtures.projectInfo()
            respond(body, headers = headersOf("Content-Type", "application/json"))
        })),
        ioDispatcher = Dispatchers.Unconfined,
        clock = { 1234L },
    )

    @Test
    fun joinStoresProjectMembersAndBills() = runTest {
        val id = repository.join(link)

        val summary = repository.observeProjects().first().single()
        assertEquals("Trip", summary.name)
        assertEquals("€", summary.currencyName)
        assertEquals(2, summary.memberCount) // Carol is deactivated
        assertEquals(2, summary.billCount)
        assertEquals(90.0, summary.totalSpent)
        assertEquals(1234L, summary.lastSyncedAt)

        val bills = repository.observeBills(id).first()
        assertEquals(listOf("Hotel", "Pizza"), bills.map { it.what })
        assertEquals("Bob", bills[0].payerName)
        assertEquals(3, bills[0].owerCount)
        assertEquals("🍕", bills[0].categoryIcon)
        assertEquals("#ff0010", bills[1].payerColor)

        val balances = repository.observeBalances(id).first()
        assertEquals(
            listOf("Bob" to 3000L, "Alice" to 0L, "Carol" to -3000L),
            balances.members.map { it.name to it.balanceCents },
        )
        val bob = balances.members[0].memberId
        val carol = balances.members[2].memberId
        assertEquals(listOf(Transfer(carol, bob, 3000)), balances.settlement)
    }

    @Test
    fun joiningTwiceFails() = runTest {
        val id = repository.join(link)
        val e = assertFailsWith<AlreadyJoinedException> { repository.join(link.copy(password = "other")) }
        assertEquals(id, e.projectId)
    }

    @Test
    fun refreshAppliesIncrementalChanges() = runTest {
        val id = repository.join(link)
        // Server side: Pizza got more expensive, Hotel was deleted, Taxi is new.
        billsResponse = Fixtures.bills(
            1700000200, listOf(10, 12),
            Fixtures.bill(10, 40.0, payer = 1, owers = listOf(1, 2), what = "Pizza"),
            Fixtures.bill(12, 8.0, payer = 2, owers = listOf(2), what = "Taxi"),
        )
        repository.refresh(id)

        assertTrue(requestedUrls.last().endsWith("/bills?lastChanged=1700000100"), requestedUrls.last())
        val bills = repository.observeBills(id).first()
        assertEquals(listOf("Taxi" to 8.0, "Pizza" to 40.0), bills.map { it.what to it.amount })
    }

    @Test
    fun billsDeletedOnServerAreRemoved() = runTest {
        val id = repository.join(link)
        billsResponse = Fixtures.bills(1700000200, listOf(10), Fixtures.bill(11, 60.0, 2, listOf(1, 2, 3), deleted = 1))
        repository.refresh(id)
        assertEquals(listOf("Pizza"), repository.observeBills(id).first().map { it.what })
    }

    @Test
    fun leaveRemovesEverything() = runTest {
        val id = repository.join(link)
        repository.leave(id)
        assertTrue(repository.observeProjects().first().isEmpty())
        assertTrue(repository.observeBills(id).first().isEmpty())
        assertTrue(repository.observeBalances(id).first().members.isEmpty())
    }
}
