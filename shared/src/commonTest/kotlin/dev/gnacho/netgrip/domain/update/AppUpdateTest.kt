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
    fun an_unknown_version_never_announces_an_update() {
        assertFalse(isNewerVersion("0.10.0", ""))
        assertFalse(isNewerVersion("", "0.9.0"))
        assertFalse(isNewerVersion("nightly", "0.9.0"))
    }

    @Test
    fun an_unknown_build_says_so() {
        assertFalse(AppBuild.UNKNOWN.known)
        assertTrue(AppBuild("0.9.0", 17L).known)
    }
}
