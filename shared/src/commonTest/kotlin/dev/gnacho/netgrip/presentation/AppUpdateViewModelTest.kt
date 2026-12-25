package dev.gnacho.netgrip.presentation

import dev.gnacho.netgrip.data.api.AppReleaseSource
import dev.gnacho.netgrip.data.api.GitHubReleaseSource
import dev.gnacho.netgrip.domain.update.ApkAsset
import dev.gnacho.netgrip.domain.update.AppBuild
import dev.gnacho.netgrip.domain.update.AppInstaller
import dev.gnacho.netgrip.domain.update.InstallOutcome
import dev.gnacho.netgrip.domain.update.InstallState
import dev.gnacho.netgrip.domain.update.AppRelease
import dev.gnacho.netgrip.domain.update.AppReleaseResult
import dev.gnacho.netgrip.domain.update.AppUpdateStatus
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private class FakeReleaseSource(private val result: AppReleaseResult) : AppReleaseSource {
    var calls = 0
        private set
    val flags = mutableListOf<Boolean>()

    override suspend fun latest(includePreReleases: Boolean): AppReleaseResult {
        calls += 1
        flags += includePreReleases
        return result
    }
}

private class FakeChannel(var value: Boolean = false) : UpdateChannelStore {
    val saved = mutableListOf<Boolean>()
    override suspend fun includePreReleases(): Boolean = value
    override suspend fun setIncludePreReleases(value: Boolean) {
        saved += value
        this.value = value
    }
}

private const val INSTALLED = "0.9.0"

private val APK = ApkAsset(
    url = "https://github.com/gnacho/netgrip-mobile/releases/download/v0.10.0/netgrip-mobile-0.10.0.apk",
    sizeBytes = 1000L,
    sha256 = "b".repeat(64),
)

private class FakeInstaller(var outcome: InstallOutcome = InstallOutcome.AwaitingConfirmation) : AppInstaller {
    val asked = mutableListOf<ApkAsset>()
    val seen = mutableListOf<InstallState>()
    var states: (() -> InstallState)? = null

