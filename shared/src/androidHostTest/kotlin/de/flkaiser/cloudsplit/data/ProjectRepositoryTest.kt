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
import de.flkaiser.cloudsplit.domain.Currency
import de.flkaiser.cloudsplit.domain.DayStat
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
    private var projectResponse = Fixtures.projectInfo(paymentModes = Fixtures.PAYMENT_MODES)
    private var trashResponse = Fixtures.bills(1700000100, listOf(10, 11))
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
                // Empty for the project itself.
                val path = request.url.encodedPath.substringAfter("/secret/", "")
                writes += "${request.method.value} $path ${(request.body as? TextContent)?.text.orEmpty()}".trim()
                if (rejectWrites) {
                    return@MockEngine respond(Fixtures.ocs("""{"message":"Not a valid choice"}"""), HttpStatusCode.BadRequest, json)
                }
                val data = when {
                    request.method == HttpMethod.Post && path.endsWith("members") ->
                        """{"id":4,"name":"Dave","weight":1,"activated":true,"color":null,"userid":null}"""
                    request.method == HttpMethod.Post -> "${nextBillId++}"
                    else -> "\"\""
                }
                return@MockEngine respond(Fixtures.ocs(data), headers = json)
            }
            val body = when {
                request.url.encodedPath.endsWith("/repeat") -> {
                    billsAfterRepeat?.let { billsResponse = it }
                    Fixtures.ocs(repeatResponse)
                }
                !request.url.encodedPath.endsWith("/bills") -> projectResponse
                request.url.parameters["deleted"] == "1" -> trashResponse
                else -> billsResponse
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
    fun ownBalanceIsTheChosenMembers() = runTest {
        val id = repository.join(link)
        assertNull(repository.observeProjects().first().single().own)
        assertNull(repository.editorData(id).ownMemberId)

        val members = repository.observeMembers(id).first().associate { it.name to it.id }
        repository.setOwnMember(id, members.getValue("Bob"))
        assertEquals(OwnBalance(members.getValue("Bob"), "Bob", 3000), repository.observeProjects().first().single().own)
        assertEquals(members.getValue("Bob"), repository.editorData(id).ownMemberId)
        assertEquals(members.getValue("Bob"), repository.observeProject(id).first()!!.ownMemberId)

        // Carol is deactivated: she has a balance, but isn't offered as payer.
        repository.setOwnMember(id, members.getValue("Carol"))
        assertEquals(-3000, repository.observeProjects().first().single().own!!.balanceCents)
        assertNull(repository.editorData(id).ownMemberId)
        // Syncing keeps the choice.
        repository.refresh(id)
        assertEquals("Carol", repository.observeProjects().first().single().own!!.name)
    }

    @Test
    fun adminsRenameArchiveAndDeleteOnTheServer() = runTest {
        projectResponse = Fixtures.projectInfo(accessLevel = 4)
        val id = repository.join(link)
        assertTrue(repository.observeProject(id).first()!!.canAdminister)

        repository.renameProject(id, " Ski trip ")
        assertEquals("Ski trip", repository.observeProject(id).first()!!.name)
        repository.setArchived(id, true)
        assertTrue(repository.observeProject(id).first()!!.archivedOnServer)
        assertTrue(repository.observeProjects().first().single().archived)
        repository.setArchived(id, false)
        assertFalse(repository.observeProjects().first().single().archived)
        repository.deleteProject(id)
        assertTrue(repository.observeProjects().first().isEmpty())

        assertEquals(
            listOf("""PUT  {"name":"Ski trip"}""", """PUT  {"archivedTs":0}""", """PUT  {"archivedTs":-1}""", "DELETE"),
            writes,
        )
    }

    @Test
    fun failedServerChangesKeepTheProject() = runTest {
        projectResponse = Fixtures.projectInfo(accessLevel = 4)
        val id = repository.join(link)
        rejectWrites = true
        assertFailsWith<CospendException> { repository.deleteProject(id) }
        assertFailsWith<CospendException> { repository.setArchived(id, true) }
        assertFailsWith<CospendException> { repository.renameProject(id, "Other") }
        val project = repository.observeProject(id).first()!!
        assertEquals("Trip", project.name)
        assertFalse(project.archived)
    }

    @Test
    fun othersArchiveOnThisDeviceOnly() = runTest {
        val id = repository.join(link)
        repository.setArchived(id, true)
        repository.refresh(id)

        val project = repository.observeProject(id).first()!!
        assertTrue(project.archivedHere)
        assertFalse(project.archivedOnServer)
        assertTrue(project.canChangeArchived)
        assertTrue(writes.isEmpty(), writes.toString())
        repository.setArchived(id, false)
        assertFalse(repository.observeProjects().first().single().archived)
    }

    @Test
    fun projectsArchivedOnTheServerAreArchivedHere() = runTest {
        projectResponse = Fixtures.projectInfo(archivedTs = 1690000000)
        val id = repository.join(link)
        assertTrue(repository.observeProjects().first().single().archived)
        // Only an admin can change that.
        assertFalse(repository.observeProject(id).first()!!.canChangeArchived)
    }

    @Test
    fun statisticsOfAPeriod() = runTest {
        val id = repository.join(link)
        val dateOf = { seconds: Long -> CivilDate.fromEpochDay(seconds / 86_400) }
        // The bills are at 1700000010 (Pizza) and 1700000011 (Hotel).
        val stats = repository.observeStatistics(id, 1700000011L..1700000020L, dateOf) { 202311 }.first()
        assertEquals(6000, stats.totalCents)
        assertEquals(1, stats.billCount)
        assertEquals(listOf(DayStat(CivilDate(2023, 11, 14), 6000)), stats.days)
        assertEquals(0, repository.observeStatistics(id, 0L..5L, dateOf) { 202311 }.first().billCount)
    }

    @Test
    fun editorOffersTheProjectsCurrencies() = runTest {
        val id = repository.join(link)
        // Sorted by name; the one with an exchange rate of 0 is left out.
        assertEquals(listOf(Currency("CHF", 1.0), Currency("USD", 0.92)), repository.editorData(id).currencies)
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
        // Pizza changed, Taxi is new.
        billsResponse = Fixtures.bills(
            1700000200, listOf(10, 11, 12),
            Fixtures.bill(10, 40.0, payer = 1, owers = listOf(1, 2), what = "Pizza"),
            Fixtures.bill(12, 8.0, payer = 2, owers = listOf(2), what = "Taxi"),
        )
        val result = repository.syncInBackground(id)!!

        assertEquals("Trip", result.projectName)
        assertEquals(listOf(NewBill("Taxi", 8.0, "Bob")), result.newBills)
        assertEquals(listOf(NewBill("Pizza", 40.0, "Alice")), result.changedBills)
        assertTrue(result.deletedBills.isEmpty())
        assertEquals(listOf("Taxi", "Hotel", "Pizza"), repository.observeBills(id).first().map { it.what })
    }

    @Test
    fun backgroundSyncReportsDeletedBills() = runTest {
        val id = repository.join(link)
        // Hotel is gone from the server, Pizza was moved to the trash bin.
        billsResponse = Fixtures.bills(
            1700000200, listOf(10),
            Fixtures.bill(10, 30.0, payer = 1, owers = listOf(1, 2), what = "Pizza", deleted = 1),
        )

        val result = repository.syncInBackground(id)!!

        assertEquals(setOf(NewBill("Pizza", 30.0, "Alice"), NewBill("Hotel", 60.0, "Bob")), result.deletedBills.toSet())
        assertTrue(result.newBills.isEmpty())
        assertTrue(result.changedBills.isEmpty())
        assertTrue(repository.observeBills(id).first().isEmpty())
    }

    @Test
    fun backgroundSyncDoesNotReportOwnChanges() = runTest {
        val id = repository.join(link)
        val pizza = repository.observeBills(id).first().single { it.what == "Pizza" }.id
        repository.saveBill(id, pizza, repository.loadBill(pizza)!!.copy(amount = 35.0))
        val hotel = repository.observeBills(id).first().single { it.what == "Hotel" }.id
        repository.deleteBill(hotel)
        repository.refresh(id)
        // The server answers with what this device uploaded.
        billsResponse = Fixtures.bills(
            1700000200, listOf(10),
            Fixtures.bill(10, 35.0, payer = 1, owers = listOf(1, 2), what = "Pizza"),
        )

        val result = repository.syncInBackground(id)!!

        assertTrue(result.newBills.isEmpty())
        assertTrue(result.changedBills.isEmpty(), result.changedBills.toString())
        assertTrue(result.deletedBills.isEmpty(), result.deletedBills.toString())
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
    fun splitBillReplacesTheEditedOneAndAddsTheOthers() = runTest {
        val id = repository.join(link)
        val m = members(id)
        val alice = m.getValue("Alice")
        val bob = m.getValue("Bob")
        val pizza = repository.observeBills(id).first().single { it.what == "Pizza" }.id

        val ids = repository.saveBills(
            id,
            pizza,
            listOf(
                BillDraft("Dinner", 20.0, alice, setOf(alice, bob), 1700000400, null, ""),
                BillDraft("Dinner", 12.5, alice, setOf(bob), 1700000400, null, ""),
            ),
        )

        assertEquals(pizza, ids.first())
        assertEquals(setOf(bob), repository.loadBill(ids[1])?.owerIds)
        assertEquals(20.0, repository.loadBill(pizza)?.amount)
        assertEquals(listOf("Dinner", "Dinner", "Hotel"), repository.observeBills(id).first().map { it.what }.sorted())
    }

    @Test
    fun deletionCanBeUndoneBeforeUpload() = runTest {
        val id = repository.join(link)
        val hotel = repository.observeBills(id).first().single { it.what == "Hotel" }.id
        val deleted = repository.deleteBill(hotel)!!

        repository.undoDelete(deleted)
        assertEquals(listOf("Hotel", "Pizza"), repository.observeBills(id).first().map { it.what })

        repository.refresh(id)
        assertTrue(writes.none { it.startsWith("DELETE") }, writes.toString())
    }

    @Test
    fun deletionCanBeUndoneAfterUpload() = runTest {
        val id = repository.join(link)
        val hotel = repository.observeBills(id).first().single { it.what == "Hotel" }.id
        val deleted = repository.deleteBill(hotel)!!
        repository.refresh(id)
        assertEquals(listOf("Pizza"), repository.observeBills(id).first().map { it.what })

        // The server has the bill again once it is restored.
        billsResponse = Fixtures.bills(
            1700000300, listOf(10, 11), Fixtures.bill(11, 60.0, payer = 2, owers = listOf(1, 2, 3), what = "Hotel"),
        )
        repository.undoDelete(deleted)

        assertEquals(listOf("DELETE bills/11", """PUT bills/11 {"deleted":0}"""), writes)
        assertEquals(listOf("Hotel", "Pizza"), repository.observeBills(id).first().map { it.what })
    }

    @Test
    fun deletingUnsyncedBillCanBeUndone() = runTest {
        val id = repository.join(link)
        val m = members(id)
        val billId = repository.saveBill(id, null, BillDraft("Gum", 1.0, m.getValue("Alice"), setOf(m.getValue("Alice")), 1, null, ""))
        val deleted = repository.deleteBill(billId)!!
        assertNull(deleted.remoteId)

        repository.undoDelete(deleted)
        repository.refresh(id)

        assertTrue(writes.single().startsWith("""POST bills {"what":"Gum""""), writes.single())
    }

    @Test
    fun trashListsServerBillsAndPendingDeletions() = runTest {
        val id = repository.join(link)
        trashResponse = Fixtures.bills(
            1700000100, listOf(10, 11), Fixtures.bill(20, 12.0, payer = 2, owers = listOf(1), what = "Old", deleted = 1),
        )
        val pizza = repository.observeBills(id).first().single { it.what == "Pizza" }.id
        repository.deleteBill(pizza)

        val trash = repository.trash(id)

        assertTrue(requestedUrls.last().endsWith("/bills?deleted=1"), requestedUrls.last())
        assertEquals(listOf("Old" to "Bob", "Pizza" to "Alice"), trash.map { it.what to it.payerName })
        assertEquals(20L, trash[0].remoteId)
        assertEquals(pizza, trash[1].localId)
        assertTrue(trash[1].pending)
    }

    @Test
    fun trashedBillsCanBeRestoredAndDeleted() = runTest {
        val id = repository.join(link)
        val pizza = repository.observeBills(id).first().single { it.what == "Pizza" }.id
        repository.deleteBill(pizza)
        val pending = repository.trash(id).single()
        repository.restoreFromTrash(id, pending)
        assertEquals(listOf("Hotel", "Pizza"), repository.observeBills(id).first().map { it.what })

        repository.restoreFromTrash(id, pending.copy(remoteId = 20, localId = null))
        repository.deleteFromTrash(id, 21)
        repository.emptyTrash(id)

        // The restore on the server syncs, which also uploads Pizza, restored here before.
        assertEquals(
            listOf("""PUT bills/20 {"deleted":0}""", "PUT bills/10", "DELETE bills/21", "DELETE trash-bin"),
            writes.map { if (it.startsWith("PUT bills/10 ")) "PUT bills/10" else it },
        )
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

    @Test
    fun addMemberCreatesItOnTheServerAndSyncs() = runTest {
        val id = repository.join(link)
        writes.clear()
        projectResponse = Fixtures.projectInfo().replace(
            "\"members\":[",
            """"members":[{"activated":true,"userid":null,"name":"Dave","id":4,"weight":1,"color":null,"lastchanged":1},""",
        )

        repository.addMember(id, MemberDraft(" Dave ", 1.5))

        assertEquals(listOf("""POST members {"name":"Dave","weight":1.5,"active":1}"""), writes)
        assertTrue(repository.observeMembers(id).first().any { it.name == "Dave" })
    }

    @Test
    fun editMemberSendsActivatedAsString() = runTest {
        val id = repository.join(link)
        writes.clear()

        repository.editMember(id, members(id).getValue("Carol"), MemberDraft("Caro", 2.0, activated = true, color = "#00ff00"))

        assertEquals(listOf("""PUT members/3 {"name":"Caro","weight":2.0,"activated":"true","color":"#00ff00"}"""), writes)
    }

    @Test
    fun removeMemberDeletesItOnTheServerAndSyncs() = runTest {
        val id = repository.join(link)
        writes.clear()
        requestedUrls.clear()

        repository.removeMember(id, members(id).getValue("Carol"))

        assertEquals(listOf("DELETE members/3"), writes)
        // Synced right after, so a member the server only deactivated shows up as such.
        assertTrue(requestedUrls.any { it.endsWith("/secret") }, requestedUrls.toString())
    }

    @Test
    fun membersCanBeLinkedWithNextcloudUsers() = runTest {
        val id = repository.join(link)
        writes.clear()

        repository.addMember(id, MemberDraft("Dave", 1.0, userId = "dave"))
        repository.editMember(id, members(id).getValue("Carol"), MemberDraft("Carol", 1.0, userId = ""))

        assertEquals(
            listOf(
                """POST members {"name":"Dave","weight":1.0,"active":1,"userId":"dave"}""",
                """PUT members/3 {"name":"Carol","weight":1.0,"activated":"true","userId":""}""",
            ),
            writes,
        )
    }

    @Test
    fun shareLinksCantSearchUsers() = runTest {
        val id = repository.join(link)
        assertEquals(emptyList<NextcloudUser>(), repository.searchUsers(id, "bo"))
    }

    @Test
    fun membersDeletedOnTheServerAreRemovedUnlessBillsUseThem() = runTest {
        val withDave = Fixtures.projectInfo().replace(
            "\"members\":[",
            """"members":[{"activated":true,"userid":null,"name":"Dave","id":4,"weight":1,"color":null,"lastchanged":1},""",
        )
        projectResponse = withDave
        val id = repository.join(link)
        assertTrue(members(id).containsKey("Dave"))

        // Dave and Carol are gone on the server; Carol still owes for the hotel here.
        projectResponse = Fixtures.projectInfo().replace(Regex(""",\s*\{[^{}]*"name":"Carol"[^{}]*\{[^{}]*\}[^{}]*\}"""), "")
        assertTrue("Carol" !in projectResponse)
        repository.refresh(id)

        assertEquals(setOf("Alice", "Bob", "Carol"), members(id).keys)
    }

    @Test
    fun projectIdsAreMadeFromTheName() {
        assertEquals("ski-trip-2027", projectIdFor("  Ski trip 2027! "))
        assertEquals("cafe-muenchen", projectIdFor("Café München"))
        assertEquals("project", projectIdFor("🎉"))
    }

    @Test
    fun exportsTheProjectAsCospendCsv() = runTest {
        val id = repository.join(link)

        val lines = repository.exportCsv(id).lines()

        assertEquals("\uFEFF,currencyname,exchange_rate", lines[0])
        assertTrue(lines.contains("name,weight,active,color"), lines.toString())
        assertTrue(lines.contains(""""Carol",2,0,"#0080ff""""), lines.toString())
        assertTrue(lines.any { it.startsWith(""""Pizza",30,2023-11-14,1700000010,"Alice",1,1,"Alice,Bob",n,""") }, lines.toString())
        assertTrue(lines.contains(""""Food",5,"🍕","#ff0000""""), lines.toString())
    }
}
