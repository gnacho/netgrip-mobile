package dev.gnacho.netgrip.domain.sites

import io.ktor.http.URLProtocol
import io.ktor.http.Url

/** Lo que contesta un equipo a la sonda UDP de NetGrip, sin autenticar. */
sealed interface IdentityAnswer {
    /** Contesto con un beacon de NetGrip que trae este nombre de equipo. */
    data class Answered(val name: String) : IdentityAnswer

    /** Nadie contesto a tiempo: o no es un NetGrip o tiene la sonda apagada. */
    data object NoAnswer : IdentityAnswer

    /** Esta plataforma no sabe mandar la sonda. */
    data object Unsupported : IdentityAnswer
}

/**
 * Si se puede mandar la sesion guardada por HTTP en claro a una direccion.
 *
 * Con HTTPS la huella del certificado ya fija el equipo. Con HTTP no hay nada
 * que lo fije: otra red Wi-Fi con la misma IP (192.168.1.1 en un hotel, en
 * casa de otro) recibiria el token de propietario al arrancar la app. El
 * servidor actual no expone sin autenticar ningun secreto que identifique al
 * router; lo unico que da es el beacon de descubrimiento (UDP 5141), con su
 * hostname. Es una identidad debil (se puede falsificar y "OpenWrt" se repite
 * mucho), pero distingue el caso comun: un equipo cualquiera en la misma IP
 * no contesta, y otro NetGrip contesta con otro nombre.
 */
object IdentityRules {

    sealed interface Verdict {
        /** HTTPS o tailnet: no hace falta comprobar nada. */
        data object NotNeeded : Verdict
        data object Match : Verdict
        /** La plataforma no puede comprobarlo: se sigue como antes. */
        data object Unsupported : Verdict
        /** Contesta otro NetGrip: nunca se manda la sesion. */
        data class Mismatch(val expected: String, val observed: String) : Verdict
        /** No se puede saber quien es: solo con permiso del usuario. */
        data object Unverifiable : Verdict
    }

    /** True si mandar credenciales a [url] necesita comprobar antes quien contesta. */
    fun needsCheck(url: String): Boolean {
        val parsed = runCatching { Url(url.trim()) }.getOrNull() ?: return false
        if (parsed.protocol != URLProtocol.HTTP) return false
        return !TransportRules.isTailnetHost(parsed.host)
    }

    /**
     * Nombre que deberia dar el router. Los dispositivos de antes de
     * [SavedDevice.identity] guardan el hostname en el nombre cuando la app ya
     * leyo su placa (el modelo sale de la misma lectura); si no, no hay con
     * que comparar.
     */
    fun expectedName(device: SavedDevice): String = device.identity.trim().ifBlank {
        if (device.model.isNotBlank()) device.name.trim() else ""
    }

    fun verdict(url: String, expected: String, answer: IdentityAnswer): Verdict {
        if (!needsCheck(url)) return Verdict.NotNeeded
        return when (answer) {
            IdentityAnswer.Unsupported -> Verdict.Unsupported
            IdentityAnswer.NoAnswer -> Verdict.Unverifiable
            is IdentityAnswer.Answered -> when {
                expected.isBlank() -> Verdict.Unverifiable
                sameName(expected, answer.name) -> Verdict.Match
                else -> Verdict.Mismatch(expected, answer.name.trim())
            }
        }
    }

    private fun sameName(a: String, b: String): Boolean = a.trim().equals(b.trim(), ignoreCase = true)
}
