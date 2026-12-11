package de.flkaiser.cloudsplit.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import de.flkaiser.cloudsplit.api.CospendApi
import de.flkaiser.cloudsplit.api.CospendException
import de.flkaiser.cloudsplit.api.Fixtures
import de.flkaiser.cloudsplit.api.createCospendHttpClient
import de.flkaiser.cloudsplit.db.CloudsplitDatabase
import de.flkaiser.cloudsplit.domain.BillRepeat
import de.flkaiser.cloudsplit.domain.CivilDate
import de.flkaiser.cloudsplit.domain.RepeatFrequency
import de.flkaiser.cloudsplit.domain.Transfer
import de.flkaiser.cloudsplit.link.ProjectLink
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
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
    /** Bill writes as "METHOD path-after-password body". */
    private val writes = mutableListOf<String>()
    private var nextBillId = 100L
    private var rejectWrites = false
    /** Answer of the bill repetition endpoint: the copies it created. */
    private var repeatResponse = "[]"
    /** Bills the server lists once the repetition endpoint was called. */
    private var billsAfterRepeat: String? = null

    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties().apply { put("foreign_keys", "true") })
        .also { CloudsplitDatabase.Schema.create(it) }

    private val repository = ProjectRepository(
        db = CloudsplitDatabase(driver),
        api = CospendApi(createCospendHttpClient(MockEngine { request ->
            requestedUrls += request.url.toString()
            val json = headersOf("Content-Type", "application/json")
            if (request.method != HttpMethod.Get) {
                val path = request.url.encodedPath.substringAfter("/secret/")
                writes += "${request.method.value} $path ${(request.body as? TextContent)?.text.orEmpty()}".trim()
                if (rejectWrites) {
                    return@MockEngine respond(Fixtures.ocs("""{"message":"Not a valid choice"}"""), HttpStatusCode.BadRequest, json)
                }
                val data = if (request.method == HttpMethod.Post) "${nextBillId++}" else "\"\""
                return@MockEngine respond(Fixtures.ocs(data), headers = json)
            }
            val path = request.url.encodedPath
            val body = when {
                path.endsWith("/bills") -> billsResponse
                path.endsWith("/repeat") -> {
                    billsAfterRepeat?.let { billsResponse = it }
                    Fixtures.ocs(repeatResponse)
                }
                else -> Fixtures.projectInfo(paymentModes = Fixtures.PAYMENT_MODES)
            }
            respond(body, headers = json)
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
        assertEquals(listOf(NamedTransfer("Carol", "Bob", 3000)), summary.settlement)
        assertEquals(1234L, summary.lastSyncedAt)

        val bills = repository.observeBills(id).first()
        assertEquals(listOf("Hotel", "Pizza"), bills.map { it.what })
        assertEquals("Bob", bills[0].payerName)
        assertEquals(3, bills[0].owerCount)
        assertEquals("🍕", bills[0].categoryIcon)
        assertEquals("#ff0010", bills[1].payerColor)
        assertEquals(5L, bills[0].categoryId)
        assertEquals("Food", bills[0].categoryName)
        assertTrue(bills[0].payerId != bills[1].payerId)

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
    fun backgroundSyncReportsNewBills() = runTest {
        val id = repository.join(link)
        // Pizza changed, Taxi is new: only Taxi is reported.
        billsResponse = Fixtures.bills(
            1700000200, listOf(10, 11, 12),
            Fixtures.bill(10, 40.0, payer = 1, owers = listOf(1, 2), what = "Pizza"),
            Fixtures.bill(12, 8.0, payer = 2, owers = listOf(2), what = "Taxi"),
        )
        val result = repository.syncInBackground(id)!!

        assertEquals("Trip", result.projectName)
        assertEquals(listOf(NewBill("Taxi", 8.0, "Bob")), result.newBills)
        assertEquals(listOf("Taxi", "Hotel", "Pizza"), repository.observeBills(id).first().map { it.what })
    }

    @Test
    fun backgroundSyncWithoutChangesNeedsOneRequest() = runTest {
        val id = repository.join(link)
        requestedUrls.clear()
        billsResponse = Fixtures.bills(1700000200, listOf(10, 11))

        val result = repository.syncInBackground(id)!!

        assertTrue(result.newBills.isEmpty())
        assertEquals(1, requestedUrls.size, requestedUrls.toString())
        assertTrue(requestedUrls.single().endsWith("/bills?lastChanged=1700000100"))
    }

    @Test
    fun backgroundSyncFetchesProjectWhenBillWasDeleted() = runTest {
        val id = repository.join(link)
        requestedUrls.clear()
        billsResponse = Fixtures.bills(1700000200, listOf(10))

        repository.syncInBackground(id)

        assertEquals(2, requestedUrls.size, requestedUrls.toString())
        assertEquals(listOf("Pizza"), repository.observeBills(id).first().map { it.what })
    }

    @Test
    fun backgroundSyncIgnoresUploadErrors() = runTest {
        val id = repository.join(link)
        val members = members(id)
        repository.saveBill(
            id, null,
            BillDraft("Beer", 5.0, members.getValue("Alice"), setOf(members.getValue("Bob")), 1700000300, null, ""),
        )
        rejectWrites = true
        billsResponse = Fixtures.bills(1700000200, listOf(10, 11))

        val result = repository.syncInBackground(id)

        assertTrue(result!!.newBills.isEmpty())
        assertTrue(repository.observeBills(id).first().single { it.what == "Beer" }.pending)
    }

    @Test
    fun statisticsLeaveOutReimbursements() = runTest {
        val id = repository.join(link)
        val m = members(id)
        repository.recordSettlement(id, listOf(Transfer(m.getValue("Carol"), m.getValue("Bob"), 3000)), "Settlement")

        val stats = repository.observeStatistics(id) { 202311 }.first()

        assertEquals(9000, stats.totalCents)
        assertEquals(2, stats.billCount)
        // Pizza 30 for Alice and Bob, Hotel 60 for everyone with Carol's weight 2: equal shares.
        assertEquals(
            listOf(Triple("Bob", 6000L, 3000L), Triple("Alice", 3000L, 3000L), Triple("Carol", 0L, 3000L)),
            stats.members.map { Triple(it.name, it.paidCents, it.spentCents) },
        )
        assertEquals(listOf(CategoryStatistics("Food", "🍕", "#ff0000", 9000)), stats.categories)
        assertEquals(9000, stats.months.single().totalCents)
    }

    @Test
    fun shareLinkIsTheJoinedLink() = runTest {
        val id = repository.join(link)
        assertEquals(link, repository.observeProject(id).first()!!.shareLink)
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

    private suspend fun members(projectId: Long) =
        repository.editorData(projectId).members.associate { it.name to it.id }

    @Test
    fun newBillIsSavedLocallyThenCreatedOnServer() = runTest {
        val id = repository.join(link)
        val m = members(id)
        val billId = repository.saveBill(
            id, null,
            BillDraft("Ice cream", 6.5, m.getValue("Bob"), setOf(m.getValue("Alice"), m.getValue("Bob")), 1700000500, 5, "yum"),
        )
        assertTrue(repository.observeBills(id).first().single { it.id == billId }.pending)
        assertEquals(-325L, repository.observeBalances(id).first().members.single { it.name == "Alice" }.balanceCents)

        repository.refresh(id)

        assertEquals(
            """POST bills {"what":"Ice cream","amount":6.5,"payer":2,"payedFor":"1,2","timestamp":1700000500,""" +
                """"categoryId":5,"paymentModeId":0,"comment":"yum","repeat":"n","repeatFreq":1,"repeatUntil":"",""" +
                """"repeatAllActive":0}""",
            writes.single(),
        )
        assertFalse(repository.observeBills(id).first().single { it.id == billId }.pending)

        // The server now lists the bill under its new id; it must not show up twice.
        billsResponse = Fixtures.bills(
            1700000300, listOf(10, 11, 100),
            Fixtures.bill(100, 6.5, payer = 2, owers = listOf(1, 2), what = "Ice cream"),
        )
        repository.refresh(id)
        assertEquals(3, repository.observeBills(id).first().size)
    }

    @Test
    fun paymentModeAndRepetitionAreSavedAndUploaded() = runTest {
        val id = repository.join(link)
        val m = members(id)
        assertEquals(listOf(CategoryOption(2, "Card", "💳")), repository.editorData(id).paymentModes)
        val repeat = BillRepeat(RepeatFrequency.MONTHLY, interval = 2, until = CivilDate(2027, 6, 30), includeNewMembers = true)
        val billId = repository.saveBill(
            id, null,
            BillDraft("Rent", 500.0, m.getValue("Alice"), setOf(m.getValue("Bob")), 1700000500, null, "", paymentModeId = 2, repeat = repeat),
        )
        assertEquals(repeat, repository.loadBill(billId)!!.repeat)
        assertEquals(2L, repository.loadBill(billId)!!.paymentModeId)
        val item = repository.observeBills(id).first().single { it.id == billId }
        assertTrue(item.repeats)
        assertEquals("Card", item.paymentModeName)
        assertEquals("💳", item.paymentModeIcon)

        // The server makes one overdue copy right away; the app fetches it.
        repeatResponse = """[{"new_bill_id":101,"date_orig":"2023-11-14","date_repeat":"2024-01-14","what":"Rent","project_name":"Trip"}]"""
        billsAfterRepeat = Fixtures.bills(
            1700000300, listOf(10, 11, 100, 101),
            Fixtures.bill(100, 500.0, payer = 1, owers = listOf(2), what = "Rent", paymentModeId = 2),
            Fixtures.bill(101, 500.0, payer = 1, owers = listOf(2), what = "Rent", paymentModeId = 2, repeat = "m",
                repeatFreq = 2, repeatUntil = "2027-06-30", repeatAllActive = 1),
        )
        repository.refresh(id)

        val write = writes.single()
        assertTrue(write.startsWith("POST bills "), write)
        assertTrue(write.contains(""""paymentModeId":2"""), write)
        assertTrue(
            write.endsWith(""""repeat":"m","repeatFreq":2,"repeatUntil":"2027-06-30","repeatAllActive":1}"""),
            write,
        )
        val repeatAt = requestedUrls.indexOfFirst { it.contains("/bills/100/repeat") }
        assertTrue(repeatAt >= 0, requestedUrls.toString())
        // Then the bills are pulled again.
        assertTrue(requestedUrls[repeatAt + 1].endsWith("/bills?lastChanged=1700000100"), requestedUrls.toString())

        val rents = repository.observeBills(id).first().filter { it.what == "Rent" }
        assertEquals(2, rents.size)
        // Only the latest copy keeps repeating.
        assertEquals(listOf(true, false), rents.map { it.repeats })
        assertEquals(repeat, repository.loadBill(rents[0].id)!!.repeat)
    }

    @Test
    fun repetitionIsUploadedWithEdit() = runTest {
        val id = repository.join(link)
        val pizza = repository.observeBills(id).first().single { it.what == "Pizza" }.id
        repository.saveBill(id, pizza, repository.loadBill(pizza)!!.copy(repeat = BillRepeat(RepeatFrequency.WEEKLY)))
        repository.refresh(id)
        assertTrue(writes.single().endsWith(""""repeat":"w","repeatFreq":1,"repeatUntil":"","repeatAllActive":0}"""), writes.single())
    }

    @Test
    fun editedBillIsUpdatedOnServer() = runTest {
        val id = repository.join(link)
        val pizza = repository.observeBills(id).first().single { it.what == "Pizza" }.id
        val draft = repository.loadBill(pizza)!!
        assertEquals(5L, draft.categoryId)
        repository.saveBill(id, pizza, draft.copy(amount = 33.0, categoryId = REIMBURSEMENT_CATEGORY_ID))

        repository.refresh(id)

        val write = writes.single()
        assertTrue(write.startsWith("""PUT bills/10 {"what":"Pizza","amount":33.0,"""), write)
        assertTrue(write.contains(""""categoryId":-11"""), write)
        assertEquals(33.0, repository.observeBills(id).first().single { it.id == pizza }.amount)
    }

    @Test
    fun deletedBillIsDeletedOnServer() = runTest {
        val id = repository.join(link)
        val hotel = repository.observeBills(id).first().single { it.what == "Hotel" }.id
        repository.deleteBill(hotel)
        assertEquals(listOf("Pizza"), repository.observeBills(id).first().map { it.what })

        repository.refresh(id)

        assertEquals(listOf("DELETE bills/11"), writes)
        assertNull(repository.loadBill(hotel))
    }

    @Test
    fun deletingUnsyncedBillNeedsNoServer() = runTest {
        val id = repository.join(link)
        val m = members(id)
        val billId = repository.saveBill(id, null, BillDraft("Gum", 1.0, m.getValue("Alice"), setOf(m.getValue("Alice")), 1, null, ""))
        repository.deleteBill(billId)
        repository.refresh(id)
        assertTrue(writes.isEmpty())
    }

    @Test
    fun billEditedHereButDeletedOnServerIsCreatedAgain() = runTest {
        val id = repository.join(link)
        val pizza = repository.observeBills(id).first().single { it.what == "Pizza" }.id
        repository.saveBill(id, pizza, repository.loadBill(pizza)!!.copy(what = "Big pizza"))
        billsResponse = Fixtures.bills(1700000200, listOf(11))

        repository.refresh(id)

        assertTrue(writes.single().startsWith("""POST bills {"what":"Big pizza""""), writes.single())
    }

    @Test
    fun rejectedBillStaysPending() = runTest {
        val id = repository.join(link)
        val m = members(id)
        val billId = repository.saveBill(id, null, BillDraft("Gum", 1.0, m.getValue("Alice"), setOf(m.getValue("Alice")), 1, null, ""))
        rejectWrites = true

        val e = assertFailsWith<CospendException> { repository.refresh(id) }
        assertEquals(CospendException.Kind.Rejected, e.kind)
        assertEquals("Not a valid choice", e.message)
        assertTrue(repository.observeBills(id).first().single { it.id == billId }.pending)
    }

    @Test
    fun participantShareCanEdit() = runTest {
        val id = repository.join(link)
        assertTrue(repository.observeProject(id).first()!!.canEdit)
    }

    @Test
    fun recordedSettlementEvensOutBalances() = runTest {
        val id = repository.join(link)
        val settlement = repository.observeBalances(id).first().settlement
        repository.recordSettlement(id, settlement, "Settlement")

        assertTrue(repository.observeBalances(id).first().members.all { it.balanceCents == 0L })
        assertTrue(repository.observeProjects().first().single().settlement.isEmpty())
        assertEquals("💰", repository.observeBills(id).first().first { it.what == "Settlement" }.categoryIcon)

        repository.refresh(id)
        val write = writes.single()
        assertTrue(write.startsWith("""POST bills {"what":"Settlement","amount":30.0,"payer":3,"payedFor":"2","""), write)
        assertTrue(write.contains(""""categoryId":-11"""), write)
    }
}
