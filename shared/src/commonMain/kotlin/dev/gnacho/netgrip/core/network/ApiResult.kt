package dev.gnacho.netgrip.core.network

import kotlinx.serialization.json.JsonElement

/** Resultado de una llamada a la API de NetGrip. */
sealed interface ApiResult<out T> {
    data class Ok<T>(val value: T) : ApiResult<T>
    data object Unauthorized : ApiResult<Nothing>
    data class RateLimited(val retryAfterSeconds: Long?) : ApiResult<Nothing>
    /**
     * Error HTTP. [message] lleva el texto de {"error":"..."} cuando el
     * cuerpo lo trae (escrituras); las lecturas lo dejan a null.
     * [rolledBack] y [state] vienen del sobre de las escrituras con
     * healthcheck: si el router deshizo el cambio y como quedo. Null cuando
     * el cuerpo no los trae.
     */
    data class HttpError(
        val code: Int,
        val message: String? = null,
        val rolledBack: Boolean? = null,
        val state: JsonElement? = null,
        /** Causa en una palabra cuando el router la manda (traspaso de la flota). */
        val problem: String? = null,
        /** Lo que contesto el otro router, si el fallo vino de el. */
        val peerStatus: Int? = null,
    ) : ApiResult<Nothing>
    data object Unreachable : ApiResult<Nothing>
    data class CertificateChanged(
        val host: String,
        val expectedFingerprint: String,
        val actualFingerprint: String,
    ) : ApiResult<Nothing>
    data class CertificateUnsupported(val message: String) : ApiResult<Nothing>
    data class Unknown(val message: String?) : ApiResult<Nothing>

    /**
     * La escritura no se ha enviado porque el usuario cancelo el desbloqueo
     * con el bloqueo del movil. No es un error del router.
     */
    data object Cancelled : ApiResult<Nothing>
}
