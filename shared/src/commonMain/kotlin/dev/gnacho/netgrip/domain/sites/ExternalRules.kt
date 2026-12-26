package dev.gnacho.netgrip.domain.sites

import dev.gnacho.netgrip.core.network.CertificatePin
import dev.gnacho.netgrip.core.network.routerHost
import dev.gnacho.netgrip.data.dto.ExternalAccessDto

/**
 * Que hacer con lo que cuenta GET /api/external-access sobre la direccion
 * externa de un router (#142).
 */
object ExternalRules {

    /** El tunel FRP de gnacho/netgrip#1548: deja pasar el TLS sin abrirlo. */
    const val SOURCE_TUNNEL = "tunnel"

    /**
     * La direccion externa que hay que guardar, o null si la guardada se
     * queda como esta. Una vacia se rellena con la del router. Una ya
     * guardada solo se sustituye por el tunel, y solo si era una de las que
     * el propio router ofrecia (DDNS, WireGuard): una escrita a mano por el
     * usuario no la toca nadie.
     */
    fun externalToSave(saved: String, access: ExternalAccessDto): String? {
        val url = SiteRules.normalizeUrl(access.url)
        if (url.isBlank()) return null
        val current = SiteRules.normalizeUrl(saved)
        if (current.isBlank()) return url
        if (current == url || access.source != SOURCE_TUNNEL) return null
        val offered = access.candidates.any {
            it.source != SOURCE_TUNNEL && SiteRules.normalizeUrl(it.url) == current
        }
        return url.takeIf { offered }
    }

    /**
     * La huella que se puede fijar en el host del tunel: la misma que ya
     * tiene la direccion de la LAN, porque el tunel sirve el mismo
     * certificado. Solo si [external] es el tunel que anuncia el router y va
     * por https. Se copia la huella guardada, nunca nada que venga en la
     * respuesta: si alguien colara otra direccion, quedaria fijada al
     * certificado del router de verdad y no podria presentarlo.
     */
    fun tunnelPin(external: String, access: ExternalAccessDto, lanPin: CertificatePin?): CertificatePin? {
        if (lanPin == null || access.source != SOURCE_TUNNEL) return null
        val url = SiteRules.normalizeUrl(external)
        if (!url.startsWith("https://", ignoreCase = true) || url != SiteRules.normalizeUrl(access.url)) return null
        val host = routerHost(url) ?: return null
        if (host == lanPin.host) return null
        return CertificatePin(host, lanPin.sha256)
    }
}
