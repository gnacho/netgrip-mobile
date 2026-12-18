package dev.gnacho.netgrip.data.dto

import kotlinx.serialization.Serializable

/**
 * GET /api/changes: el historial de cambios arriesgados que aplico el panel,
 * el mas reciente primero. El router guarda con cada entrada el contenido que
 * habia antes, que es lo que hace posible deshacerla.
 */
@Serializable
data class ChangeJournalDto(
    val changes: List<ChangeDto> = emptyList(),
    /** El diario llego a su tope y se tiraron entradas viejas. */
    val capped: Boolean = false,
)

/** Una entrada del historial. */
@Serializable
data class ChangeDto(
    val id: String = "",
    /** Epoch en segundos. */
    val time: Long = 0,
    /** Configs UCI que escribio ("wireless", "network", "firewall"). */
    val configs: List<String> = emptyList(),
    /** Servicios que hubo que recargar, y que recargara el deshacer. */
    val reloads: List<String> = emptyList(),
    /** Entrada ya deshecha: no se ofrece deshacerla dos veces. */
    val undone: Boolean = false,
)

/**
 * Respuesta de POST /api/changes/undo. El deshacer se aplica por la misma
 * ventana de confirmacion que cualquier otro cambio arriesgado: si la red no
 * vuelve, el router devuelve lo que habia.
 */
@Serializable
data class ChangeUndoResponse(
    val status: String = "",
    val configs: List<String> = emptyList(),
    val confirm: ConfirmWindowDto? = null,
)
