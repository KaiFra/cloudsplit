package de.flkaiser.cloudsplit.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import de.flkaiser.cloudsplit.api.CospendApi
import de.flkaiser.cloudsplit.api.CospendException
import de.flkaiser.cloudsplit.api.FakeAccountTransport
import de.flkaiser.cloudsplit.api.Fixtures
import de.flkaiser.cloudsplit.api.RawResponse
import de.flkaiser.cloudsplit.api.createCospendHttpClient
import de.flkaiser.cloudsplit.db.CloudsplitDatabase
import de.flkaiser.cloudsplit.link.AccountProject
import de.flkaiser.cloudsplit.link.NextcloudAccount
import de.flkaiser.cloudsplit.link.ProjectLink
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpMethod
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Projects joined with a Nextcloud app account, discovery, and members' Nextcloud users. */
class AccountProjectTest {

    private val account = NextcloudAccount("kai@cloud.example.com", "https://cloud.example.com")

    private val projectJson = Fixtures.projectInfo().substringAfter("\"data\":").removeSuffix("}}")
    private val archivedJson = projectJson.replace("\"id\":\"trip\"", "\"id\":\"old\"")
        .replace("\"name\":\"Trip\"", "\"name\":\"Old flat\"")
        .replace("\"archived_ts\":null", "\"archived_ts\":1690000000")

    /** Project info the account gets; Bob, the linked member, already has access. */
    private var projectInfo = Fixtures.projectInfo(shares = BOB_SHARE)

    private val transport = FakeAccountTransport { request ->
        val body = when {
            request.method != HttpMethod.Get && request.path.endsWith("/user-share") && request.jsonBody!!.contains("\"nobody\"") ->
                return@FakeAccountTransport RawResponse(400, Fixtures.ocs("""{"message":"No such user"}""").encodeToByteArray())
            request.method == HttpMethod.Post && request.path.endsWith("/members") ->
                Fixtures.ocs("""{"id":4,"name":"Dave","weight":1,"activated":true,"color":null,"userid":null}""")
            request.method == HttpMethod.Post && request.path.endsWith("/api/v1/projects") -> Fixtures.ocs(projectJson)
            request.method != HttpMethod.Get -> Fixtures.ocs("100")
            request.path.endsWith("/cloud/user") -> Fixtures.ocs("""{"id":"kai","display-name":"Kai Fra"}""")
            request.path.endsWith("/api/v1/projects") -> Fixtures.ocs("[$archivedJson,$projectJson]")
            request.path.endsWith("/bills") -> Fixtures.bills(
                1700000100, listOf(10),
                Fixtures.bill(10, 30.0, payer = 2, owers = listOf(1, 2), what = "Pizza"),
            )
            else -> projectInfo
        }
        RawResponse(200, body.encodeToByteArray())
    }

