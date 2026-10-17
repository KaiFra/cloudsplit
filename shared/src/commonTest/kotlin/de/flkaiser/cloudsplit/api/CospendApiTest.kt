package de.flkaiser.cloudsplit.api

import de.flkaiser.cloudsplit.link.ProjectLink
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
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
}
