package dev.gnacho.netgrip.presentation

import dev.gnacho.netgrip.data.api.AppReleaseSource
import dev.gnacho.netgrip.data.api.GitHubReleaseSource
import dev.gnacho.netgrip.domain.update.AppBuild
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

    override suspend fun latest(): AppReleaseResult {
        calls += 1
        return result
    }
}

private const val INSTALLED = "0.9.0"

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
