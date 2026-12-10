package de.flkaiser.cloudsplit.api

import de.flkaiser.cloudsplit.link.NextcloudAccount
import de.flkaiser.cloudsplit.link.ProjectLink
import io.ktor.client.HttpClient
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.parameters
import io.ktor.util.encodeBase64
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** A login started with [NextcloudLogin.start]: the user opens [loginUrl], Cloudsplit polls for the result. */
@Serializable
data class LoginFlow(
    @SerialName("login") val loginUrl: String,
    val poll: Poll,
) {
    @Serializable
    data class Poll(val token: String, val endpoint: String)
}

/**
 * An app password Nextcloud created for Cloudsplit. It appears as its own device in the user's
 * security settings and can be revoked there or with [NextcloudLogin.revoke].
 *
 * @param serverUrl Nextcloud base URL, normalized like [ProjectLink.serverUrl].
 * @param userId the Nextcloud user ID, which can differ from [loginName] (e.g. login with email).
 */
data class AppPasswordLogin(
    val serverUrl: String,
    val loginName: String,
    val appPassword: String,
    val userId: String,
) {
    /** The account as projects store it, e.g. `kai@cloud.example.com`. */
    val account: NextcloudAccount get() = NextcloudAccount(accountName(loginName, serverUrl), serverUrl)

    /** Value of the `Authorization` header. */
    val authorization: String get() = "Basic " + "$loginName:$appPassword".encodeBase64()

    // Keep the password out of logs and crash reports.
    override fun toString() = "AppPasswordLogin(serverUrl=$serverUrl, loginName=$loginName, userId=$userId)"

    companion object {
        /** Same form as the Nextcloud app's account names: `user@host/path`. */
        fun accountName(loginName: String, serverUrl: String) = "$loginName@${serverUrl.substringAfter("://")}"
    }
}

/**
 * Nextcloud's Login Flow v2: logs in through the browser, including two-factor authentication, and
 * gets an app password without Cloudsplit seeing the user's password.
 * See https://docs.nextcloud.com/server/latest/developer_manual/client_apis/LoginFlow/
 *
 * Errors are [CospendException]s, so the UI can explain them like other server errors:
 * [CospendException.Kind.NotFound] means there is no Nextcloud at the address.
 */
class NextcloudLogin(private val client: HttpClient) {

    /** Starts a login on the server at [server], as typed by the user. */
    suspend fun start(server: String): LoginFlow {
        val serverUrl = ProjectLink.normalizeServerUrl(server)
            ?: throw CospendException(CospendException.Kind.NotFound, "Invalid server address")
        val response = send { request("$serverUrl/index.php/login/v2") { method = HttpMethod.Post } }
        return parse(response, LoginFlow.serializer())
    }

    /**
     * Asks whether the user finished logging in. Returns null while they haven't; the server forgets
     * the login after 20 minutes, then this keeps returning null.
     */
    suspend fun poll(flow: LoginFlow): AppPasswordLogin? {
        val response = send {
            request(flow.poll.endpoint) {
                method = HttpMethod.Post
                setBody(FormDataContent(parameters { append("token", flow.poll.token) }))
            }
        }
        if (response.status == HttpStatusCode.NotFound) return null
        val result = parse(response, PollResult.serializer())
        val serverUrl = ProjectLink.normalizeServerUrl(result.server)
            ?: throw CospendException(CospendException.Kind.InvalidResponse, "Invalid server address ${result.server}")
        val login = AppPasswordLogin(serverUrl, result.loginName, result.appPassword, userId = result.loginName)
        // The server hands out the result only once, so a failure here must not lose the login.
        // The user ID is only needed for the profile picture, and usually equals the login name.
        val userId = try {
            currentUserId(login)
        } catch (e: CospendException) {
            login.loginName
        }
        return login.copy(userId = userId)
    }

    /** Deletes the app password on the server, so it can't be used anymore. */
    suspend fun revoke(login: AppPasswordLogin) {
        val response = send {
            request("${login.serverUrl}/ocs/v2.php/core/apppassword") {
                method = HttpMethod.Delete
                ocsHeaders(login)
            }
        }
        // Already revoked in the web UI: nothing left to do.
        if (response.status != HttpStatusCode.Unauthorized) checkStatus(response)
    }

    private suspend fun currentUserId(login: AppPasswordLogin): String {
        val response = send {
            request("${login.serverUrl}/ocs/v2.php/cloud/user") {
                method = HttpMethod.Get
                ocsHeaders(login)
            }
        }
        return parse(response, OcsEnvelope.serializer(UserDto.serializer())).ocs.data.id
    }

    private fun HttpRequestBuilder.ocsHeaders(login: AppPasswordLogin) {
        header(HttpHeaders.Authorization, login.authorization)
        header("OCS-APIRequest", "true")
        header(HttpHeaders.Accept, "application/json")
    }

    private suspend fun send(block: suspend HttpClient.() -> HttpResponse): HttpResponse = try {
        client.block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw CospendException(CospendException.Kind.Network, e.message, e)
    }

    private suspend fun checkStatus(response: HttpResponse) {
        when (response.status) {
            HttpStatusCode.OK -> Unit
            HttpStatusCode.NotFound -> throw CospendException(CospendException.Kind.NotFound)
            HttpStatusCode.Unauthorized, HttpStatusCode.Forbidden ->
                throw CospendException(CospendException.Kind.Unauthorized)
            HttpStatusCode.TooManyRequests -> throw CospendException(CospendException.Kind.RateLimited)
            else -> throw CospendException(
                CospendException.Kind.Server,
                "HTTP ${response.status.value}: ${response.bodyAsText().take(200)}",
            )
        }
    }

    private suspend fun <T> parse(response: HttpResponse, serializer: KSerializer<T>): T {
        checkStatus(response)
        return try {
            CospendApi.json.decodeFromString(serializer, response.bodyAsText())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw CospendException(CospendException.Kind.InvalidResponse, e.message, e)
        }
    }

    @Serializable
    private class PollResult(val server: String, val loginName: String, val appPassword: String)

    @Serializable
    private class UserDto(val id: String)
}
