package dev.gnacho.netgrip.domain.sites

import io.ktor.http.Url

/**
 * Cuando hace falta el permiso de red local antes de conectar.
 *
 * Desde Android 17 (targetSdk 37) toda conexion TCP y todo envio UDP hacia
 * una direccion de la red local necesita ACCESS_LOCAL_NETWORK; sin el, el
 * sistema la bloquea y parece un timeout. No cuentan loopback, la tailnet
 * (100.64.0.0/10, *.ts.net, fd7a:115c:a1e0::/48) ni las direcciones
 * publicas: esas salen por la interfaz de Tailscale o por Internet.
 *
 * Es una heuristica sobre el texto de la URL: un nombre publico que resuelve
 * a una IP privada no se detecta sin resolverlo.
 */
object LocalNetworkRules {

    /** True si conectar con [url] necesita el permiso de red local. */
    fun needsPermission(url: String): Boolean {
        val raw = url.trim()
        if (raw.isEmpty()) return false
        val withScheme = if ("://" in raw) raw else "http://$raw"
        val host = runCatching { Url(withScheme).host }.getOrNull() ?: return false
        return isLanHost(host)
    }

    /** True para IP privadas y de enlace local y para nombres que solo resuelve la LAN. */
    fun isLanHost(rawHost: String): Boolean {
        val host = rawHost.trim().removeSurrounding("[", "]").lowercase().trimEnd('.')
        if (host.isEmpty()) return false
        // La tailnet sale por la interfaz de Tailscale, no por la LAN.
        if (TransportRules.isTailnetHost(host)) return false
        TransportRules.ipv4Octets(host)?.let { return isLanIpv4(it) }
        if (host.contains(':')) return isLanIpv6(host)
        if (host == "localhost" || host.endsWith(".localhost")) return false
        // Un nombre sin punto (router, openwrt) lo resuelve el DNS de la LAN.
        if (!host.contains('.')) return true
        return LAN_SUFFIXES.any { host.endsWith(it) }
    }

    private fun isLanIpv4(o: List<Int>): Boolean = when {
        o[0] == 10 -> true
        o[0] == 172 && o[1] in 16..31 -> true
        o[0] == 192 && o[1] == 168 -> true
        o[0] == 169 && o[1] == 254 -> true
        else -> false
    }

    private fun isLanIpv6(host: String): Boolean {
        val clean = host.substringBefore('%')
        val first = clean.substringBefore(':').ifEmpty { return false }
        val value = first.toIntOrNull(16) ?: return false
        return when {
            value and 0xffc0 == 0xfe80 -> true // fe80::/10, enlace local
            value and 0xfe00 == 0xfc00 -> true // fc00::/7, ULA
            else -> false
        }
    }

    private val LAN_SUFFIXES = listOf(
        ".local",
        ".lan",
        ".home",
        ".home.arpa",
        ".internal",
        ".localdomain",
    )
}
