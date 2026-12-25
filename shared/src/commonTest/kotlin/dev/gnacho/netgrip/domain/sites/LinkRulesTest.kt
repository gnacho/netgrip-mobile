package dev.gnacho.netgrip.domain.sites

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LinkRulesTest {

    @Test
    fun tailscaleAuthUrlAcceptsHttpsOnly() {
        assertEquals(
            "https://login.tailscale.com/a/abc123",
            LinkRules.tailscaleAuthUrl("https://login.tailscale.com/a/abc123"),
        )
        // Servidor de control propio: otro host, pero HTTPS.
        assertEquals(
            "https://hs.example.org/register/xyz",
            LinkRules.tailscaleAuthUrl(" https://hs.example.org/register/xyz "),
        )
        assertNull(LinkRules.tailscaleAuthUrl("http://login.tailscale.com/a/abc123"))
        assertNull(LinkRules.tailscaleAuthUrl("intent://evil#Intent;end"))
        assertNull(LinkRules.tailscaleAuthUrl("javascript:alert(1)"))
        assertNull(LinkRules.tailscaleAuthUrl("file:///sdcard/x.html"))
        assertNull(LinkRules.tailscaleAuthUrl(""))
    }

    @Test
    fun hostOfShowsTheHost() {
        assertEquals("login.tailscale.com", LinkRules.hostOf("https://login.tailscale.com/a/x"))
        assertEquals("", LinkRules.hostOf("no es una url"))
    }

    @Test
    fun releasePageMustBelongToThisRepository() {
        val ok = "https://github.com/gnacho/netgrip-mobile/releases/tag/v0.9.0"
        assertEquals(ok, LinkRules.releasePage(ok))
        assertEquals(LinkRules.RELEASES_PAGE, LinkRules.releasePage("https://github.com/evil/netgrip-mobile/releases/tag/v1"))
        assertEquals(LinkRules.RELEASES_PAGE, LinkRules.releasePage("https://github.com.evil.io/gnacho/netgrip-mobile/releases/tag/v1"))
        assertEquals(LinkRules.RELEASES_PAGE, LinkRules.releasePage("http://github.com/gnacho/netgrip-mobile/releases/tag/v1"))
        assertEquals(LinkRules.RELEASES_PAGE, LinkRules.releasePage("https://github.com/gnacho/netgrip-mobile-releases/x"))
        assertEquals(LinkRules.RELEASES_PAGE, LinkRules.releasePage(""))
    }

    @Test
    fun theApkIsOnlyDownloadedFromThisRepositorysReleases() {
        val ok = "https://github.com/gnacho/netgrip-mobile/releases/download/v0.9.1/netgrip-mobile-0.9.1.apk"
        assertEquals(ok, LinkRules.releaseApk(ok))
        assertEquals(null, LinkRules.releaseApk("http://github.com/gnacho/netgrip-mobile/releases/download/v1/a.apk"))
        assertEquals(null, LinkRules.releaseApk("https://github.com/evil/netgrip-mobile/releases/download/v1/a.apk"))
        assertEquals(null, LinkRules.releaseApk("https://github.com.evil.io/gnacho/netgrip-mobile/releases/download/v1/a.apk"))
        assertEquals(null, LinkRules.releaseApk("https://github.com/gnacho/netgrip-mobile/releases/download/v1/notes.txt"))
        assertEquals(null, LinkRules.releaseApk("https://github.com/gnacho/netgrip-mobile/releases/tag/v1/a.apk"))
        assertEquals(null, LinkRules.releaseApk("https://github.com/gnacho/netgrip-mobile/releases/download/../../evil/a.apk"))
        assertEquals(null, LinkRules.releaseApk(""))
    }
}
