package de.flkaiser.cloudsplit.link

import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.decodeURLPart
import io.ktor.http.encodedPath
import io.ktor.http.isSecure

/**
 * Everything needed to access a Cospend project through its public API.
 *
 * @param serverUrl Nextcloud base URL without trailing slash, e.g. `https://cloud.example.com/nextcloud`.
 * @param projectId project id or share token.
 * @param password project password, empty if the share has none.
 */
data class ProjectLink(val serverUrl: String, val projectId: String, val password: String) {

    val isSecure: Boolean get() = Url(serverUrl).protocol.isSecure()

    companion object {
        private const val COSPEND_PATH = "/index.php/apps/cospend"

        /**
         * Parses a share link. Supported formats:
         * - `https://host[/path]/index.php/apps/cospend/s/<token>` (web share link, also without `index.php`)
         * - `cospend://host[:port][/path]/<projectId>/<password>`, password empty if the link ends with `/`
         * - `cospend+http://…` like above, for servers without HTTPS
         */
        fun parse(input: String): ProjectLink? {
            val url = runCatching { Url(input.trim()) }.getOrNull() ?: return null
            if (url.host.isBlank()) return null
            return when (url.protocol.name) {
                "cospend", "cospend+http" -> parseSchemeLink(url)
                "https", "http" -> parseWebLink(url)
                else -> null
            }
        }

        /** Builds a link from manually entered values, or null if they are invalid. */
        fun manual(server: String, projectId: String, password: String): ProjectLink? {
            val serverUrl = normalizeServerUrl(server) ?: return null
            if (projectId.isBlank()) return null
            return ProjectLink(serverUrl, projectId.trim(), password)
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
            return ProjectLink(server, decode(parts.last()), "")
        }

        private fun decode(segment: String): String = segment.decodeURLPart()
    }
}
