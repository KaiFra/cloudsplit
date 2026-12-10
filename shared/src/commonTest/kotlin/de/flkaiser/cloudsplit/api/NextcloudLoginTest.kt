package de.flkaiser.cloudsplit.api

import de.flkaiser.cloudsplit.link.NextcloudAccount
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.client.request.forms.FormDataContent
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class NextcloudLoginTest {

    private val requests = mutableListOf<HttpRequestData>()

    private fun client(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) =
        createCospendHttpClient(MockEngine { request ->
            requests += request
            this.handler(request)
        })

    private fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
        respond(body, status, headersOf("Content-Type", "application/json"))

    private val flow = LoginFlow(
        loginUrl = "https://cloud.example.com/nc/index.php/login/v2/flow/abc",
        poll = LoginFlow.Poll(token = "t0k3n", endpoint = "https://cloud.example.com/nc/index.php/login/v2/poll"),
    )

    private val login = AppPasswordLogin("https://cloud.example.com/nc", "kai@example.com", "s3cret", "kai")

    @Test
    fun startPostsToLoginEndpointOfNormalizedServer() = runTest {
        val started = NextcloudLogin(client {
            json("""{"poll":{"token":"t0k3n","endpoint":"https://cloud.example.com/nc/index.php/login/v2/poll"},"login":"https://cloud.example.com/nc/index.php/login/v2/flow/abc"}""")
        }).start("cloud.example.com/nc/")

        val request = requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("https://cloud.example.com/nc/index.php/login/v2", request.url.toString())
        assertEquals(flow, started)
    }

    @Test
    fun startWithoutNextcloudFailsAsNotFound() = runTest {
        val error = assertFailsWith<CospendException> {
            NextcloudLogin(client { respond("", HttpStatusCode.NotFound) }).start("example.com")
        }
        assertEquals(CospendException.Kind.NotFound, error.kind)
    }

    @Test
    fun startWithHtmlFailsAsInvalidResponse() = runTest {
        val error = assertFailsWith<CospendException> {
            NextcloudLogin(client { respond("<html>", HttpStatusCode.OK) }).start("example.com")
        }
        assertEquals(CospendException.Kind.InvalidResponse, error.kind)
    }

    @Test
    fun pollIsNullWhileUserHasNotLoggedIn() = runTest {
        val result = NextcloudLogin(client { respond("", HttpStatusCode.NotFound) }).poll(flow)

        assertNull(result)
        val request = requests.single()
        assertEquals(flow.poll.endpoint, request.url.toString())
        assertEquals("t0k3n", (request.body as FormDataContent).formData["token"])
    }

    @Test
    fun pollReturnsLoginWithUserId() = runTest {
        val result = NextcloudLogin(client { request ->
            when (request.url.encodedPath) {
                "/nc/index.php/login/v2/poll" ->
                    json("""{"server":"https://cloud.example.com/nc/","loginName":"kai@example.com","appPassword":"s3cret"}""")
                "/nc/ocs/v2.php/cloud/user" -> json("""{"ocs":{"meta":{},"data":{"id":"kai","displayname":"Kai"}}}""")
                else -> error("Unexpected ${request.url}")
            }
        }).poll(flow)

        assertEquals(login, result)
        assertEquals(NextcloudAccount("kai@example.com@cloud.example.com/nc", "https://cloud.example.com/nc"), result?.account)
        val userRequest = requests.last()
        assertEquals("Basic a2FpQGV4YW1wbGUuY29tOnMzY3JldA==", userRequest.headers["Authorization"])
        assertEquals("true", userRequest.headers["OCS-APIRequest"])
    }

    @Test
    fun pollKeepsLoginWhenUserIdCantBeRead() = runTest {
        val result = NextcloudLogin(client { request ->
            if (request.url.encodedPath.endsWith("/poll")) {
                json("""{"server":"https://cloud.example.com/nc","loginName":"kai","appPassword":"s3cret"}""")
            } else {
                respond("", HttpStatusCode.InternalServerError)
            }
        }).poll(flow)

        assertEquals("kai", result?.userId)
        assertEquals("s3cret", result?.appPassword)
    }

    @Test
    fun revokeDeletesAppPassword() = runTest {
        NextcloudLogin(client { json("""{"ocs":{"meta":{},"data":[]}}""") }).revoke(login)

        val request = requests.single()
        assertEquals(HttpMethod.Delete, request.method)
        assertEquals("https://cloud.example.com/nc/ocs/v2.php/core/apppassword", request.url.toString())
        assertEquals(login.authorization, request.headers["Authorization"])
    }

    @Test
    fun revokeOfAlreadyRevokedPasswordSucceeds() = runTest {
        NextcloudLogin(client { respond("", HttpStatusCode.Unauthorized) }).revoke(login)
    }

    @Test
    fun loginDoesNotLeakPasswordInToString() {
        assertEquals(false, login.toString().contains("s3cret"))
    }

    @Test
    fun transportSendsAuthorizedRequestToLoginServer() = runTest {
        val transport = AppPasswordTransport(client { json("[]") }) { name ->
            login.takeIf { name == login.account.name }
        }

        val response = transport.execute(
            login.account, HttpMethod.Post, "/ocs/v2.php/apps/cospend/api/v1/projects/a%20b/bills",
            query = listOf("lastChanged" to "42"),
            headers = mapOf("OCS-APIRequest" to "true"),
            jsonBody = """{"what":"Pizza"}""",
        )

        assertEquals(200, response.status)
        val request = requests.single()
        assertEquals(
            "https://cloud.example.com/nc/ocs/v2.php/apps/cospend/api/v1/projects/a%20b/bills?lastChanged=42",
            request.url.toString(),
        )
        assertEquals(login.authorization, request.headers["Authorization"])
        assertEquals("true", request.headers["OCS-APIRequest"])
        assertEquals("""{"what":"Pizza"}""", (request.body as TextContent).text)
    }

    @Test
    fun transportWithoutLoginFailsAsAccountUnavailable() = runTest {
        val transport = AppPasswordTransport(client { json("[]") }) { null }
        val error = assertFailsWith<CospendException> {
            transport.execute(login.account, HttpMethod.Get, "/ocs/v2.php/apps/cospend/api/v1/projects")
        }
        assertEquals(CospendException.Kind.AccountUnavailable, error.kind)
        assertEquals(emptyList(), requests)
    }

    @Test
    fun transportTreatsRevokedPasswordAsAccountUnavailable() = runTest {
        val transport = AppPasswordTransport(client { respond("", HttpStatusCode.Unauthorized) }) { login }
        val error = assertFailsWith<CospendException> {
            transport.execute(login.account, HttpMethod.Get, "/ocs/v2.php/apps/cospend/api/v1/projects")
        }
        assertEquals(CospendException.Kind.AccountUnavailable, error.kind)
    }
}
