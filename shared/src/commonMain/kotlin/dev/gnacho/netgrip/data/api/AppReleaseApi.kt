package dev.gnacho.netgrip.data.api

import dev.gnacho.netgrip.domain.sites.LinkRules
import dev.gnacho.netgrip.domain.update.ApkAsset
import dev.gnacho.netgrip.domain.update.AppRelease
import dev.gnacho.netgrip.domain.update.AppReleaseResult
import dev.gnacho.netgrip.domain.update.compareAppVersions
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
    /**
     * Ultima version publicada. Con [includePreReleases] cuenta tambien las
     * versiones de prueba y se queda con la mas alta.
     */
    suspend fun latest(includePreReleases: Boolean = false): AppReleaseResult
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
    private val listEndpoint: String = RELEASES_ENDPOINT,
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

    override suspend fun latest(includePreReleases: Boolean): AppReleaseResult = try {
        val response = client.get(if (includePreReleases) listEndpoint else endpoint) {
            header(HttpHeaders.Accept, GITHUB_ACCEPT)
            header(HttpHeaders.UserAgent, USER_AGENT)
            header(GITHUB_API_VERSION_HEADER, GITHUB_API_VERSION)
        }
        when (val status = response.status.value) {
            200 -> if (includePreReleases) parseList(response.bodyAsText()) else parse(response.bodyAsText())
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
        return toRelease(dto)?.let { AppReleaseResult.Ok(it) } ?: AppReleaseResult.Unexpected(200)
    }

    /**
     * Lista de releases (estables y de prueba): la de version mas alta, sin
     * borradores. El orden de GitHub es por fecha y no sirve para esto.
     */
    private fun parseList(body: String): AppReleaseResult {
        val list = runCatching { json.decodeFromString<List<GitHubReleaseDto>>(body) }.getOrNull()
            ?: return AppReleaseResult.Unexpected(200)
        val best = list.filterNot { it.draft }
            .mapNotNull { toRelease(it) }
            .maxWithOrNull { a, b -> compareAppVersions(a.version, b.version) }
            ?: return AppReleaseResult.Unexpected(200)
        return AppReleaseResult.Ok(best)
    }

    private fun toRelease(dto: GitHubReleaseDto): AppRelease? {
        val version = normalizeVersion(dto.tag.ifBlank { dto.name })
        if (version.isBlank()) return null
        return (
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
            )
        )
    }

    companion object {
        const val LATEST_RELEASE_ENDPOINT =
            "https://api.github.com/repos/gnacho/netgrip-mobile/releases/latest"
        const val RELEASES_ENDPOINT =
            "https://api.github.com/repos/gnacho/netgrip-mobile/releases?per_page=20"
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
    @SerialName("draft") val draft: Boolean = false,
)

@Serializable
private data class GitHubAssetDto(
    @SerialName("name") val name: String = "",
    @SerialName("browser_download_url") val url: String = "",
    @SerialName("size") val size: Long = 0L,
    @SerialName("digest") val digest: String? = null,
)
