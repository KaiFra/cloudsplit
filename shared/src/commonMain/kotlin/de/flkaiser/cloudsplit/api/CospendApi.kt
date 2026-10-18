package de.flkaiser.cloudsplit.api

import de.flkaiser.cloudsplit.link.ProjectLink
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.UserAgent
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.appendPathSegments
import io.ktor.http.content.TextContent
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

class CospendException(val kind: Kind, message: String? = null, cause: Throwable? = null) :
    Exception(message, cause) {

    enum class Kind {
        /** Invalid share token or wrong password (Cospend doesn't tell which). */
        Unauthorized,
        /** No Cospend API at this address. */
        NotFound,
        /** Too many failed attempts, Nextcloud throttles the requests. */
        RateLimited,
        /** Cospend rejected the data, e.g. a bill whose payer no longer exists. */
        Rejected,
        Server,
        Network,
        /** The server answered with something that isn't Cospend JSON, e.g. a login page. */
        InvalidResponse,
    }
}

fun createCospendHttpClient(engine: HttpClientEngine): HttpClient = HttpClient(engine) {
    expectSuccess = false
    install(HttpTimeout) {
        connectTimeoutMillis = 15_000
        requestTimeoutMillis = 30_000
    }
    install(UserAgent) { agent = "Cloudsplit" }
}

/** Cospend's public (share link) OCS API, `/ocs/v2.php/apps/cospend/api/v1/public/projects/{token}/{password}`. */
class CospendApi(private val client: HttpClient) {

    suspend fun getProject(link: ProjectLink): ProjectInfoDto =
        get(link, emptyList(), ProjectInfoDto.serializer())

    /** Bills changed since [lastChanged] (server timestamp of the previous sync), or all bills if null. */
    suspend fun getBills(link: ProjectLink, lastChanged: Long? = null): BillsDto =
        get(link, listOf("bills"), BillsDto.serializer()) {
            if (lastChanged != null) parameter("lastChanged", lastChanged)
        }

    /** Creates a bill and returns its server id. Needs participant access. */
    suspend fun createBill(link: ProjectLink, bill: BillPayload): Long =
        send(HttpMethod.Post, link, listOf("bills"), Long.serializer()) { setJsonBody(bill) }

    suspend fun editBill(link: ProjectLink, billId: Long, bill: BillPayload) {
        send(HttpMethod.Put, link, listOf("bills", billId.toString()), JsonElement.serializer()) { setJsonBody(bill) }
    }

    /** Moves the bill to the project's trash bin, where it can be restored in Cospend's web UI. */
    suspend fun deleteBill(link: ProjectLink, billId: Long) {
        send(HttpMethod.Delete, link, listOf("bills", billId.toString()), JsonElement.serializer())
    }

    private fun HttpRequestBuilder.setJsonBody(bill: BillPayload) =
        setBody(TextContent(json.encodeToString(BillPayload.serializer(), bill), ContentType.Application.Json))

    private suspend fun <T> get(
        link: ProjectLink,
        path: List<String>,
        serializer: KSerializer<T>,
        block: HttpRequestBuilder.() -> Unit = {},
    ): T = send(HttpMethod.Get, link, path, serializer, block)

    private suspend fun <T> send(
        method: HttpMethod,
        link: ProjectLink,
        path: List<String>,
        serializer: KSerializer<T>,
        block: HttpRequestBuilder.() -> Unit = {},
    ): T {
        val url = URLBuilder(link.serverUrl).apply {
            appendPathSegments(
                listOf("ocs", "v2.php", "apps", "cospend", "api", "v1", "public", "projects", link.projectId,
                    // The URL needs a password segment even if the share has none; Cospend ignores it then.
                    link.password.ifEmpty { NO_PASSWORD }) + path,
                encodeSlash = true,
            )
        }.build()

        val response: HttpResponse = try {
            client.request(url) {
                this.method = method
                header("OCS-APIRequest", "true")
                header(HttpHeaders.Accept, "application/json")
                block()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw CospendException(CospendException.Kind.Network, e.message, e)
        }

        val body = response.bodyAsText()
        when {
            response.status == HttpStatusCode.OK -> Unit
            response.status == HttpStatusCode.Unauthorized || response.status == HttpStatusCode.Forbidden ->
                throw CospendException(CospendException.Kind.Unauthorized, errorMessage(body))
            response.status == HttpStatusCode.NotFound ->
                throw CospendException(CospendException.Kind.NotFound, errorMessage(body))
            response.status == HttpStatusCode.TooManyRequests ->
                throw CospendException(CospendException.Kind.RateLimited, errorMessage(body))
            response.status == HttpStatusCode.BadRequest ->
                throw CospendException(CospendException.Kind.Rejected, errorMessage(body))
            else -> throw CospendException(
                CospendException.Kind.Server,
                "HTTP ${response.status.value}" + (errorMessage(body)?.let { ": $it" } ?: ""),
            )
        }

        return try {
            json.decodeFromString(OcsEnvelope.serializer(serializer), body).ocs.data
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw CospendException(CospendException.Kind.InvalidResponse, e.message, e)
        }
    }

    private fun errorMessage(body: String): String? = runCatching {
        json.decodeFromString(ErrorDto.serializer(), body).text
    }.getOrNull() ?: runCatching {
        json.decodeFromString(OcsEnvelope.serializer(ErrorDto.serializer()), body).ocs.data.text
    }.getOrNull()

    companion object {
        private const val NO_PASSWORD = "no-pass"

        internal val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            coerceInputValues = true
            explicitNulls = false
            isLenient = true
        }
    }
}
