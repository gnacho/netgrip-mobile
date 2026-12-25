package dev.gnacho.netgrip.data.api

/**
 * De donde saca el cliente el token de propietario para una escritura.
 *
 * Las lecturas van con el token viewer, que no caduca y no pide nada. Las
 * escrituras piden aqui el token owner, que puede estar protegido por el
 * bloqueo del movil: [ownerToken] es quien decide si hay que pedir la huella
 * o el PIN antes de darlo.
 */
fun interface WriteCredentials {
    /**
     * [interactive] es false en las escrituras que la app lanza sola (la
     * flota cada minuto): ahi nunca se pide el bloqueo, se usa el token solo
     * si el movil ya esta desbloqueado para la app.
     */
    suspend fun ownerToken(interactive: Boolean): WriteGrant
}

/** Respuesta de [WriteCredentials.ownerToken]. */
sealed interface WriteGrant {
    data class Token(val token: String) : WriteGrant

    /** El usuario cancelo el desbloqueo (o no se podia pedir): no se escribe. */
    data object Cancelled : WriteGrant

    /** No hay token owner guardado: la escritura va con la sesion de siempre. */
    data object Missing : WriteGrant

    /** El token ya no se puede leer (clave invalidada...): [message] lo explica. */
    data class Refused(val message: String) : WriteGrant
}
