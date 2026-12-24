package dev.gnacho.netgrip.discovery

import dev.gnacho.netgrip.domain.sites.IdentityAnswer

/**
 * Pregunta a un host concreto, sin credenciales, que NetGrip es. Usa la misma
 * sonda UDP que el descubrimiento, pero dirigida a una sola direccion.
 */
fun interface RouterIdentityProbe {
    suspend fun identify(host: String): IdentityAnswer

    companion object {
        /** Para plataformas y pruebas que no pueden mandar la sonda. */
        val Unsupported = RouterIdentityProbe { IdentityAnswer.Unsupported }
    }
}

expect fun platformRouterIdentityProbe(): RouterIdentityProbe
