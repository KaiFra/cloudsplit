package de.flkaiser.cloudsplit.api

import de.flkaiser.cloudsplit.link.AccountProject
import de.flkaiser.cloudsplit.link.NextcloudAccount
import de.flkaiser.cloudsplit.link.ProjectLink
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CospendApiTest {

    private val requests = mutableListOf<HttpRequestData>()

    private fun api(status: HttpStatusCode = HttpStatusCode.OK, body: String) = CospendApi(
        createCospendHttpClient(MockEngine { request ->
            requests += request
            respond(body, status, headersOf("Content-Type", "application/json"))
        })
    )

    private val link = ProjectLink("https://cloud.example.com/nc", "abc123", "")

    @Test
    fun requestsPublicOcsEndpoint() = runTest {
        api(body = Fixtures.projectInfo()).getProject(link.copy(password = "p/w d"))
        val request = requests.single()
        assertEquals(
            "https://cloud.example.com/nc/ocs/v2.php/apps/cospend/api/v1/public/projects/abc123/p%2Fw%20d",
            request.url.toString(),
        )
        assertEquals("true", request.headers["OCS-APIRequest"])
    }

    @Test
    fun sendsPlaceholderWhenShareHasNoPassword() = runTest {
        api(body = Fixtures.bills(1, emptyList())).getBills(link, lastChanged = 42)
        assertEquals(
            "https://cloud.example.com/nc/ocs/v2.php/apps/cospend/api/v1/public/projects/abc123/no-pass/bills?lastChanged=42",
            requests.single().url.toString(),
        )
    }

    @Test
    fun parsesProjectInfo() = runTest {
        val info = api(body = Fixtures.projectInfo()).getProject(link)
        assertEquals("Trip", info.name)
        assertEquals("€", info.currencyName)
        assertEquals(2, info.myAccessLevel)
        assertEquals(listOf("Alice", "Bob", "Carol"), info.members.map { it.name })
        assertEquals("#ff0010", info.members[0].color?.toHex())
        assertEquals(null, info.members[1].color)
        assertEquals("🍕", info.categories["5"]?.icon)
        assertEquals(emptyMap(), info.paymentmodes)
        assertEquals(listOf("USD" to 0.92, "CHF" to 1.0, "Bad" to 0.0), info.currencies.map { it.name to it.exchangeRate })
    }

    @Test
    fun acceptsEmptyCategoryArray() = runTest {
        val info = api(body = Fixtures.projectInfo(categories = "[]")).getProject(link)
        assertEquals(emptyMap(), info.categories)
    }

    @Test
    fun parsesBills() = runTest {
        val bills = api(body = Fixtures.bills(1700000500, listOf(10), Fixtures.bill(10, 12.5, 1, listOf(1, 2))))
            .getBills(link)
        assertEquals(1700000500, bills.timestamp)
        val bill = bills.bills.single()
        assertEquals(12.5, bill.amount)
        assertEquals(1, bill.payerId)
        assertEquals(listOf(1L, 2L), bill.owerIds)
        assertEquals(5, bill.categoryId)
    }

    @Test
    fun mapsErrors() = runTest {
        val unauthorized = assertFailsWith<CospendException> {
            api(HttpStatusCode.Unauthorized, """{"message":"Project password is invalid"}""").getProject(link)
        }
        assertEquals(CospendException.Kind.Unauthorized, unauthorized.kind)
        assertEquals("Project password is invalid", unauthorized.message)

        val notFound = assertFailsWith<CospendException> { api(HttpStatusCode.NotFound, "<html/>").getProject(link) }
        assertEquals(CospendException.Kind.NotFound, notFound.kind)

        val throttled = assertFailsWith<CospendException> { api(HttpStatusCode.TooManyRequests, "").getProject(link) }
        assertEquals(CospendException.Kind.RateLimited, throttled.kind)

        val loginPage = assertFailsWith<CospendException> { api(body = "<html>Login</html>").getProject(link) }
        assertEquals(CospendException.Kind.InvalidResponse, loginPage.kind)
    }

    @Test
    fun mapsConnectionFailures() = runTest {
        val api = CospendApi(createCospendHttpClient(MockEngine { error("Unable to resolve host") }))
        val e = assertFailsWith<CospendException> { api.getProject(link) }
        assertEquals(CospendException.Kind.Network, e.kind)
    }

    private val account = NextcloudAccount("kai@cloud.example.com", "https://cloud.example.com/nc")
    private val accountProject = AccountProject(account, "trip")

    @Test
    fun accountProjectsUseTheLoggedInApi() = runTest {
        val transport = FakeAccountTransport()
        val api = CospendApi(createCospendHttpClient(MockEngine { error("no plain HTTP for accounts") }), transport)

        val info = api.getProject(accountProject)
        assertEquals("Trip", info.name)
        assertEquals("bob", info.members[1].userId)
        val request = transport.requests.single()
        assertEquals(account, request.account)
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/ocs/v2.php/apps/cospend/api/v1/projects/trip", request.path)
        assertEquals("true", request.headers["OCS-APIRequest"])
    }

    @Test
    fun accountRequestsCarryQueryAndBody() = runTest {
        val transport = FakeAccountTransport { request ->
            val data = if (request.method == HttpMethod.Post) "42" else Fixtures.bills(1, emptyList())
            RawResponse(200, (if (request.method == HttpMethod.Post) Fixtures.ocs(data) else data).encodeToByteArray())
        }
        val api = CospendApi(createCospendHttpClient(MockEngine { error("unused") }), transport)

        api.getBills(accountProject, lastChanged = 7)
        assertEquals(listOf("lastChanged" to "7"), transport.requests.last().query)
        assertEquals("/ocs/v2.php/apps/cospend/api/v1/projects/trip/bills", transport.requests.last().path)

        val id = api.createBill(accountProject, BillPayload("Pizza", 12.0, 1, "1,2", 1700000000, 0, 0, "", "n", 1, "", 0))
        assertEquals(42, id)
        assertEquals(true, transport.requests.last().jsonBody?.contains("\"what\":\"Pizza\""))
    }

    @Test
    fun encodesProjectIdsInAccountPaths() = runTest {
        val transport = FakeAccountTransport()
        CospendApi(createCospendHttpClient(MockEngine { error("unused") }), transport)
            .getProject(AccountProject(account, "trip 2026/ä"))
        assertEquals("/ocs/v2.php/apps/cospend/api/v1/projects/trip%202026%2F%C3%A4", transport.requests.single().path)
    }

    @Test
    fun listsProjectsOfAnAccount() = runTest {
        val project = Fixtures.projectInfo().substringAfter("\"data\":").removeSuffix("}}")
        val transport = FakeAccountTransport { RawResponse(200, Fixtures.ocs("[$project]").encodeToByteArray()) }
        val projects = CospendApi(createCospendHttpClient(MockEngine { error("unused") }), transport).listProjects(account)
        assertEquals(listOf("trip"), projects.map { it.id })
        assertEquals("/ocs/v2.php/apps/cospend/api/v1/projects", transport.requests.single().path)
    }

    @Test
    fun mapsAccountErrors() = runTest {
        val transport = FakeAccountTransport { RawResponse(403, """{"message":"Forbidden"}""".encodeToByteArray()) }
        val e = assertFailsWith<CospendException> {
            CospendApi(createCospendHttpClient(MockEngine { error("unused") }), transport).getProject(accountProject)
        }
        assertEquals(CospendException.Kind.Unauthorized, e.kind)
    }

    @Test
    fun searchesNextcloudUsers() = runTest {
        val users = """[{"id":"bob","label":"Bob Builder","icon":"icon-user","source":"users"},""" +
            """{"id":"team","label":"Team","source":"groups"},{"id":"carol","label":"Carol","source":"users"}]"""
        val transport = FakeAccountTransport { RawResponse(200, Fixtures.ocs(users).encodeToByteArray()) }
        val found = CospendApi(createCospendHttpClient(MockEngine { error("unused") }), transport).searchUsers(account, "bo")

        assertEquals(listOf("bob" to "Bob Builder", "carol" to "Carol"), found.map { it.id to it.label })
        val request = transport.requests.single()
        assertEquals("/ocs/v2.php/core/autocomplete/get", request.path)
        assertEquals("bo", request.query.toMap()["search"])
        assertEquals("0", request.query.toMap()["shareTypes[]"])
    }

    @Test
    fun editingAMemberCanLinkANextcloudUser() = runTest {
        val transport = FakeAccountTransport { RawResponse(200, Fixtures.ocs("{}").encodeToByteArray()) }
        CospendApi(createCospendHttpClient(MockEngine { error("unused") }), transport)
            .editMember(accountProject, 2, MemberPayload("Bob", 1.0, userId = "bob"))
        assertEquals(
            """{"name":"Bob","weight":1.0,"activated":"true","userId":"bob"}""",
            transport.requests.single().jsonBody,
        )
    }

    @Test
    fun accountProjectsNeedATransport() = runTest {
        val e = assertFailsWith<CospendException> { api(body = "").getProject(accountProject) }
        assertEquals(CospendException.Kind.AccountUnavailable, e.kind)
        assertEquals(0, requests.size)
    }
}