    override suspend fun install(apk: ApkAsset, onProgress: (Float?) -> Unit): InstallOutcome {
        asked += apk
        onProgress(0.5f)
        states?.invoke()?.let { seen += it }
        onProgress(2f)
        states?.invoke()?.let { seen += it }
        return outcome
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class AppUpdateViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(
        result: AppReleaseResult,
        build: AppBuild = AppBuild(INSTALLED, 17L),
    ): Pair<AppUpdateViewModel, FakeReleaseSource> {
        val source = FakeReleaseSource(result)
        return AppUpdateViewModel(build, source) to source
    }

    @Test
    fun nothing_is_checked_until_the_button_is_pressed() = runTest(dispatcher) {
        val (model, source) = viewModel(AppReleaseResult.Ok(AppRelease("0.10.0", "https://example.test", "")))
        advanceUntilIdle()
        assertEquals(AppUpdateStatus.Idle, model.status.value)
        assertEquals(0, source.calls)
    }

    @Test
    fun a_newer_release_is_offered_with_its_page() = runTest(dispatcher) {
        val (model, source) = viewModel(
            AppReleaseResult.Ok(
                AppRelease("0.10.0", "https://github.com/gnacho/netgrip-mobile/releases/tag/v0.10.0", "notes"),
            ),
        )
        model.check()
        advanceUntilIdle()
        val status = assertIs<AppUpdateStatus.Available>(model.status.value)
        assertEquals("0.10.0", status.version)
        assertEquals("https://github.com/gnacho/netgrip-mobile/releases/tag/v0.10.0", status.pageUrl)
        assertEquals("notes", status.notes)
        assertEquals(1, source.calls)
    }

    @Test
    fun the_same_release_reports_up_to_date() = runTest(dispatcher) {
        val (model, _) = viewModel(AppReleaseResult.Ok(AppRelease(INSTALLED, "https://example.test", "")))
        model.check()
        advanceUntilIdle()
        assertEquals(AppUpdateStatus.UpToDate(INSTALLED), model.status.value)
    }

    @Test
    fun an_older_release_also_reports_up_to_date() = runTest(dispatcher) {
        val (model, _) = viewModel(AppReleaseResult.Ok(AppRelease("0.8.0", "https://example.test", "")))
        model.check()
        advanceUntilIdle()
        assertEquals(AppUpdateStatus.UpToDate(INSTALLED), model.status.value)
    }

    @Test
    fun the_three_failures_say_why() = runTest(dispatcher) {
        listOf(
            AppReleaseResult.RateLimited,
            AppReleaseResult.Unreachable,
            AppReleaseResult.Unexpected(502),
        ).forEach { result ->
            val (model, _) = viewModel(result)
            model.check()
            advanceUntilIdle()
            val status = assertIs<AppUpdateStatus.Failed>(model.status.value)
            assertTrue(status.reason.isNotBlank(), "sin motivo para $result")
        }
    }

    @Test
    fun an_unknown_installed_version_does_not_ask_github() = runTest(dispatcher) {
        val (model, source) = viewModel(
            AppReleaseResult.Ok(AppRelease("0.10.0", "https://example.test", "")),
            build = AppBuild.UNKNOWN,
        )
        model.check()
        advanceUntilIdle()
        assertIs<AppUpdateStatus.Failed>(model.status.value)
        assertEquals(0, source.calls)
    }

    @Test
    fun a_second_press_while_checking_does_not_ask_twice() = runTest(dispatcher) {
        val (model, source) = viewModel(AppReleaseResult.Ok(AppRelease("0.10.0", "https://example.test", "")))
        model.check()
        model.check()
        advanceUntilIdle()
        assertEquals(1, source.calls)
    }

    @Test
    fun reset_goes_back_to_the_initial_state() = runTest(dispatcher) {
        val (model, _) = viewModel(AppReleaseResult.Ok(AppRelease("0.10.0", "https://example.test", "")))
        model.check()
        advanceUntilIdle()
        assertIs<AppUpdateStatus.Available>(model.status.value)
        model.reset()
        assertEquals(AppUpdateStatus.Idle, model.status.value)
    }

    private fun withApk(installer: AppInstaller?, apk: ApkAsset? = APK): AppUpdateViewModel =
        AppUpdateViewModel(
            AppBuild(INSTALLED, 17L),
            FakeReleaseSource(
                AppReleaseResult.Ok(
                    AppRelease("0.10.0", "https://github.com/gnacho/netgrip-mobile/releases/tag/v0.10.0", "", apk),
                ),
            ),
            installer,
        )

    @Test
    fun install_is_offered_only_with_an_installer_and_a_published_apk() = runTest(dispatcher) {
        val noInstaller = withApk(installer = null).also { it.check() }
        val noApk = withApk(FakeInstaller(), apk = null).also { it.check() }
        val both = withApk(FakeInstaller()).also { it.check() }
        advanceUntilIdle()
        assertEquals(false, noInstaller.canInstall)
        assertEquals(false, noApk.canInstall)
        assertEquals(true, both.canInstall)
        assertEquals(APK, assertIs<AppUpdateStatus.Available>(both.status.value).apk)
    }

    @Test
    fun nothing_is_downloaded_until_install_is_pressed() = runTest(dispatcher) {
        val installer = FakeInstaller()
        val model = withApk(installer)
        model.check()
        advanceUntilIdle()
        assertEquals(0, installer.asked.size)
        assertEquals(InstallState.Idle, model.install.value)
    }

    @Test
    fun install_downloads_with_progress_and_waits_for_the_android_dialog() = runTest(dispatcher) {
        val installer = FakeInstaller()
        val model = withApk(installer)
        installer.states = { model.install.value }
        model.check()
        advanceUntilIdle()
        model.installUpdate()
        assertEquals(InstallState.Downloading(null), model.install.value)
        advanceUntilIdle()
        assertEquals(listOf(APK), installer.asked)
        assertEquals(listOf<InstallState>(InstallState.Downloading(0.5f), InstallState.Downloading(1f)), installer.seen)
        assertEquals(InstallState.AwaitingConfirmation, model.install.value)
    }

    @Test
    fun install_before_a_check_does_nothing() = runTest(dispatcher) {
        val installer = FakeInstaller()
        val model = withApk(installer)
        model.installUpdate()
        advanceUntilIdle()
        assertEquals(0, installer.asked.size)
        assertEquals(InstallState.Idle, model.install.value)
    }

    @Test
    fun every_refusal_of_the_installer_says_why() = runTest(dispatcher) {
        val installer = FakeInstaller()
        val model = withApk(installer)
        model.check()
        advanceUntilIdle()
        installer.outcome = InstallOutcome.NeedsPermission
        model.installUpdate()
        advanceUntilIdle()
        assertEquals(InstallState.NeedsPermission, model.install.value)
        for (outcome in listOf(
            InstallOutcome.DownloadFailed,
            InstallOutcome.DigestMismatch,
            InstallOutcome.SignatureMismatch,
            InstallOutcome.Older,
            InstallOutcome.Failed("INSTALL_FAILED_INSUFFICIENT_STORAGE"),
        )) {
            installer.outcome = outcome
            model.installUpdate()
            advanceUntilIdle()
            val failed = assertIs<InstallState.Failed>(model.install.value, "$outcome")
            assertTrue(failed.reason.isNotBlank())
        }
        assertTrue(assertIs<InstallState.Failed>(model.install.value).reason.contains("INSUFFICIENT_STORAGE"))
        assertTrue(installer.asked.size == 6)
    }

    @Test
    fun a_new_check_or_reset_clears_the_install_state() = runTest(dispatcher) {
        val installer = FakeInstaller(InstallOutcome.SignatureMismatch)
        val model = withApk(installer)
        model.check()
        advanceUntilIdle()
        model.installUpdate()
        advanceUntilIdle()
        assertIs<InstallState.Failed>(model.install.value)
        model.check()
        assertEquals(InstallState.Idle, model.install.value)
        advanceUntilIdle()
        model.installUpdate()
        advanceUntilIdle()
        model.reset()
        assertEquals(InstallState.Idle, model.install.value)
    }

    @Test
    fun the_apk_asset_is_read_with_its_digest_and_only_from_this_repository() = runTest(dispatcher) {
        val hex = "c".repeat(64)
        val body = """
            {
              "tag_name": "v0.10.0",
              "html_url": "https://github.com/gnacho/netgrip-mobile/releases/tag/v0.10.0",
              "assets": [
                {"name": "evil.apk", "browser_download_url": "https://evil.example/netgrip.apk", "size": 5},
                {"name": "checksums.txt", "browser_download_url": "https://github.com/gnacho/netgrip-mobile/releases/download/v0.10.0/checksums.txt", "size": 5},
                {"name": "netgrip-mobile-0.10.0.apk", "browser_download_url": "https://github.com/gnacho/netgrip-mobile/releases/download/v0.10.0/netgrip-mobile-0.10.0.apk", "size": 16000000, "digest": "sha256:$hex"}
              ]
            }
        """.trimIndent()
        val engine = MockEngine {
            respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))
        }
        val result = assertIs<AppReleaseResult.Ok>(GitHubReleaseSource(engine).latest())
        assertEquals(
            ApkAsset(
                "https://github.com/gnacho/netgrip-mobile/releases/download/v0.10.0/netgrip-mobile-0.10.0.apk",
                16000000L,
                hex,
            ),
            result.release.apk,
        )
    }

    @Test
    fun the_test_channel_is_loaded_saved_and_sent_with_the_check() = runTest(dispatcher) {
        val source = FakeReleaseSource(AppReleaseResult.Ok(AppRelease("0.10.0", "https://x", "")))
        val channel = FakeChannel(value = true)
        val model = AppUpdateViewModel(AppBuild(INSTALLED, 17L), source, null, channel)
        advanceUntilIdle()
        assertEquals(true, model.preReleases.value)
        model.check()
        advanceUntilIdle()
        assertIs<AppUpdateStatus.Available>(model.status.value)
        model.setPreReleases(false)
        assertEquals(AppUpdateStatus.Idle, model.status.value, "otro canal, otro resultado")
        advanceUntilIdle()
        assertEquals(listOf(false), channel.saved)
        model.check()
        advanceUntilIdle()
        assertEquals(listOf(true, false), source.flags)
    }

    @Test
    fun without_a_channel_store_only_stable_releases_are_asked() = runTest(dispatcher) {
        val (model, source) = viewModel(AppReleaseResult.Ok(AppRelease("0.10.0", "https://x", "")))
        model.check()
        advanceUntilIdle()
        assertEquals(listOf(false), source.flags)
    }

    @Test
    fun the_test_channel_asks_the_release_list_and_keeps_the_highest_version() = runTest(dispatcher) {
        val page = "https://github.com/gnacho/netgrip-mobile/releases/tag"
        val body = """
            [
              {"tag_name": "v0.9.1-preview9", "html_url": "$page/v0.9.1-preview9", "prerelease": true},
              {"tag_name": "v0.9.2-preview1", "html_url": "$page/v0.9.2-preview1", "draft": true},
              {"tag_name": "v0.9.1-preview10", "html_url": "$page/v0.9.1-preview10", "prerelease": true},
              {"tag_name": "v0.9.0", "html_url": "$page/v0.9.0"}
            ]
        """.trimIndent()
        val urls = mutableListOf<String>()
        val engine = MockEngine { request ->
            urls += request.url.toString()
            respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))
        }
        val result = assertIs<AppReleaseResult.Ok>(GitHubReleaseSource(engine).latest(includePreReleases = true))
        assertEquals("0.9.1-preview10", result.release.version, "preview10 va despues de preview9 y el borrador no cuenta")
        assertEquals("$page/v0.9.1-preview10", result.release.pageUrl)
        assertTrue(urls.single().startsWith("https://api.github.com/repos/gnacho/netgrip-mobile/releases?"))
    }

    @Test
    fun a_stable_release_beats_its_own_previews_in_the_test_channel() = runTest(dispatcher) {
        val body = """[{"tag_name": "v0.9.1-preview10"}, {"tag_name": "v0.9.1"}]"""
        val engine = MockEngine {
            respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))
        }
        val result = assertIs<AppReleaseResult.Ok>(GitHubReleaseSource(engine).latest(includePreReleases = true))
        assertEquals("0.9.1", result.release.version)
    }

    @Test
    fun the_stable_channel_still_asks_latest() = runTest(dispatcher) {
        val urls = mutableListOf<String>()
        val engine = MockEngine { request ->
            urls += request.url.toString()
            respond("""{"tag_name": "v0.9.0"}""", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))
        }
        assertIs<AppReleaseResult.Ok>(GitHubReleaseSource(engine).latest())
        assertEquals(GitHubReleaseSource.LATEST_RELEASE_ENDPOINT, urls.single())
    }

    @Test
    fun the_github_answer_is_read_from_tag_name_and_html_url() = runTest(dispatcher) {
        val body = """
            {
              "tag_name": "v0.10.0",
              "name": "netgrip-mobile 0.10.0",
              "html_url": "https://github.com/gnacho/netgrip-mobile/releases/tag/v0.10.0",
              "body": "Lo nuevo",
              "assets": [{"name": "netgrip-mobile-0.10.0.apk"}]
            }
        """.trimIndent()
        val engine = MockEngine {
            respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))
        }
        val result = assertIs<AppReleaseResult.Ok>(GitHubReleaseSource(engine).latest())
        assertEquals("0.10.0", result.release.version)
        assertEquals("https://github.com/gnacho/netgrip-mobile/releases/tag/v0.10.0", result.release.pageUrl)
        assertEquals("Lo nuevo", result.release.notes)
        assertEquals(null, result.release.apk, "un adjunto sin URL no se descarga")
    }

    @Test
    fun the_rate_limit_is_not_reported_as_a_network_failure() = runTest(dispatcher) {
        val engine = MockEngine {
            respondError(HttpStatusCode.Forbidden, headers = headersOf("x-ratelimit-remaining", "0"))
        }
        assertEquals(AppReleaseResult.RateLimited, GitHubReleaseSource(engine).latest())
        val tooMany = MockEngine { respondError(HttpStatusCode.TooManyRequests) }
        assertEquals(AppReleaseResult.RateLimited, GitHubReleaseSource(tooMany).latest())
    }

    @Test
    fun a_forbidden_without_the_rate_limit_header_is_not_blamed_on_the_quota() = runTest(dispatcher) {
        val engine = MockEngine { respondError(HttpStatusCode.Forbidden) }
        assertEquals(AppReleaseResult.Unexpected(403), GitHubReleaseSource(engine).latest())
    }

    @Test
    fun the_request_carries_a_user_agent_because_github_demands_one() = runTest(dispatcher) {
        var userAgent: String? = null
        var accept: String? = null
        val engine = MockEngine { request ->
            userAgent = request.headers[HttpHeaders.UserAgent]
            accept = request.headers[HttpHeaders.Accept]
            respondError(HttpStatusCode.NotFound)
        }
        GitHubReleaseSource(engine).latest()
        assertEquals("netgrip-mobile", userAgent)
        assertEquals("application/vnd.github+json", accept)
    }

    @Test
    fun a_broken_answer_is_unexpected_and_not_a_fake_version() = runTest(dispatcher) {
        val engine = MockEngine {
            respond("{\"tag_name\": \"\"}", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))
        }
        assertEquals(AppReleaseResult.Unexpected(200), GitHubReleaseSource(engine).latest())
    }

    @Test
    fun a_server_error_keeps_its_code() = runTest(dispatcher) {
        val engine = MockEngine { respondError(HttpStatusCode.BadGateway) }
        assertEquals(AppReleaseResult.Unexpected(502), GitHubReleaseSource(engine).latest())
    }
}
