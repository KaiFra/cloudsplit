package de.flkaiser.cloudsplit.testing

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import de.flkaiser.cloudsplit.api.AccountTransport
import de.flkaiser.cloudsplit.api.CospendApi
import de.flkaiser.cloudsplit.api.CospendException
import de.flkaiser.cloudsplit.api.RawResponse
import de.flkaiser.cloudsplit.api.createCospendHttpClient
import de.flkaiser.cloudsplit.data.ProjectRepository
import de.flkaiser.cloudsplit.db.CloudsplitDatabase
import de.flkaiser.cloudsplit.link.AccountProject
import de.flkaiser.cloudsplit.link.NextcloudAccount
import de.flkaiser.cloudsplit.link.ProjectLink
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.decodeURLPart
import io.ktor.util.flattenEntries
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.util.Properties

data class ServerMember(
    val id: Long,
    val name: String,
    val weight: Double = 1.0,
    val activated: Boolean = true,
    val userId: String? = null,
)

data class ServerBill(
    val id: Long,
    val what: String,
    val amount: Double,
    val payer: Long,
    val owers: List<Long>,
    /** Unix seconds; the default is in November 2023. */
    val timestamp: Long = 1_700_000_000 + id,
    val categoryId: Long = 0,
    val paymentModeId: Long = 0,
    val comment: String = "",
    val inTrash: Boolean = false,
)

/** A Cospend project on [FakeNextcloud]. By default Alice, Bob and the deactivated Carol, who has weight 2. */
class ServerProject(
    val id: String = "trip",
    var name: String = "Trip",
    /** 1 viewer, 2 participant, 3 maintainer, 4 admin. */
    var accessLevel: Int = 4,
    var archived: Boolean = false,
    members: List<ServerMember> = listOf(
        ServerMember(1, "Alice"),
        ServerMember(2, "Bob", userId = "bob"),
        ServerMember(3, "Carol", weight = 2.0, activated = false),
    ),
) {
    val members = members.toMutableList()
    val bills = mutableListOf<ServerBill>()

    val activeBills get() = bills.filterNot { it.inTrash }
    val trash get() = bills.filter { it.inTrash }
}

/**
 * A Nextcloud server with Cospend that keeps its projects in memory, reached like the real one: through
 * share links and logged-in accounts. ViewModel tests use it below a real [ProjectRepository] and database.
 */
class FakeNextcloud(dispatcher: CoroutineDispatcher) {

    /** What the server got, as "METHOD path" with the path after Cospend's API or the server address. */
    val requests = mutableListOf<String>()

    /** Answers matching requests, given as in [requests], with an error status; [OFFLINE] breaks the connection. */
    var failWith: (request: String) -> Int? = { null }

    /** While set, answers wait for it, to look at the state during a request. */
    var hold: CompletableDeferred<Unit>? = null

    val projects = mutableListOf(ServerProject())
    val project get() = projects.first()

    /** Nextcloud users by ID, for the user search. */
    val users = mutableMapOf<String, String>()

    /** What polling for a started login answers, as login name and app password; null while the user isn't done. */
    var loginResult: Pair<String, String>? = null

    private var nextId = 100L

    val client: HttpClient = createCospendHttpClient(
        MockEngine(
            MockEngineConfig().apply {
                this.dispatcher = dispatcher
                addHandler { request ->
                    val reply = answer(
                        request.method, request.url.encodedPath, request.url.parameters.flattenEntries(),
                        request.body.toByteArray().decodeToString(),
                    )
                    respond(reply.body, HttpStatusCode.fromValue(reply.status))
                }
            },
        ),
    )

    private val accountTransport = object : AccountTransport {
        override suspend fun execute(
            account: NextcloudAccount,
            method: HttpMethod,
            path: String,
            query: List<Pair<String, String>>,
            headers: Map<String, String>,
            jsonBody: String?,
        ): RawResponse = try {
            answer(method, path, query, jsonBody.orEmpty())
        } catch (e: IOException) {
            throw CospendException(CospendException.Kind.Network, e.message, e)
        }
    }

