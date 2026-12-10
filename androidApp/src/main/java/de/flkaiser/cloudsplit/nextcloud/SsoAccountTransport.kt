package de.flkaiser.cloudsplit.nextcloud

import android.content.Context
import com.google.gson.Gson
import com.nextcloud.android.sso.AccountImporter
import com.nextcloud.android.sso.QueryParam
import com.nextcloud.android.sso.aidl.NextcloudRequest
import com.nextcloud.android.sso.api.NextcloudAPI
import com.nextcloud.android.sso.exceptions.NextcloudFilesAppAccountNotFoundException
import com.nextcloud.android.sso.exceptions.NextcloudFilesAppAccountPermissionNotGrantedException
import com.nextcloud.android.sso.exceptions.NextcloudFilesAppNotInstalledException
import com.nextcloud.android.sso.exceptions.NextcloudFilesAppNotSupportedException
import com.nextcloud.android.sso.exceptions.NextcloudHttpRequestFailedException
import com.nextcloud.android.sso.exceptions.NoCurrentAccountSelectedException
import com.nextcloud.android.sso.exceptions.TokenMismatchException
import de.flkaiser.cloudsplit.api.AccountTransport
import de.flkaiser.cloudsplit.api.CospendException
import de.flkaiser.cloudsplit.api.RawResponse
import de.flkaiser.cloudsplit.link.NextcloudAccount
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Sends requests through the Nextcloud Files app (single sign-on), which holds the login and handles
 * certificates and two-factor authentication. Cloudsplit never sees the password.
 */
class SsoAccountTransport(context: Context) : AccountTransport {
    private val context = context.applicationContext

    /** One connection to the Files app per account, opened on first use. */
    private val apis = ConcurrentHashMap<String, NextcloudAPI>()

    private fun api(account: NextcloudAccount): NextcloudAPI = apis.getOrPut(account.name) {
        val ssoAccount = AccountImporter.getSingleSignOnAccount(context, account.name)
        NextcloudAPI(context, ssoAccount, Gson(), object : NextcloudAPI.ApiConnectedListener {
            override fun onConnected() = Unit
            // Reconnect on the next request, e.g. after the Files app was updated.
            override fun onError(ex: Exception) {
                apis.remove(account.name)?.close()
            }
        })
    }

    override suspend fun execute(
        account: NextcloudAccount,
        method: HttpMethod,
        path: String,
        query: List<Pair<String, String>>,
        headers: Map<String, String>,
        jsonBody: String?,
    ): RawResponse = withContext(Dispatchers.IO) {
        val requestHeaders = buildMap<String, List<String>> {
            headers.forEach { (name, value) ->
                // The SSO library adds this header itself and rejects requests that already carry it.
                if (!name.equals(OCS_API_REQUEST, ignoreCase = true)) put(name, listOf(value))
            }
            if (jsonBody != null) put("Content-Type", listOf("application/json"))
        }
        val request = NextcloudRequest.Builder()
            .setMethod(method.value)
            .setUrl(path)
            .setParameter(query.map { (name, value) -> QueryParam(name, value) })
            .setHeader(requestHeaders)
            .apply { if (jsonBody != null) setRequestBody(jsonBody) }
            .build()
        try {
            val response = api(account).performNetworkRequestV2(request)
            val body = response.body.use { it.readBytes() }
            RawResponse(200, body, response.plainHeaders.orEmpty().associate { it.name to it.value })
        } catch (e: CancellationException) {
            throw e
        } catch (e: NextcloudHttpRequestFailedException) {
            // The Files app only tells the status; Cospend's error text is lost.
            RawResponse(e.statusCode, ByteArray(0))
        } catch (e: Exception) {
            throw CospendException(
                if (e.isAccountProblem()) CospendException.Kind.AccountUnavailable else CospendException.Kind.Network,
                e.message,
                e,
            )
        }
    }

    private companion object {
        const val OCS_API_REQUEST = "OCS-APIRequest"
    }

    private fun Exception.isAccountProblem() =
        this is NextcloudFilesAppAccountNotFoundException ||
            this is NextcloudFilesAppNotInstalledException ||
            this is NextcloudFilesAppNotSupportedException ||
            this is NextcloudFilesAppAccountPermissionNotGrantedException ||
            this is NoCurrentAccountSelectedException ||
            this is TokenMismatchException
}
