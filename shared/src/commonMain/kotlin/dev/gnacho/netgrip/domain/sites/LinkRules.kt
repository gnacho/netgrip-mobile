package dev.gnacho.netgrip.domain.sites

import io.ktor.http.URLProtocol
import io.ktor.http.Url

/**
 * Enlaces que llegan de fuera (del router o de la API de GitHub) y que la app
 * abre en el navegador. Se comprueban antes de abrirlos: un router
 * comprometido o una respuesta manipulada no deberia poder mandar al usuario
 * a cualquier sitio con el aspecto de un boton de la app.
 */
object LinkRules {

    const val RELEASES_PAGE = "https://github.com/gnacho/netgrip-mobile/releases/latest"
    private const val RELEASES_PATH = "/gnacho/netgrip-mobile/releases"

    /**
     * URL de autorizacion de Tailscale tal como la da el router. Solo HTTPS y
     * con host. No se fija login.tailscale.com: quien use un servidor de
     * control propio (Headscale, tailscale up --login-server) tiene otro host,
     * y por eso la pantalla ensena el host antes de abrirla.
     */
    fun tailscaleAuthUrl(raw: String): String? {
        val url = parse(raw) ?: return null
        if (url.protocol != URLProtocol.HTTPS || url.host.isBlank()) return null
        return raw.trim()
    }

    /** Host que se ensena junto al boton de autorizar. */
    fun hostOf(raw: String): String = parse(raw)?.host.orEmpty()

    /**
     * Pagina de la release que devuelve GitHub. Tiene que ser de este
     * repositorio; si no, se usa la pagina fija de releases.
     */
    fun releasePage(raw: String): String {
        val url = parse(raw) ?: return RELEASES_PAGE
        val ok = url.protocol == URLProtocol.HTTPS &&
            url.host.equals("github.com", ignoreCase = true) &&
            (url.encodedPath == RELEASES_PATH || url.encodedPath.startsWith("$RELEASES_PATH/"))
        return if (ok) raw.trim() else RELEASES_PAGE
    }

    /**
     * URL de descarga de un APK adjunto a una release de este repositorio, o
     * null. Solo HTTPS en github.com bajo `releases/download/` y acabada en
     * `.apk`: la app no descarga nada de otro sitio.
     */
    fun releaseApk(raw: String): String? {
        val url = parse(raw) ?: return null
        val ok = url.protocol == URLProtocol.HTTPS &&
            url.host.equals("github.com", ignoreCase = true) &&
            url.encodedPath.startsWith("$RELEASES_PATH/download/") &&
            url.encodedPath.endsWith(".apk", ignoreCase = true) &&
            !url.encodedPath.contains("..")
        return if (ok) raw.trim() else null
    }

    private fun parse(raw: String): Url? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || !trimmed.contains("://")) return null
        return runCatching { Url(trimmed) }.getOrNull()
    }
}
