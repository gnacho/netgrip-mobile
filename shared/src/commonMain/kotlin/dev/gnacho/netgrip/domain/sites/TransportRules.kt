package dev.gnacho.netgrip.domain.sites

import io.ktor.http.URLProtocol
import io.ktor.http.Url

/**
 * Cuando avisar de que una URL viaja sin cifrar fuera de casa.
 *
 * NetGrip se sirve a menudo por HTTP en la LAN, y eso es aceptable: el
 * trafico no sale de la red local. Por Tailscale (100.64.0.0/10, *.ts.net)
 * tambien, porque el tunel ya cifra. Lo que no es aceptable sin avisar es
 * mandar la contrasena o un token de dispositivo por HTTP a una direccion
 * publica: cualquiera en el camino lo lee.
 *
 * Es una heuristica conservadora: ante la duda (un nombre con dominio que no
 * conocemos), avisa.
 */
object TransportRules {

    /** True si [url] es HTTP en claro hacia un host que no parece local ni de la tailnet. */
    fun isCleartextToRemote(url: String): Boolean {
        val parsed = runCatching { Url(url.trim()) }.getOrNull() ?: return false
        if (parsed.protocol != URLProtocol.HTTP) return false
        return !isLocalHost(parsed.host)
    }

    /** True para IP privadas, de enlace, loopback, CGNAT/Tailscale y nombres de LAN. */
    fun isLocalHost(rawHost: String): Boolean {
        val host = rawHost.trim().removeSurrounding("[", "]").lowercase().trimEnd('.')
        if (host.isEmpty()) return false
        ipv4Octets(host)?.let { return isLocalIpv4(it) }
        if (host.contains(':')) return isLocalIpv6(host)
        // Un nombre sin punto (router, openwrt) solo se resuelve en la LAN.
        if (!host.contains('.')) return true
        return LOCAL_SUFFIXES.any { host.endsWith(it) }
    }

    /**
     * True para direcciones de la tailnet (100.64.0.0/10, *.ts.net y el
     * prefijo IPv6 de Tailscale fd7a:115c:a1e0::/48). Ahi el tunel de
     * WireGuard ya autentica al otro extremo: otro equipo no puede hacerse
     * pasar por esa IP.
     */
    fun isTailnetHost(rawHost: String): Boolean {
        val host = rawHost.trim().removeSurrounding("[", "]").lowercase().trimEnd('.')
        if (host.endsWith(".ts.net")) return true
        if (host.startsWith("fd7a:115c:a1e0:")) return true
        val o = ipv4Octets(host) ?: return false
        return o[0] == 100 && o[1] in 64..127
    }

    internal fun ipv4Octets(host: String): List<Int>? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val octets = parts.map { part ->
            if (part.isEmpty() || part.length > 3 || part.any { !it.isDigit() }) return null
            part.toInt().takeIf { it in 0..255 } ?: return null
        }
        return octets
    }

    private fun isLocalIpv4(o: List<Int>): Boolean = when {
        o[0] == 10 -> true
        o[0] == 127 -> true
        o[0] == 172 && o[1] in 16..31 -> true
        o[0] == 192 && o[1] == 168 -> true
        o[0] == 169 && o[1] == 254 -> true
        // CGNAT: Tailscale reparte direcciones de 100.64.0.0/10.
        o[0] == 100 && o[1] in 64..127 -> true
        else -> false
    }

    private fun isLocalIpv6(host: String): Boolean {
        val clean = host.substringBefore('%')
        if (clean == "::1") return true
        val first = clean.substringBefore(':').ifEmpty { return false }
        val value = first.toIntOrNull(16) ?: return false
        return when {
            value and 0xffc0 == 0xfe80 -> true // fe80::/10, enlace local
            value and 0xfe00 == 0xfc00 -> true // fc00::/7, ULA
            else -> false
        }
    }

    private val LOCAL_SUFFIXES = listOf(
        ".local",
        ".lan",
        ".home",
        ".home.arpa",
        ".internal",
        ".localdomain",
        ".ts.net",
    )
}
