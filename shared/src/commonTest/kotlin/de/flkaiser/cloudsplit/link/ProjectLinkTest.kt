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
    fun parsesLinkFromCospendShareDialog() {
        // Cospend's QR code link, with its placeholder for shares without password.
        assertEquals(
            ProjectLink("https://example.com/nextcloud", "0f3a9c2b7e5d41a8b6c3d2e1f0a9b8c7", "no-pass"),
            ProjectLink.parse("cospend://example.com/nextcloud/0f3a9c2b7e5d41a8b6c3d2e1f0a9b8c7/no-pass"),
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
    fun recognizesOldMoneyBusterAccountLinks() {
        assertNull(ProjectLink.parse("cospend://cloud.example.com/elsa_franz/"))
        assertEquals(
            AccountProjectLink("https://cloud.example.com", "elsa_franz"),
            ProjectLink.parseAccountLink("cospend://cloud.example.com/elsa_franz/"),
        )
        assertNull(ProjectLink.parseAccountLink("cospend://cloud.example.com/abc123/pw"))
        assertNull(ProjectLink.parseAccountLink("https://cloud.example.com/apps/cospend/s/my-project"))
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

    @Test
    fun buildsAppLinkThatParsesBack() {
        val links = listOf(
            ProjectLink("https://cloud.example.com", "trip", "secret"),
            ProjectLink("https://example.com:8443/nc", "trip", "p@ss word/?#"),
            ProjectLink("http://192.168.1.5", "trip", ""),
        )
        for (link in links) assertEquals(link, ProjectLink.parse(link.toAppLink()), link.toAppLink())
        assertEquals("cospend://cloud.example.com/trip/secret", links[0].toAppLink())
        assertEquals("cospend+http://192.168.1.5/trip/", links[2].toAppLink())
    }

    @Test
    fun buildsWebLinkWithoutPassword() {
        val link = ProjectLink("https://example.com/nc", "trip", "secret")
        assertEquals("https://example.com/nc/index.php/apps/cospend/s/trip", link.toWebLink())
        assertEquals(link.copy(password = ""), ProjectLink.parse(link.toWebLink()))
    }

    @Test
    fun findsLinkInSharedText() {
        assertEquals(
            "https://cloud.example.com/index.php/apps/cospend/s/abc123",
            ProjectLink.findLink("Join our trip:\nhttps://cloud.example.com/index.php/apps/cospend/s/abc123."),
        )
        assertEquals(
            "cospend://cloud.example.com/trip/secret",
            ProjectLink.findLink("Trip (cospend://cloud.example.com/trip/secret)"),
        )
        assertEquals(
            "cospend://cloud.example.com/trip/pass.",
            ProjectLink.findLink("cospend://cloud.example.com/trip/pass."),
        )
        assertEquals("cospend://cloud.example.com/42/", ProjectLink.findLink("old link cospend://cloud.example.com/42/"))
    }

    @Test
    fun findsNoLinkInOtherText() {
        assertNull(ProjectLink.findLink("See https://example.com/photos and bring cash"))
        assertNull(ProjectLink.findLink(""))
    }
}
