package de.flkaiser.cloudsplit.nextcloud

import de.flkaiser.cloudsplit.api.AccountTransport
import de.flkaiser.cloudsplit.api.RawResponse
import de.flkaiser.cloudsplit.link.NextcloudAccount
import io.ktor.http.HttpMethod

/**
 * Sends account requests with Cloudsplit's own login if there is one for the account, otherwise
 * through the Nextcloud app (single sign-on). Both name accounts `user@host`, so a project joined with
 * one keeps working with the other for the same user.
 */
class NextcloudAccountTransport(
    private val logins: AppPasswordLogins,
    private val appPassword: AccountTransport,
    private val sso: AccountTransport,
) : AccountTransport {

    override suspend fun execute(
        account: NextcloudAccount,
        method: HttpMethod,
        path: String,
        query: List<Pair<String, String>>,
        headers: Map<String, String>,
        jsonBody: String?,
    ): RawResponse {
        val transport = if (logins.get(account.name) != null) appPassword else sso
        return transport.execute(account, method, path, query, headers, jsonBody)
    }
}
