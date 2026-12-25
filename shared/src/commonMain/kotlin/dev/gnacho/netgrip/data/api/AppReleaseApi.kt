package dev.gnacho.netgrip.data.api

import dev.gnacho.netgrip.domain.sites.LinkRules
import dev.gnacho.netgrip.domain.update.ApkAsset
import dev.gnacho.netgrip.domain.update.AppRelease
import dev.gnacho.netgrip.domain.update.AppReleaseResult
import dev.gnacho.netgrip.domain.update.normalizeVersion
import dev.gnacho.netgrip.domain.update.parseAssetDigest
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** De donde sale la ultima version publicada de la app. */
interface AppReleaseSource {
    suspend fun latest(): AppReleaseResult
}

/**
 * Lee la ultima release del repo publico en GitHub. Es la unica peticion de
 * la app que sale de la LAN, y solo ocurre cuando se pulsa el boton de
 * Ajustes: no hay comprobacion automatica ni en segundo plano.
 *
 * La API anonima de GitHub permite 60 peticiones por hora y IP, asi que un
 * 403 o un 429 se cuentan como limite alcanzado y no como fallo de red.
 */
class GitHubReleaseSource(
    engine: HttpClientEngine,
    private val endpoint: String = LATEST_RELEASE_ENDPOINT,
) : AppReleaseSource, AutoCloseable {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val client = HttpClient(engine) {
        expectSuccess = false
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            socketTimeoutMillis = 15_000
            requestTimeoutMillis = 15_000
        }
    }

    override fun close() {
        client.close()
    }

    override suspend fun latest(): AppReleaseResult = try {
        val response = client.get(endpoint) {
            header(HttpHeaders.Accept, GITHUB_ACCEPT)
            header(HttpHeaders.UserAgent, USER_AGENT)
            header(GITHUB_API_VERSION_HEADER, GITHUB_API_VERSION)
        }
        when (val status = response.status.value) {
            200 -> parse(response.bodyAsText())
            // Un 403 tambien lo devuelve GitHub por otros motivos, asi que
            // solo se cuenta como limite si lo dice la cabecera.
            403 -> if (response.headers[RATE_LIMIT_REMAINING] == "0") {
                AppReleaseResult.RateLimited
            } else {
                AppReleaseResult.Unexpected(403)
            }
            429 -> AppReleaseResult.RateLimited
            else -> AppReleaseResult.Unexpected(status)
        }
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Throwable) {
        AppReleaseResult.Unreachable
    }

    private fun parse(body: String): AppReleaseResult {
        val dto = runCatching { json.decodeFromString<GitHubReleaseDto>(body) }.getOrNull()
            ?: return AppReleaseResult.Unexpected(200)
        val version = normalizeVersion(dto.tag.ifBlank { dto.name })
        if (version.isBlank()) return AppReleaseResult.Unexpected(200)
        return AppReleaseResult.Ok(
            AppRelease(
                version = version,
                // Solo paginas de este repositorio (ver LinkRules.releasePage).
                pageUrl = LinkRules.releasePage(dto.pageUrl),
                notes = dto.body.trim(),
                apk = dto.assets.firstNotNullOfOrNull { asset ->
                    if (!asset.name.endsWith(".apk", ignoreCase = true)) return@firstNotNullOfOrNull null
                    val url = LinkRules.releaseApk(asset.url) ?: return@firstNotNullOfOrNull null
                    ApkAsset(url = url, sizeBytes = asset.size, sha256 = parseAssetDigest(asset.digest))
                },
            ),
        )
    }

    companion object {
        const val LATEST_RELEASE_ENDPOINT =
            "https://api.github.com/repos/gnacho/netgrip-mobile/releases/latest"
        const val RELEASES_PAGE = LinkRules.RELEASES_PAGE
        private const val GITHUB_ACCEPT = "application/vnd.github+json"

        /**
         * GitHub rechaza con 403 cualquier peticion sin User-Agent, asi que
         * esta cabecera no es cosmetica: sin ella la consulta no funciona.
         */
        private const val USER_AGENT = "netgrip-mobile"
        private const val RATE_LIMIT_REMAINING = "x-ratelimit-remaining"
        private const val GITHUB_API_VERSION_HEADER = "X-GitHub-Api-Version"
        private const val GITHUB_API_VERSION = "2022-11-28"
    }
}

@Serializable
private data class GitHubReleaseDto(
    @SerialName("tag_name") val tag: String = "",
    @SerialName("name") val name: String = "",
    @SerialName("html_url") val pageUrl: String = "",
    @SerialName("body") val body: String = "",
    @SerialName("assets") val assets: List<GitHubAssetDto> = emptyList(),
)

@Serializable
private data class GitHubAssetDto(
    @SerialName("name") val name: String = "",
    @SerialName("browser_download_url") val url: String = "",
    @SerialName("size") val size: Long = 0L,
    @SerialName("digest") val digest: String? = null,
)
