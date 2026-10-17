package de.flkaiser.cloudsplit.link

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ProjectLinkTest {

    @Test
    fun parsesWebShareLink() {
        assertEquals(
            ProjectLink("https://cloud.example.com", "abc123", ""),
            ProjectLink.parse("https://cloud.example.com/index.php/apps/cospend/s/abc123"),
        )
    }

    @Test
    fun parsesWebShareLinkWithSubpathAndPrettyUrls() {
        assertEquals(
            ProjectLink("https://example.com/nextcloud", "abc123", ""),
            ProjectLink.parse("  https://example.com/nextcloud/apps/cospend/s/abc123  "),
        )
    }

    @Test
    fun parsesCospendSchemeLink() {
        assertEquals(
            ProjectLink("https://cloud.example.com", "trip", "secret"),
            ProjectLink.parse("cospend://cloud.example.com/trip/secret"),
        )
        assertEquals(
            ProjectLink("https://example.com:8443/nc", "trip", "p@ss word"),
            ProjectLink.parse("cospend://example.com:8443/nc/trip/p%40ss%20word"),
        )
    }

    @Test
    fun trailingSlashMeansNoPassword() {
        assertEquals(
            ProjectLink("https://cloud.example.com", "abc123", ""),
            ProjectLink.parse("cospend://cloud.example.com/abc123/"),
        )
    }

    @Test
    fun cospendHttpSchemeUsesHttp() {
        val link = ProjectLink.parse("cospend+http://192.168.1.5:8080/trip/pw")
        assertEquals(ProjectLink("http://192.168.1.5:8080", "trip", "pw"), link)
        assertEquals(false, link?.isSecure)
    }

    @Test
    fun rejectsOtherLinks() {
        assertNull(ProjectLink.parse(""))
        assertNull(ProjectLink.parse("hello"))
        assertNull(ProjectLink.parse("https://cloud.example.com/index.php/apps/files"))
        assertNull(ProjectLink.parse("ihatemoney://ihatemoney.org/demo/demo"))
        assertNull(ProjectLink.parse("cospend://cloud.example.com/onlyone"))
        // Cospend share tokens are 4-64 letters and digits.
        assertNull(ProjectLink.parse("https://cloud.example.com/apps/cospend/s/my-project"))
        assertNull(ProjectLink.parse("cospend://cloud.example.com/abc/pw"))
    }

    @Test
    fun normalizesManualServerUrl() {
        assertEquals("https://cloud.example.com", ProjectLink.normalizeServerUrl("cloud.example.com/"))
        assertEquals(
            "https://example.com/nextcloud",
            ProjectLink.normalizeServerUrl("https://example.com/nextcloud/index.php/apps/cospend/"),
        )
        assertEquals("http://localhost:8080", ProjectLink.normalizeServerUrl("http://localhost:8080"))
        assertNull(ProjectLink.normalizeServerUrl("ftp://cloud.example.com"))
        assertNull(ProjectLink.normalizeServerUrl("not a url"))
    }

    @Test
    fun manualRequiresProjectId() {
        assertEquals(ProjectLink("https://cloud.example.com", "trip", ""), ProjectLink.manual("cloud.example.com", " trip ", ""))
        assertNull(ProjectLink.manual("cloud.example.com", " ", "pw"))
        assertNull(ProjectLink.manual("cloud.example.com", "not a token", "pw"))
    }
}
