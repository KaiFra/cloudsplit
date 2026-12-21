package de.flkaiser.cloudsplit.api

import de.flkaiser.cloudsplit.link.AccountProject
import de.flkaiser.cloudsplit.link.NextcloudAccount
import de.flkaiser.cloudsplit.link.ProjectAccess
import de.flkaiser.cloudsplit.link.ProjectLink
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.UserAgent
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.appendPathSegments
import io.ktor.http.content.TextContent
import io.ktor.http.encodeURLPathPart
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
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
        /** The Nextcloud app or its account is gone, or Cloudsplit's access to it was revoked. */
        AccountUnavailable,
    }
}

/** A response as received, before Cospend's status codes are interpreted. */
class RawResponse(val status: Int, val body: ByteArray, headers: Map<String, String> = emptyMap()) {
    private val headers = headers.mapKeys { it.key.lowercase() }

    fun header(name: String): String? = headers[name.lowercase()]
}

/**
 * Sends requests with a [NextcloudAccount], through the Nextcloud app's network stack on Android.
 * Answers every HTTP status as a [RawResponse] and throws [CospendException] only when the request
 * couldn't be made ([CospendException.Kind.Network], [CospendException.Kind.AccountUnavailable]).
 */
interface AccountTransport {
    /**
     * @param path absolute path on the server, already URL-encoded, e.g. `/ocs/v2.php/apps/cospend/api/v1/projects`.
     * @param jsonBody request body sent as `application/json`, or null for none.
     */
    suspend fun execute(
        account: NextcloudAccount,
        method: HttpMethod,
        path: String,
        query: List<Pair<String, String>> = emptyList(),
        headers: Map<String, String> = emptyMap(),
        jsonBody: String? = null,
    ): RawResponse
}

fun createCospendHttpClient(engine: HttpClientEngine): HttpClient = HttpClient(engine) {
    expectSuccess = false
    install(HttpTimeout) {
        connectTimeoutMillis = 15_000
        requestTimeoutMillis = 30_000
    }
    install(UserAgent) { agent = "Cloudsplit" }
}

/**
 * Cospend's OCS API: the public one for share links
 * (`/ocs/v2.php/apps/cospend/api/v1/public/projects/{token}/{password}`) and the one for logged-in users
 * (`/ocs/v2.php/apps/cospend/api/v1/projects/{projectId}`), which answer with the same data.
 *
 * @param accountTransport sends requests for [AccountProject]s; without it they fail as
 *   [CospendException.Kind.AccountUnavailable].
 */
class CospendApi(private val client: HttpClient, private val accountTransport: AccountTransport? = null) {

    suspend fun getProject(access: ProjectAccess): ProjectInfoDto =
        send(HttpMethod.Get, access, emptyList(), ProjectInfoDto.serializer())

    /** Bills changed since [lastChanged] (server timestamp of the previous sync), or all bills if null. */
    suspend fun getBills(access: ProjectAccess, lastChanged: Long? = null): BillsDto =
        send(
            HttpMethod.Get, access, listOf("bills"), BillsDto.serializer(),
            query = listOfNotNull(lastChanged?.let { "lastChanged" to it.toString() }),
        )

    /** Bills in the project's trash bin. */
    suspend fun getTrashedBills(access: ProjectAccess): List<BillDto> =
        send(HttpMethod.Get, access, listOf("bills"), BillsDto.serializer(), query = listOf("deleted" to "1"))
            .bills.filter { it.deleted != 0 }

    /** Creates a bill and returns its server id. Needs participant access. */
    suspend fun createBill(access: ProjectAccess, bill: BillPayload): Long =
        send(HttpMethod.Post, access, listOf("bills"), Long.serializer(), body = bill.toJson())

    suspend fun editBill(access: ProjectAccess, billId: Long, bill: BillPayload) {
        send(HttpMethod.Put, access, listOf("bills", billId.toString()), JsonElement.serializer(), body = bill.toJson())
    }

    /**
     * Creates the copies of a repeating bill that are due now, instead of waiting for the server's
     * daily job. Returns how many were created.
     */
    suspend fun repeatBill(access: ProjectAccess, billId: Long): Int =
        send(HttpMethod.Get, access, listOf("bills", billId.toString(), "repeat"), JsonElement.serializer())
            .let { (it as? JsonArray)?.size ?: 0 }

    /** Moves the bill to the project's trash bin; a bill already in there is deleted for good. */
    suspend fun deleteBill(access: ProjectAccess, billId: Long) {
        send(HttpMethod.Delete, access, listOf("bills", billId.toString()), JsonElement.serializer())
    }

