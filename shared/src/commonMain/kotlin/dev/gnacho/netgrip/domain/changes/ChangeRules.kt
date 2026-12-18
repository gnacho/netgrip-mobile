package dev.gnacho.netgrip.domain.changes

import dev.gnacho.netgrip.data.dto.ChangeDto
import dev.gnacho.netgrip.data.dto.ChangeJournalDto

/**
 * Que ensenar del historial de cambios del router y que se puede deshacer.
 * El panel guarda hasta cien entradas, pero en un movil lo util es lo de
 * ahora mismo: quien quiera la lista entera la tiene en el panel web.
 */
object ChangeRules {

    /** Cuantas entradas caben en la tarjeta sin convertirla en un listado. */
    const val VISIBLE = 5

    /**
     * Las entradas que vale la pena pintar. El router las da de la mas nueva
     * a la mas vieja, asi que basta con cortar: una entrada sin id no se
     * puede deshacer ni identificar, y no se muestra.
     */
    fun recent(journal: ChangeJournalDto?, limit: Int = VISIBLE): List<ChangeDto> =
        journal?.changes.orEmpty()
            .filter { it.id.isNotBlank() }
            .take(limit)

    /**
     * Deshacer solo tiene sentido una vez: el router marca la entrada y
     * rechaza el segundo intento, asi que el boton tampoco se ofrece.
     */
    fun canUndo(change: ChangeDto): Boolean = !change.undone && change.id.isNotBlank()

    /**
     * Que tocó el cambio, con los nombres UCI que usa el router. Si no
     * registro ninguna config, los servicios recargados dicen casi lo mismo.
     */
    fun touched(change: ChangeDto): List<String> =
        change.configs.filter { it.isNotBlank() }
            .ifEmpty { change.reloads.filter { it.isNotBlank() } }

    /** Hay algo que ensenar: sin entradas la tarjeta no se dibuja. */
    fun hasEntries(journal: ChangeJournalDto?): Boolean = recent(journal).isNotEmpty()

    /**
     * El diario llego a su tope y tiro entradas viejas. Solo se avisa si
     * ademas hay algo que ensenar: un aviso suelto no ayuda a nadie.
     */
    fun showsCapped(journal: ChangeJournalDto?): Boolean =
        journal?.capped == true && hasEntries(journal)
}