    init {
        // Robolectric tests run in their own class loader, where the JDBC driver isn't found by itself.
        Class.forName("org.sqlite.JDBC")
    }

    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties().apply { put("foreign_keys", "true") })
        .also { CloudsplitDatabase.Schema.create(it) }

    val repository = ProjectRepository(
        db = CloudsplitDatabase(driver),
        api = CospendApi(client, accountTransport),
        ioDispatcher = dispatcher,
        clock = { NOW_MILLIS },
    )

    /** Joins [project] on this device with its share link and returns the local id. */
    suspend fun joinByLink(): Long = repository.join(LINK)

    /** Joins [project] on this device with [ACCOUNT] and returns the local id. */
    suspend fun joinByAccount(): Long = repository.join(AccountProject(ACCOUNT, project.id))

    /** Local member ids by name. */
    suspend fun memberIds(projectId: Long): Map<String, Long> =
        repository.editorData(projectId).members.associate { it.name to it.id }

    private suspend fun answer(method: HttpMethod, path: String, query: List<Pair<String, String>>, body: String): RawResponse {
        val segments = path.substringAfter(COSPEND_API, path).trim('/').split('/').map { it.decodeURLPart() }
            // Share links name the project by token and password.
            .let { if (it.first() == "public") listOf("projects", it[2]) + it.drop(4) else it }
        val request = "${method.value} ${segments.joinToString("/")}"
        requests += request
        hold?.await()
        when (val status = failWith(request)) {
            null -> Unit
            OFFLINE -> throw IOException("Offline")
            else -> return RawResponse(status, ocs(buildJsonObject { put("message", "Failed") }).encodeToByteArray())
        }
        return when {
            path == "/index.php/login/v2" -> json(loginFlow().toString())
            path == "/login/v2/poll" -> loginResult?.let { (name, password) ->
                json(
                    buildJsonObject {
                        put("server", SERVER)
                        put("loginName", name)
                        put("appPassword", password)
                    }.toString(),
                )
            } ?: RawResponse(404, "[]".encodeToByteArray())
            path == "/ocs/v2.php/core/apppassword" -> json(ocs(JsonArray(emptyList())))
            path == "/ocs/v2.php/cloud/user" -> json(
                ocs(
                    buildJsonObject {
                        put("id", USER_ID)
                        put("display-name", "Kai K.")
                    },
                ),
            )
            path == "/ocs/v2.php/core/autocomplete/get" -> json(ocs(userSearch(query.first { it.first == "search" }.second)))
            segments == listOf("projects") && method == HttpMethod.Get -> json(ocs(JsonArray(projects.map { it.info() })))
            segments == listOf("projects") -> {
                val created = parse(body)
                val project = ServerProject(created.text("id")!!, created.text("name")!!, members = emptyList())
                projects += project
                json(ocs(project.info()))
            }
            segments.first() == "projects" -> {
                val project = projects.firstOrNull { it.id == segments[1] }
                    ?: return RawResponse(404, ocs(JsonNull).encodeToByteArray())
                if (segments.size == 2 && method == HttpMethod.Delete) {
                    projects -= project
                    return json(ocs(buildJsonObject { put("message", "DELETED") }))
                }
                json(ocs(project.answer(method, segments.drop(2), query, body)))
            }
            else -> error("Unexpected request: $method $path")
        }
    }

    private fun ServerProject.answer(
        method: HttpMethod,
        path: List<String>,
        query: List<Pair<String, String>>,
        body: String,
    ): JsonElement {
        val id = path.getOrNull(1)?.toLong()
        when (path.firstOrNull()) {
            null -> {
                if (method == HttpMethod.Get) return info()
                val change = parse(body)
                change.text("name")?.let { name = it }
                // Like Cospend: -1 takes the project out of the archive, 0 archives it now.
                change.text("archivedTs")?.let { archived = it != "-1" }
            }
            "bills" -> when (method) {
                HttpMethod.Get -> return billList(if ("deleted" to "1" in query) trash else activeBills)
                HttpMethod.Post -> return JsonPrimitive(nextId++).also { bills += parse(body).toBill(it.long) }
                HttpMethod.Put -> bills.replaceAll { bill ->
                    when {
                        bill.id != id -> bill
                        body == """{"deleted":0}""" -> bill.copy(inTrash = false)
                        else -> parse(body).toBill(bill.id)
                    }
                }
                HttpMethod.Delete -> {
                    // Like Cospend: a bill in the trash bin is deleted for good.
                    val bill = bills.first { it.id == id }
                    bills -= bill
                    if (!bill.inTrash) bills += bill.copy(inTrash = true)
                }
            }
            "trash-bin" -> bills.removeAll { it.inTrash }
            "members" -> when (method) {
                HttpMethod.Post -> {
                    val member = parse(body).toMember(nextId++)
                    members += member
                    return member.json()
                }
                HttpMethod.Put -> members.replaceAll { if (it.id == id) parse(body).toMember(it.id) else it }
                HttpMethod.Delete -> members.removeAll { it.id == id }
            }
            "user-share" -> Unit
            else -> error("Unexpected request: $method $path")
        }
        return JsonPrimitive("")
    }

    private fun ServerProject.info() = buildJsonObject {
        put("id", id)
        put("name", name)
        put("currencyname", "€")
        put("myaccesslevel", accessLevel)
        put("archived_ts", if (archived) 1_700_000_000L else null)
        put("userid", USER_ID)
        put("members", JsonArray(members.map { it.json() }))
        putJsonArray("currencies") {
            addJsonObject {
                put("id", 1)
                put("name", "USD")
                put("exchange_rate", 0.92)
            }
        }
        putJsonObject("categories") {
            putJsonObject("5") {
                put("id", 5)
                put("name", "Food")
                put("icon", "🍕")
                put("color", "#ff0000")
            }
        }
        putJsonObject("paymentmodes") {
            putJsonObject("2") {
                put("id", 2)
                put("name", "Card")
                put("icon", "💳")
                put("color", "#00ff00")
            }
        }
    }

    private fun ServerProject.billList(list: List<ServerBill>) = buildJsonObject {
        put("timestamp", 1_700_000_100)
        put("allBillIds", buildJsonArray { activeBills.forEach { add(it.id) } })
        putJsonArray("bills") {
            list.forEach { bill ->
                addJsonObject {
                    put("id", bill.id)
                    put("what", bill.what)
                    put("amount", bill.amount)
                    put("payer_id", bill.payer)
                    put("owerIds", buildJsonArray { bill.owers.forEach { add(it) } })
                    put("timestamp", bill.timestamp)
                    put("categoryid", bill.categoryId)
                    put("paymentmodeid", bill.paymentModeId)
                    put("comment", bill.comment)
                    put("deleted", if (bill.inTrash) 1 else 0)
                }
            }
        }
    }

    private fun ServerMember.json() = buildJsonObject {
        put("id", id)
        put("name", name)
        put("weight", weight)
        put("activated", activated)
        put("userid", userId)
    }

    private fun JsonObject.toBill(id: Long) = ServerBill(
        id = id,
        what = text("what")!!,
        amount = getValue("amount").jsonPrimitive.double,
        payer = getValue("payer").jsonPrimitive.long,
        owers = text("payedFor")!!.split(',').map { it.toLong() }.sorted(),
        timestamp = getValue("timestamp").jsonPrimitive.long,
        categoryId = getValue("categoryId").jsonPrimitive.long,
        paymentModeId = getValue("paymentModeId").jsonPrimitive.long,
        comment = text("comment")!!,
    )

    /** New members are sent with `active`, changed ones with `activated`. */
    private fun JsonObject.toMember(id: Long) = ServerMember(
        id = id,
        name = text("name")!!,
        weight = getValue("weight").jsonPrimitive.double,
        activated = text("active")?.let { it == "1" } ?: (text("activated") == "true"),
        userId = text("userId")?.ifEmpty { null },
    )

    private fun loginFlow() = buildJsonObject {
        put("login", LOGIN_PAGE)
        putJsonObject("poll") {
            put("token", "poll-token")
            put("endpoint", "$SERVER/login/v2/poll")
        }
    }

    private fun userSearch(search: String) = buildJsonArray {
        users.filter { (id, name) -> id.contains(search, true) || name.contains(search, true) }.forEach { (id, name) ->
            addJsonObject {
                put("id", id)
                put("label", name)
                put("source", "users")
            }
        }
    }

    private fun parse(body: String) = Json.parseToJsonElement(body).jsonObject
    private fun JsonObject.text(name: String) = get(name)?.jsonPrimitive?.contentOrNull
    private fun ocs(data: JsonElement) = """{"ocs":{"meta":{"status":"ok","statuscode":200,"message":"OK"},"data":$data}}"""
    private fun json(text: String) = RawResponse(200, text.encodeToByteArray())

    companion object {
        const val SERVER = "https://cloud.example.com"
        const val LOGIN_PAGE = "$SERVER/login/v2/flow/abc"
        const val USER_ID = "kai"
        const val NOW_MILLIS = 1_700_500_000_000L

        /** For [failWith]: the server can't be reached. */
        const val OFFLINE = 0

        val LINK = ProjectLink(SERVER, "trip", "secret")
        val ACCOUNT = NextcloudAccount("kai@cloud.example.com", SERVER)

        private const val COSPEND_API = "/ocs/v2.php/apps/cospend/api/v1/"
    }
}
