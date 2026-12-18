package dev.gnacho.netgrip.data.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * GET /api/disk: que ocupa el overlay del router, por consumidor. Los totales
 * viven en /api/system, asi que esto solo responde al "en que se va".
 */
@Serializable
data class DiskProbeDto(
    val consumers: List<DiskConsumerDto> = emptyList(),
)

/**
 * Un consumidor del overlay. Los que no tienen nada que limpiar siguen
 * listados con su tamano: la cifra informa aunque el boton no haga nada.
 */
@Serializable
data class DiskConsumerDto(
    val id: String = "",
    @SerialName("size_bytes") val sizeBytes: Long = 0,
    val count: Int = 0,
    /** La limpieza liberaria algo, o cortaria el crecimiento. */
    val cleanable: Boolean = false,
    /** Pista semantica que traduce la app. Hoy solo "grows". */
    val detail: String = "",
)

/** POST /api/disk/clean: el consumidor que se limpia. */
@Serializable
data class DiskCleanRequest(val id: String)
