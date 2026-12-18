package dev.gnacho.netgrip.domain.disk

import dev.gnacho.netgrip.data.dto.DiskConsumerDto
import dev.gnacho.netgrip.data.dto.DiskProbeDto

/**
 * Que ensenar de /api/disk. El overlay de un router se llena con tres cosas
 * conocidas, y el panel las mide: la app solo ordena y dice cual se puede
 * liberar, sin decidir por su cuenta que es basura.
 */
object DiskRules {

    /** Lo que marca el router como "esto sigue creciendo en disco". */
    const val DETAIL_GROWS = "grows"

    /**
     * Los consumidores que vale la pena pintar, del que mas ocupa al que
     * menos. Uno a cero que ademas no se puede limpiar no dice nada: ni ocupa
     * ni hay nada que hacer con el.
     */
    fun visible(probe: DiskProbeDto?): List<DiskConsumerDto> =
        probe?.consumers.orEmpty()
            .filter { it.id.isNotBlank() && (it.sizeBytes > 0 || it.cleanable) }
            .sortedByDescending { it.sizeBytes }

    /** Lo que ocupan entre todos, para encabezar la tarjeta. */
    fun total(probe: DiskProbeDto?): Long = visible(probe).sumOf { it.sizeBytes }

    /**
     * El boton de limpiar. Lo decide el router: un consumidor sin nada que
     * hacer queda listado con su tamano y el boton apagado.
     */
    fun canClean(consumer: DiskConsumerDto): Boolean =
        consumer.cleanable && consumer.id.isNotBlank()

    /** El consumidor no solo ocupa, sigue escribiendo. */
    fun grows(consumer: DiskConsumerDto): Boolean = consumer.detail == DETAIL_GROWS

    /** Sin consumidores que ensenar, la tarjeta no se dibuja. */
    fun hasData(probe: DiskProbeDto?): Boolean = visible(probe).isNotEmpty()
}
