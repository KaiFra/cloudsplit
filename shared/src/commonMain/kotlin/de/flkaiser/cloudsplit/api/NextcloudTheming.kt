package de.flkaiser.cloudsplit.api

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Reads the primary color an admin set in Nextcloud's theming settings, from the capabilities
 * (`/ocs/v2.php/cloud/capabilities`), which Nextcloud serves without login.
 */
class NextcloudTheming(private val client: HttpClient) {

    /** The theming color as `0xRRGGBB`, or null if the server can't be reached or has none. */
    suspend fun color(serverUrl: String): Int? {
        val body = try {
            val response = client.get("$serverUrl/ocs/v2.php/cloud/capabilities?format=json") {
                header("OCS-APIRequest", "true")
                header(HttpHeaders.Accept, "application/json")
            }
            if (response.status != HttpStatusCode.OK) return null
            response.bodyAsText()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return null
        }
        return parseColor(body)
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** The `theming.color` of a capabilities response, or null. */
        fun parseColor(body: String): Int? = runCatching {
            val capabilities = json.parseToJsonElement(body).jsonObject["ocs"]!!.jsonObject["data"]!!
                .jsonObject["capabilities"] as JsonObject
            val theming = capabilities["theming"]?.jsonObject ?: return null
            parseHex(theming["color"]?.jsonPrimitive?.content ?: return null)
        }.getOrNull()

        /** `#0082c9` or the short form `#08c` as `0xRRGGBB`. */
        fun parseHex(value: String): Int? {
            val hex = value.trim().removePrefix("#")
            val full = when (hex.length) {
                3 -> hex.map { "$it$it" }.joinToString("")
                6 -> hex
                else -> return null
            }
            return full.toIntOrNull(16)
        }
    }
}