    /** Takes the bill out of the trash bin again. Needs participant access. */
    suspend fun restoreBill(access: ProjectAccess, billId: Long) {
        send(HttpMethod.Put, access, listOf("bills", billId.toString()), JsonElement.serializer(), body = """{"deleted":0}""")
    }

    /** Deletes every bill in the trash bin for good. Needs participant access. */
    suspend fun emptyTrash(access: ProjectAccess) {
        send(HttpMethod.Delete, access, listOf("trash-bin"), JsonElement.serializer())
    }

    /** Adds a member and returns it as created. Needs maintainer access. */
    suspend fun createMember(access: ProjectAccess, member: MemberPayload): MemberDto =
        send(HttpMethod.Post, access, listOf("members"), MemberDto.serializer(), body = json.encodeToString(MemberPayload.serializer(), member))

    /** Changes a member. Needs maintainer access. */
    suspend fun editMember(access: ProjectAccess, memberId: Long, member: MemberPayload) {
        val body = json.encodeToString(MemberEditPayload.serializer(), member.toEdit())
        send(HttpMethod.Put, access, listOf("members", memberId.toString()), JsonElement.serializer(), body = body)
    }

    /**
     * Deletes a member; Cospend only deactivates members that still have bills, trashed ones included.
     * Needs maintainer access.
     */
    suspend fun deleteMember(access: ProjectAccess, memberId: Long) {
        send(HttpMethod.Delete, access, listOf("members", memberId.toString()), JsonElement.serializer())
    }

    /**
     * Gives the Nextcloud user [userId] access to the project, so it shows up in their Cospend.
     * Linking a member with the user doesn't do that by itself; Cospend's web interface sends this
     * right after creating or editing such a member, with participant access. Needs participant
     * access. Cospend rejects users that already have a share, the owner and the caller.
     */
    suspend fun createUserShare(access: AccountProject, userId: String, accessLevel: Int = ACCESS_PARTICIPANT) {
        val body = json.encodeToString(UserSharePayload.serializer(), UserSharePayload(userId, accessLevel, manuallyAdded = false))
        send(HttpMethod.Post, access, listOf("user-share"), JsonElement.serializer(), body = body)
    }

    /** The account's Nextcloud user, with its display name. */
    suspend fun currentUser(account: NextcloudAccount): CurrentUserDto {
        val response = accountRequest(account, HttpMethod.Get, CURRENT_USER, emptyList(), null)
        return parse(response, CurrentUserDto.serializer())
    }

    /**
     * Creates a project owned by the [account] and returns it. Cospend takes the next free ID if
     * [id] is taken, so use the returned one.
     */
    suspend fun createProject(account: NextcloudAccount, id: String, name: String): ProjectInfoDto {
        val body = json.encodeToString(CreateProjectPayload.serializer(), CreateProjectPayload(id, name))
        val response = accountRequest(account, HttpMethod.Post, OCS_API + "projects", emptyList(), body)
        return parse(response, ProjectInfoDto.serializer())
    }

    /** Renames the project for everyone. Needs admin access. */
    suspend fun renameProject(access: ProjectAccess, name: String) = editProject(access, EditProjectPayload(name = name))

    /** Archives the project for everyone, or takes it out of the archive. Needs admin access. */
    suspend fun archiveProject(access: ProjectAccess, archived: Boolean) =
        editProject(access, EditProjectPayload(archivedTs = if (archived) ARCHIVED_NOW else ARCHIVED_UNSET))

    private suspend fun editProject(access: ProjectAccess, payload: EditProjectPayload) {
        val body = json.encodeToString(EditProjectPayload.serializer(), payload)
        send(HttpMethod.Put, access, emptyList(), JsonElement.serializer(), body = body)
    }

    /** Deletes the project with all its bills for everyone, for good. Needs admin access. */
    suspend fun deleteProject(access: ProjectAccess) {
        send(HttpMethod.Delete, access, emptyList(), JsonElement.serializer())
    }

    /** All projects the account owns or that are shared with it. */
    suspend fun listProjects(account: NextcloudAccount): List<ProjectInfoDto> {
        val response = accountRequest(account, HttpMethod.Get, OCS_API + "projects", emptyList(), null)
        return parse(response, ListSerializer(ProjectInfoDto.serializer()))
    }

