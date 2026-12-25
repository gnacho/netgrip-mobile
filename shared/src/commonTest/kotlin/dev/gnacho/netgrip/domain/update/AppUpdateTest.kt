package dev.gnacho.netgrip.domain.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppUpdateTest {

    @Test
    fun the_tag_prefix_is_not_part_of_the_version() {
        assertEquals("0.9.0", normalizeVersion("v0.9.0"))
        assertEquals("0.9.0", normalizeVersion(" V0.9.0 "))
        assertEquals("0.9.0", normalizeVersion("0.9.0"))
    }

    @Test
    fun ten_is_newer_than_nine_even_though_the_text_says_otherwise() {
        assertTrue("0.10.0" < "0.9.0")
        assertTrue(compareAppVersions("0.10.0", "0.9.0") > 0)
        assertTrue(isNewerVersion("v0.10.0", "0.9.0"))
    }

    @Test
    fun the_same_version_is_not_an_update() {
        assertEquals(0, compareAppVersions("v0.9.0", "0.9.0"))
        assertFalse(isNewerVersion("v0.9.0", "0.9.0"))
        assertFalse(isNewerVersion("0.8.0", "0.9.0"))
    }

    @Test
    fun missing_parts_count_as_zero() {
        assertEquals(0, compareAppVersions("1.0", "1.0.0"))
        assertTrue(compareAppVersions("1.0.1", "1.0") > 0)
    }

    @Test
    fun a_pre_release_loses_against_the_final_version() {
        assertTrue(compareAppVersions("0.9.0-rc1", "0.9.0") < 0)
        assertTrue(compareAppVersions("0.9.0", "0.9.0-rc1") > 0)
        assertFalse(isNewerVersion("0.9.0-rc1", "0.9.0"))
        assertTrue(isNewerVersion("0.10.0-rc1", "0.9.0"))
    }

    @Test
    fun release_candidates_compare_by_number_not_by_text() {
        assertTrue("0.9.0-rc10" < "0.9.0-rc2")
        assertTrue(compareAppVersions("0.9.0-rc2", "0.9.0-rc10") < 0)
        assertTrue(compareAppVersions("0.9.0-rc10", "0.9.0") < 0)
        assertTrue(compareAppVersions("0.9.0-rc10", "0.9.0-rc2") > 0)
        assertTrue(isNewerVersion("v0.9.0-rc10", "0.9.0-rc2"))
        assertFalse(isNewerVersion("0.9.0-rc2", "0.9.0-rc10"))
        assertTrue(isNewerVersion("0.9.0", "0.9.0-rc10"))
        assertEquals(0, compareAppVersions("0.9.0-rc.10", "0.9.0-rc10"))
        assertEquals(0, compareAppVersions("0.9.0-rc2", "v0.9.0-rc2"))
        // Como en semver: beta antes que rc, y un sufijo mas corto antes.
        assertTrue(compareAppVersions("0.9.0-beta3", "0.9.0-rc1") < 0)
        assertTrue(compareAppVersions("0.9.0-rc", "0.9.0-rc1") < 0)
    }

    @Test
    fun an_unknown_version_never_announces_an_update() {
        assertFalse(isNewerVersion("0.10.0", ""))
        assertFalse(isNewerVersion("", "0.9.0"))
        assertFalse(isNewerVersion("nightly", "0.9.0"))
    }

    @Test
    fun the_release_notes_are_reduced_to_a_headline() {
        val notes = """
            **Settings can write now, and the app finally says what the panel knows.**

            - Settings writes the router time and timezone, mDNS, IPv6 and the LEDs.
            - Pending UCI changes are shown.
        """.trimIndent()
        val headline = releaseHeadline(notes)
        assertEquals("Settings can write now, and the app finally says what the panel knows.", headline)
        assertFalse(headline.contains("*"), "quedan marcas de Markdown")
        assertFalse(headline.contains("\n"), "el titular ocupa una linea")
    }

    @Test
    fun a_long_headline_is_cut_at_a_word_and_says_it_continues() {
        val linea = "palabra ".repeat(40).trim()
        val headline = releaseHeadline(linea, limit = 40)
        assertTrue(headline.length <= 43, "demasiado largo: ${headline.length}")
        assertTrue(headline.endsWith("..."))
        assertFalse(headline.contains("palabr."), "corta por mitad de palabra")
    }

    @Test
    fun notes_that_start_with_a_heading_or_blank_lines_still_give_a_headline() {
        assertEquals("Lo nuevo", releaseHeadline("\n\n## Lo nuevo\n\ndetalles"))
        assertEquals("Lo nuevo", releaseHeadline("- Lo nuevo"))
        assertEquals("", releaseHeadline("   \n\n  "))
        assertEquals("", releaseHeadline(""))
    }

    @Test
    fun an_unknown_build_says_so() {
        assertFalse(AppBuild.UNKNOWN.known)
        assertTrue(AppBuild("0.9.0", 17L).known)
    }

    @Test
    fun the_github_asset_digest_is_read_only_when_it_is_a_sha256() {
        val hex = "a".repeat(64)
        assertEquals(hex, parseAssetDigest("sha256:$hex"))
        assertEquals(hex, parseAssetDigest("SHA256:${hex.uppercase()}"))
        assertEquals(null, parseAssetDigest(null))
        assertEquals(null, parseAssetDigest("sha1:$hex"))
        assertEquals(null, parseAssetDigest("sha256:abc"))
        assertEquals(null, parseAssetDigest("sha256:" + "g".repeat(64)))
    }
}