    private val shareRequests = mutableListOf<String>()

    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties().apply { put("foreign_keys", "true") })
        .also { CloudsplitDatabase.Schema.create(it) }

    private val repository = ProjectRepository(
        db = CloudsplitDatabase(driver),
        api = CospendApi(
            createCospendHttpClient(MockEngine { request ->
                shareRequests += request.url.toString()
                val json = headersOf("Content-Type", "application/json")
                respond(
                    if (request.url.encodedPath.endsWith("/bills")) Fixtures.bills(1, emptyList()) else Fixtures.projectInfo(),
                    headers = json,
                )
            }),
            transport,
        ),
        ioDispatcher = Dispatchers.Unconfined,
        clock = { 1234L },
    )

    @Test
    fun joinsAndSyncsThroughTheAccount() = runTest {
        val id = repository.join(AccountProject(account, "trip"))

        val project = repository.observeProject(id).first()!!
        assertEquals("Trip", project.name)
        assertEquals(account.name, project.accountName)
        assertEquals(listOf("Pizza"), repository.observeBills(id).first().map { it.what })
        assertTrue(shareRequests.isEmpty())

        transport.requests.clear()
        repository.refresh(id)
        assertEquals(
            listOf("/ocs/v2.php/apps/cospend/api/v1/projects/trip", "/ocs/v2.php/apps/cospend/api/v1/projects/trip/bills"),
            transport.requests.map { it.path },
        )
        assertEquals(listOf("lastChanged" to "1700000100"), transport.requests.last().query)
        assertTrue(transport.requests.all { it.account == account })
    }

    @Test
    fun localBillsAreUploadedThroughTheAccount() = runTest {
        val id = repository.join(AccountProject(account, "trip"))
        val members = repository.editorData(id).members.associate { it.name to it.id }
        repository.saveBill(
            id, null,
            BillDraft("Taxi", 9.0, members.getValue("Alice"), setOf(members.getValue("Bob")), 1700000300, null, ""),
        )
        transport.requests.clear()
        repository.refresh(id)

        val post = transport.requests.single { it.method == HttpMethod.Post }
        assertEquals("/ocs/v2.php/apps/cospend/api/v1/projects/trip/bills", post.path)
        assertTrue(post.jsonBody!!.contains("\"what\":\"Taxi\""), post.jsonBody)
    }

    @Test
    fun joiningTheSameAccountProjectTwiceFails() = runTest {
        val id = repository.join(AccountProject(account, "trip"))
        val e = assertFailsWith<AlreadyJoinedException> { repository.join(AccountProject(account, "trip")) }
        assertEquals(id, e.projectId)
    }

    @Test
    fun discoversProjectsAndMarksJoinedOnes() = runTest {
        val before = repository.discoverProjects(account)
        assertEquals(listOf("Trip", "Old flat"), before.map { it.name }) // archived last
        assertEquals(listOf(false, true), before.map { it.archived })
        assertEquals(2, before[0].activeMemberCount)
        assertTrue(before.all { it.joinedProjectId == null })

        val id = repository.join(AccountProject(account, "trip"))
        val after = repository.discoverProjects(account)
        assertEquals(id, after.single { it.projectId == "trip" }.joinedProjectId)
        assertEquals(listOf(account), repository.observeAccounts().first())
    }

    @Test
    fun storesMembersNextcloudUsers() = runTest {
        val id = repository.join(ProjectLink("https://cloud.example.com", "abcd1234", ""))

        val balances = repository.observeBalances(id).first().members
        assertEquals("bob", balances.single { it.name == "Bob" }.userId)
        assertNull(balances.single { it.name == "Alice" }.userId)
        assertEquals("bob", repository.editorData(id).members.single { it.name == "Bob" }.userId)
        assertNull(repository.observeProject(id).first()!!.accountName)
        assertTrue(repository.observeAccounts().first().isEmpty())
    }

    @Test
    fun linkedMembersGetAccessToTheProject() = runTest {
        val id = repository.join(AccountProject(account, "trip"))
        transport.requests.clear()

        repository.addMember(id, MemberDraft("Dave", 1.0, userId = "dave"))
        // Bob has access already, Kai owns the project.
        repository.editMember(id, members(id).getValue("Bob"), MemberDraft("Bob", 1.0, userId = "bob"))
        repository.addMember(id, MemberDraft("Kai", 1.0, userId = "kai"))

        val shares = transport.requests.filter { it.path.endsWith("/user-share") }
        assertEquals(listOf("/ocs/v2.php/apps/cospend/api/v1/projects/trip/user-share"), shares.map { it.path }.distinct())
        assertEquals(listOf("""{"userId":"dave","accessLevel":2,"manuallyAdded":false}"""), shares.map { it.jsonBody })
    }

    @Test
    fun refusedSharesAreReported() = runTest {
        projectInfo = Fixtures.projectInfo().replace("\"userid\":\"bob\"", "\"userid\":\"nobody\"")
        val id = repository.join(AccountProject(account, "trip"))
        transport.requests.clear()

        // The member is saved, but the failed share is reported.
        val e = assertFailsWith<CospendException> { repository.addMember(id, MemberDraft("Dave", 1.0, userId = "nobody")) }
        assertEquals(CospendException.Kind.Rejected, e.kind)
        assertTrue(e.message!!.contains("nobody"), e.message)
        assertEquals(1, transport.requests.count { it.path.endsWith("/user-share") })
    }

    @Test
    fun shareLinkProjectsAreNotShared() = runTest {
        val id = repository.join(ProjectLink("https://cloud.example.com", "abcd1234", ""))
        // The share link's server answers everything with the project here, which is fine for an edit.
        repository.editMember(id, members(id).getValue("Alice"), MemberDraft("Alice", 1.0, userId = "alice"))
        assertTrue(shareRequests.none { it.contains("user-share") }, shareRequests.toString())
        assertTrue(transport.requests.isEmpty())
    }

    @Test
    fun ownMemberOfANewProjectGetsTheDisplayName() = runTest {
        repository.createProject(account, "Trip", ownUserId = "kai")

        val member = transport.requests.single { it.method == HttpMethod.Post && it.path.endsWith("/members") }
        assertEquals("""{"name":"Kai Fra","weight":1.0,"active":1,"userId":"kai"}""", member.jsonBody)
    }

    @Test
    fun ownMemberIsTheOneLinkedWithTheAccountsUser() = runTest {
        val id = repository.join(AccountProject(account, "trip"))
        assertNull(repository.observeProjects().first().single().own)

        repository.detectOwnMembers { "somebody" }
        assertNull(repository.observeProjects().first().single().own)
        repository.detectOwnMembers { name -> "bob".takeIf { name == account.name } }
        // Bob paid 30 for Alice and himself.
        assertEquals(OwnBalance(members(id).getValue("Bob"), "Bob", 1500), repository.observeProjects().first().single().own)

        // A choice isn't overwritten.
        repository.setOwnMember(id, members(id).getValue("Alice"))
        repository.detectOwnMembers { "bob" }
        assertEquals("Alice", repository.observeProjects().first().single().own!!.name)
    }

    private suspend fun members(projectId: Long) =
        repository.observeMembers(projectId).first().associate { it.name to it.id }

    @Test
    fun billsCarryThePayersNextcloudUser() = runTest {
        val id = repository.join(AccountProject(account, "trip"))
        assertEquals(listOf("bob"), repository.observeBills(id).first().map { it.payerUserId })
    }
}

