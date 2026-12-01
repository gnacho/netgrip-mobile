package dev.gnacho.netgrip.data.dto

import kotlinx.serialization.Serializable

/**
 * GET /api/whoami: el router resuelve quien llama a partir de la cookie de
 * sesion o del token Bearer. [role] es "owner" (todo) o "viewer" (solo
 * lectura); el cliente lo usa para mostrarlo, nunca para decidir permisos,
 * que ya los decide el router en cada peticion.
 */
@Serializable
data class WhoAmIDto(
    val role: String = "",
    val name: String = "",
)
