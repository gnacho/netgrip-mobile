package dev.gnacho.netgrip.data.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * GET /api/kernel-cve: fallos conocidos del kernel que corre el router. El
 * panel compara la version contra su tabla, no consulta nada en la nube.
 */
@Serializable
data class KernelCveDto(
    val kernel: String = "",
    val findings: List<KernelCveFindingDto> = emptyList(),
)

/**
 * Un fallo concreto. [updatable] en false significa que la rama en uso no esta
 * en la tabla: el panel solo puede decir "no se sabe", nunca "estas a salvo".
 */
@Serializable
data class KernelCveFindingDto(
    val id: String = "",
    val kernel: String = "",
    val branch: String = "",
    @SerialName("fixed_in") val fixedIn: String = "",
    val what: String = "",
    val updatable: Boolean = false,
)

/**
 * GET /api/release-support: si la serie de OpenWrt que corre el equipo sigue
 * manteniendose aguas arriba. El panel lee la lista una vez al dia como mucho.
 */
@Serializable
data class ReleaseSupportDto(
    /** "25.12" para 25.12.6. */
    val series: String = "",
    val version: String = "",
    /** La serie final mas nueva aguas arriba. */
    val newest: String = "",
    /** supported, eol o unknown. */
    val state: String = "",
    /** Explica el estado solo cuando es unknown. */
    val reason: String = "",
    /** Cuando se leyo la lista (RFC 3339); vacio si vino de cache. */
    val checked: String = "",
)