private const val BOB_SHARE = """[{"id":1,"type":"u","userid":"bob","name":"Bob","accesslevel":2,"manually_added":false}]"""

/** Databases from earlier installs keep their data after the upgrade. */
class MigrationTest {

    @Test
    fun migratesVersion1() = runTest {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties().apply { put("foreign_keys", "true") })
        driver.execute(null, VERSION_1_PROJECT, 0)
        driver.execute(null, VERSION_1_MEMBER, 0)
        driver.execute(null, VERSION_1_BILL, 0)
        driver.execute(
            null,
            "INSERT INTO project (server_url, token, password, name, currency_name, access_level, bills_last_changed, last_synced_at) " +
                "VALUES ('https://cloud.example.com', 'abcd1234', 'pw', 'Trip', '€', 2, 1700000100, 1234)",
            0,
        )
        driver.execute(null, "INSERT INTO member (project_id, remote_id, name, color) VALUES (1, 7, 'Alice', '#ff0000')", 0)
        driver.execute(
            null,
            "INSERT INTO bill (project_id, remote_id, payer_id, amount, what, timestamp, repeat) " +
                "VALUES (1, 3, 1, 12.5, 'Rent', 1700000000, 'm')",
            0,
        )

        CloudsplitDatabase.Schema.migrate(driver, 1, CloudsplitDatabase.Schema.version)
        val db = CloudsplitDatabase(driver)

        assertEquals(5, CloudsplitDatabase.Schema.version)
        val project = db.projectQueries.selectById(1).executeAsOne()
        assertEquals("abcd1234", project.token)
        assertEquals("pw", project.password)
        assertEquals(1700000100, project.bills_last_changed)
        assertEquals(1234, project.last_synced_at)
        assertNull(project.account_name)
        assertEquals(false, project.archived)
        assertEquals(false, project.archived_here)
        assertNull(project.own_member_id)
        val member = db.memberQueries.selectByProject(1).executeAsList().single()
        assertEquals("Alice", member.name)
        assertEquals("#ff0000", member.color)
        assertNull(member.user_id)

        // Version 4 adds the currency table.
        db.currencyQueries.insert(1, 4, "USD", 0.92)
        assertEquals("USD", db.currencyQueries.selectByProject(1).executeAsList().single().name)

        db.memberQueries.updateFromRemote("Alice", 1.0, true, "#ff0000", "alice", member.id)
        assertEquals("alice", db.memberQueries.selectByProject(1).executeAsList().single().user_id)

        val bill = db.billQueries.selectById(1).executeAsOne()
        assertEquals("m", bill.repeat)
        assertEquals(1, bill.repeat_freq)
        assertNull(bill.repeat_until)
        assertEquals(false, bill.repeat_all_active)
    }

    private companion object {
        // Tables as created by schema version 1 (Cloudsplit 0.1.0).
        const val VERSION_1_PROJECT = """
            CREATE TABLE project (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                server_url TEXT NOT NULL,
                token TEXT NOT NULL,
                password TEXT NOT NULL,
                name TEXT NOT NULL,
                currency_name TEXT NOT NULL DEFAULT '',
                access_level INTEGER NOT NULL DEFAULT 0,
                bills_last_changed INTEGER,
                last_synced_at INTEGER,
                UNIQUE (server_url, token)
            )
        """
        const val VERSION_1_MEMBER = """
            CREATE TABLE member (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                project_id INTEGER NOT NULL REFERENCES project(id) ON DELETE CASCADE,
                remote_id INTEGER,
                name TEXT NOT NULL,
                weight REAL NOT NULL DEFAULT 1.0,
                activated INTEGER NOT NULL DEFAULT 1,
                color TEXT,
                sync_state INTEGER NOT NULL DEFAULT 0,
                UNIQUE (project_id, remote_id)
            )
        """
        const val VERSION_1_BILL = """
            CREATE TABLE bill (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                project_id INTEGER NOT NULL REFERENCES project(id) ON DELETE CASCADE,
                remote_id INTEGER,
                payer_id INTEGER NOT NULL REFERENCES member(id) ON DELETE CASCADE,
                amount REAL NOT NULL,
                what TEXT NOT NULL,
                comment TEXT NOT NULL DEFAULT '',
                timestamp INTEGER NOT NULL,
                category_id INTEGER,
                payment_mode_id INTEGER,
                repeat TEXT NOT NULL DEFAULT 'n',
                sync_state INTEGER NOT NULL DEFAULT 0,
                UNIQUE (project_id, remote_id)
            )
        """
    }
}
