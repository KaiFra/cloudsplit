package de.flkaiser.cloudsplit.api

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NextcloudThemingTest {

    private val requests = mutableListOf<HttpRequestData>()

    private fun theming(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
        NextcloudTheming(createCospendHttpClient(MockEngine { request ->
            requests += request
            respond(body, status, headersOf("Content-Type", "application/json"))
        }))

    @Test
    fun readsThemingColorFromCapabilities() = runTest {
        val color = theming(
            """{"ocs":{"meta":{"status":"ok"},"data":{"version":{"major":31},"capabilities":{"theming":{"name":"Nextcloud","color":"#0082c9","color-text":"#ffffff"}}}}}""",
        ).color("https://cloud.example.com/nc")

        assertEquals(0x0082C9, color)
        val request = requests.single()
        assertEquals("https://cloud.example.com/nc/ocs/v2.php/cloud/capabilities?format=json", request.url.toString())
        assertEquals("true", request.headers["OCS-APIRequest"])
    }

    @Test
    fun noThemingAppMeansNoColor() = runTest {
        assertNull(theming("""{"ocs":{"data":{"capabilities":{"core":{}}}}}""").color("https://cloud.example.com"))
    }

    @Test
    fun errorsMeanNoColor() = runTest {
        assertNull(theming("", HttpStatusCode.NotFound).color("https://cloud.example.com"))
        assertNull(theming("<html>login</html>").color("https://cloud.example.com"))
    }

    @Test
    fun parsesShortAndLongHex() {
        assertEquals(0x0082C9, NextcloudTheming.parseHex("#0082C9"))
        assertEquals(0x0088CC, NextcloudTheming.parseHex("#08c"))
        assertNull(NextcloudTheming.parseHex("blue"))
    }
}