    /**
     * Nextcloud users matching [search] by name, ID or e-mail, as offered when sharing (Nextcloud's
     * autocomplete, which Cospend's web interface uses for members too). The account's own user isn't
     * among them.
     */
    suspend fun searchUsers(account: NextcloudAccount, search: String, limit: Int = 10): List<NextcloudUserDto> {
        val query = listOf(
            "search" to search,
            // Like Cospend's web interface: no item to sort the results by.
            "itemType" to " ",
            "itemId" to " ",
            "shareTypes[]" to "0",
            "limit" to limit.toString(),
        )
        val response = accountRequest(account, HttpMethod.Get, AUTOCOMPLETE, query, null)
        return parse(response, ListSerializer(NextcloudUserDto.serializer())).filter { it.source == "users" }
    }

    private fun BillPayload.toJson(): String = json.encodeToString(BillPayload.serializer(), this)

    private suspend fun <T> send(
        method: HttpMethod,
        access: ProjectAccess,
        path: List<String>,
        serializer: KSerializer<T>,
        query: List<Pair<String, String>> = emptyList(),
        body: String? = null,
    ): T {
        val response = when (access) {
            is ProjectLink -> publicRequest(access, method, path, query, body)
            is AccountProject ->
                accountRequest(access.account, method, OCS_API + listOf("projects", access.projectId) + path, query, body)
        }
        return parse(response, serializer)
    }

    private suspend fun publicRequest(
        link: ProjectLink,
        method: HttpMethod,
        path: List<String>,
        query: List<Pair<String, String>>,
        body: String?,
    ): RawResponse {
        val url = URLBuilder(link.serverUrl).apply {
            appendPathSegments(
                OCS_API + listOf("public", "projects", link.projectId,
                    // The URL needs a password segment even if the share has none; Cospend ignores it then.
                    link.password.ifEmpty { NO_PASSWORD }) + path,
                encodeSlash = true,
            )
            query.forEach { (name, value) -> parameters.append(name, value) }
        }.build()

        return try {
            val response: HttpResponse = client.request(url) {
                this.method = method
                OCS_HEADERS.forEach { (name, value) -> header(name, value) }
                if (body != null) setBody(TextContent(body, ContentType.Application.Json))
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
    }

    private suspend fun accountRequest(
        account: NextcloudAccount,
        method: HttpMethod,
        path: List<String>,
        query: List<Pair<String, String>>,
        body: String?,
    ): RawResponse {
        val transport = accountTransport
            ?: throw CospendException(CospendException.Kind.AccountUnavailable, "No Nextcloud account support")
        val encodedPath = path.joinToString("/", prefix = "/") { it.encodeURLPathPart() }
        return transport.execute(account, method, encodedPath, query, OCS_HEADERS, body)
    }

    private fun <T> parse(response: RawResponse, serializer: KSerializer<T>): T {
        val body = response.body.decodeToString()
        when (response.status) {
            HttpStatusCode.OK.value -> Unit
            HttpStatusCode.Unauthorized.value, HttpStatusCode.Forbidden.value ->
                throw CospendException(CospendException.Kind.Unauthorized, errorMessage(body))
            HttpStatusCode.NotFound.value ->
                throw CospendException(CospendException.Kind.NotFound, errorMessage(body))
            HttpStatusCode.TooManyRequests.value ->
                throw CospendException(CospendException.Kind.RateLimited, errorMessage(body))
            HttpStatusCode.BadRequest.value ->
                throw CospendException(CospendException.Kind.Rejected, errorMessage(body))
            else -> throw CospendException(
                CospendException.Kind.Server,
                "HTTP ${response.status}" + (errorMessage(body)?.let { ": $it" } ?: ""),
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
    }.getOrNull() ?: runCatching {
        // Some endpoints answer with just a string, e.g. creating a member whose name is taken.
        json.decodeFromString(OcsEnvelope.serializer(String.serializer()), body).ocs.data.takeIf { it.isNotBlank() }
    }.getOrNull()

    companion object {
        private const val NO_PASSWORD = "no-pass"
        private val OCS_API = listOf("ocs", "v2.php", "apps", "cospend", "api", "v1")
        private val AUTOCOMPLETE = listOf("ocs", "v2.php", "core", "autocomplete", "get")
        private val CURRENT_USER = listOf("ocs", "v2.php", "cloud", "user")

        /** Access level that may add bills; what Cospend gives linked members. */
        const val ACCESS_PARTICIPANT = 2

        // Cospend's ProjectMapper::ARCHIVED_TS_NOW and ARCHIVED_TS_UNSET; its API docs name other values.
        private const val ARCHIVED_NOW = 0L
        private const val ARCHIVED_UNSET = -1L
        private val OCS_HEADERS = mapOf("OCS-APIRequest" to "true", HttpHeaders.Accept to "application/json")

        internal val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            coerceInputValues = true
            explicitNulls = false
            isLenient = true
        }
    }
}
