package de.flkaiser.cloudsplit.api

import de.flkaiser.cloudsplit.link.NextcloudAccount
import io.ktor.http.HttpMethod

/** Records account requests and answers them with [respond]. */
class FakeAccountTransport(
    var respond: (Request) -> RawResponse = { RawResponse(200, Fixtures.projectInfo().encodeToByteArray()) },
) : AccountTransport {

    data class Request(
        val account: NextcloudAccount,
        val method: HttpMethod,
        val path: String,
        val query: List<Pair<String, String>>,
        val headers: Map<String, String>,
        val jsonBody: String?,
    )

    val requests = mutableListOf<Request>()

    override suspend fun execute(
        account: NextcloudAccount,
        method: HttpMethod,
        path: String,
        query: List<Pair<String, String>>,
        headers: Map<String, String>,
        jsonBody: String?,
    ): RawResponse {
        val request = Request(account, method, path, query, headers, jsonBody)
        requests += request
        return respond(request)
    }
}
