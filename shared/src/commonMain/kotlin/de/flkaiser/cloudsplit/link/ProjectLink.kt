package de.flkaiser.cloudsplit.link

import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.decodeURLPart
import io.ktor.http.encodeURLPathPart
import io.ktor.http.encodedPath
import io.ktor.http.isSecure

/**
 * Everything needed to access a Cospend project through its public API.
 *
 * @param serverUrl Nextcloud base URL without trailing slash, e.g. `https://cloud.example.com/nextcloud`.
 * @param projectId share token of the project (Cospend's public API only accepts share tokens).
 * @param password project password, empty if the share has none.
 */
data class ProjectLink(override val serverUrl: String, val projectId: String, val password: String) : ProjectAccess {

    val isSecure: Boolean get() = Url(serverUrl).protocol.isSecure()

    /**
     * `cospend://` link with share token and password, like the QR code in Cospend's share dialog.
     * Opens in Cloudsplit and MoneyBuster.
     */
    fun toAppLink(): String {
        val url = Url(serverUrl)
        val scheme = if (url.protocol == URLProtocol.HTTPS) "cospend" else "cospend+http"
        val port = url.specifiedPort.takeIf { it != 0 && it != url.protocol.defaultPort }?.let { ":$it" }.orEmpty()
        val path = url.encodedPath.trimEnd('/')
        return "$scheme://${url.host}$port$path/${projectId.encodeURLPathPart()}/${password.encodeURLPathPart()}"
    }

    /** Cospend's web share link. Opens the project in a browser; doesn't contain the password. */
    fun toWebLink(): String = "$serverUrl$COSPEND_PATH/s/${projectId.encodeURLPathPart()}"

    companion object {
        private const val COSPEND_PATH = "/index.php/apps/cospend"

        /** Same rule as Cospend's public API routes. */
        private val TOKEN_REGEX = Regex("^[a-zA-Z0-9]{4,64}$")

        private val WHITESPACE = Regex("\\s+")

        fun isValidToken(token: String): Boolean = TOKEN_REGEX.matches(token)

        /**
         * Parses a share link. Supported formats:
         * - `https://host[/path]/index.php/apps/cospend/s/<token>` (web share link, also without `index.php`)
         * - `cospend://host[:port][/path]/<projectId>/<password>`, password empty if the link ends with `/`
         * - `cospend+http://…` like above, for servers without HTTPS
         */
        fun parse(input: String): ProjectLink? {
            val url = parseUrl(input) ?: return null
            return when (url.protocol.name) {
                "cospend", "cospend+http" -> parseSchemeLink(url)?.takeIf { isValidToken(it.projectId) }
                "https", "http" -> parseWebLink(url)
                else -> null
            }
        }

        /**
         * Parses a `cospend://` link that holds a project ID instead of a share token, as the old MoneyBuster
         * shared projects joined with a Nextcloud account. Null for anything else, including valid share links.
         */
        fun parseAccountLink(input: String): AccountProjectLink? {
            val url = parseUrl(input) ?: return null
            if (url.protocol.name != "cospend" && url.protocol.name != "cospend+http") return null
            val link = parseSchemeLink(url) ?: return null
            if (isValidToken(link.projectId) || link.projectId.isBlank()) return null
            return AccountProjectLink(link.serverUrl, link.projectId)
        }

        /**
         * Finds the first project link in a text, e.g. a shared message like "Join our trip: https://…".
         * Returns the link as written, or null if the text contains none.
         */
        fun findLink(text: String): String? = text
            .split(WHITESPACE)
            // Try the word as is first: a password at the end of a cospend:// link may end with a dot.
            .flatMap { listOf(it, it.trim('<', '>', '(', ')', '[', ']', '"', '\'', ',', ';', '.', '!', '?')) }
            .firstOrNull { it.isNotEmpty() && (parse(it) != null || parseAccountLink(it) != null) }

        private fun parseUrl(input: String): Url? =
            runCatching { Url(input.trim()) }.getOrNull()?.takeIf { it.host.isNotBlank() }

        /** Builds a link from manually entered values, or null if they are invalid. */
        fun manual(server: String, projectId: String, password: String): ProjectLink? {
            val serverUrl = normalizeServerUrl(server) ?: return null
            val token = projectId.trim()
            if (!isValidToken(token)) return null
            return ProjectLink(serverUrl, token, password)
        }

        /** Adds `https://` if missing and strips trailing slashes and the Cospend app path. */
        fun normalizeServerUrl(server: String): String? {
            var text = server.trim()
            if (text.isEmpty()) return null
            if (!text.contains("://")) text = "https://$text"
            val url = runCatching { Url(text) }.getOrNull() ?: return null
            if (url.protocol != URLProtocol.HTTPS && url.protocol != URLProtocol.HTTP) return null
            if (url.host.isBlank() || !url.host.contains('.') && url.host != "localhost") return null
            val path = url.encodedPath.trimEnd('/')
                .removeSuffix(COSPEND_PATH)
                .removeSuffix("/apps/cospend")
                .trimEnd('/')
            return URLBuilder(url).apply {
                encodedPath = path
                encodedParameters.clear()
                fragment = ""
            }.buildString().trimEnd('/')
        }

        private fun parseSchemeLink(url: Url): ProjectLink? {
            val segments = url.rawSegments
            val endsWithSlash = segments.lastOrNull() == ""
            val parts = segments.filter { it.isNotEmpty() }
            val (projectId, password, basePath) = when {
                endsWithSlash && parts.isNotEmpty() -> Triple(parts.last(), "", parts.dropLast(1))
                parts.size >= 2 -> Triple(parts[parts.size - 2], parts.last(), parts.dropLast(2))
                else -> return null
            }
            val protocol = if (url.protocol.name == "cospend+http") URLProtocol.HTTP else URLProtocol.HTTPS
            val server = URLBuilder(protocol = protocol, host = url.host, port = url.specifiedPort).apply {
                encodedPath = basePath.joinToString("/", prefix = if (basePath.isEmpty()) "" else "/")
            }.buildString().trimEnd('/')
            return ProjectLink(server, decode(projectId), decode(password))
        }

        private fun parseWebLink(url: Url): ProjectLink? {
            val parts = url.rawSegments.filter { it.isNotEmpty() }
            val shareIndex = parts.indexOfLast { it == "s" }
            if (shareIndex < 2 || shareIndex != parts.size - 2) return null
            if (parts[shareIndex - 1] != "cospend" || parts[shareIndex - 2] != "apps") return null
            val server = normalizeServerUrl(
                URLBuilder(url).apply { encodedPath = "/" + parts.take(shareIndex).joinToString("/") }.buildString()
            ) ?: return null
            val token = decode(parts.last())
            if (!isValidToken(token)) return null
            return ProjectLink(server, token, "")
        }

        private fun decode(segment: String): String = segment.decodeURLPart()
    }
}

/** A Cospend project addressed by its ID, which only a logged-in Nextcloud user can access. */
data class AccountProjectLink(val serverUrl: String, val projectId: String)
