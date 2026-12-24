package dev.gnacho.netgrip.core.network

import io.ktor.http.fromHttpToGmtDate
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Hora del router segun la cabecera Date de una respuesta, anclada al reloj
 * monotono del movil. Sirve para contar plazos que el router da en su reloj
 * (la ventana de confirmacion) sin depender de que el del movil coincida.
 */
class ServerClock(
    private val epochSeconds: Long,
    private val receivedAt: TimeMark,
) {
    /** Hora actual del router: la de la cabecera mas lo que ha pasado desde entonces. */
    fun nowEpochSeconds(): Long = epochSeconds + receivedAt.elapsedNow().inWholeSeconds

    companion object {
        /** Lee una cabecera Date HTTP; null si falta o no se entiende. */
        fun fromDateHeader(value: String?, timeSource: TimeSource = TimeSource.Monotonic): ServerClock? {
            val raw = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val millis = try {
                raw.fromHttpToGmtDate().timestamp
            } catch (_: Throwable) {
                return null
            }
            if (millis <= 0) return null
            return ServerClock(millis / 1_000, timeSource.markNow())
        }
    }
}
