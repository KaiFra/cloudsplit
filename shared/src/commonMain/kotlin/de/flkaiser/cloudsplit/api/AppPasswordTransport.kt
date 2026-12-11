package de.flkaiser.cloudsplit.api

import de.flkaiser.cloudsplit.link.NextcloudAccount
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.URLBuilder
import io.ktor.http.content.TextContent
import kotlinx.coroutines.CancellationException

/**
 * Sends requests for accounts Cloudsplit logged in to itself with [NextcloudLogin], using their app
 * password. No Nextcloud app needed.
 *
 * @param logins the stored login of an account name, or null if Cloudsplit has none (anymore).
 */
class AppPasswordTransport(
    private val client: HttpClient,
    private val logins: (accountName: String) -> AppPasswordLogin?,
) : AccountTransport {

    override suspend fun execute(
        account: NextcloudAccount,
        method: HttpMethod,
        path: String,
        query: List<Pair<String, String>>,
        headers: Map<String, String>,
        jsonBody: String?,
    ): RawResponse {
        val login = logins(account.name)
            ?: throw CospendException(CospendException.Kind.AccountUnavailable, "Not logged in")
        // path is already encoded and absolute; the server URL may have a path of its own.
        val url = URLBuilder(login.serverUrl + path).apply {
            query.forEach { (name, value) -> parameters.append(name, value) }
        }.build()
        val response = try {
            val response = client.request(url) {
                this.method = method
                headers.forEach { (name, value) -> header(name, value) }
                header(HttpHeaders.Authorization, login.authorization)
                if (jsonBody != null) setBody(TextContent(jsonBody, ContentType.Application.Json))
            }
            RawResponse(
                response.status.value,
                response.readRawBytes(),
                response.headers.entries().associate { it.key to it.value.joinToString(",") },
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw CospendException(CospendException.Kind.Network, e.message, e)
        }
        // With a login, 401 means the app password was revoked, e.g. in Nextcloud's security settings.
        if (response.status == UNAUTHORIZED) {
            throw CospendException(CospendException.Kind.AccountUnavailable, "Login no longer valid")
        }
        return response
    }

    private companion object {
        const val UNAUTHORIZED = 401
    }
}
