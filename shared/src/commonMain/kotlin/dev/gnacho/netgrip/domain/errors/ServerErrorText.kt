package dev.gnacho.netgrip.domain.errors

import dev.gnacho.netgrip.core.network.ApiResult
import dev.gnacho.netgrip.i18n.tr

/**
 * Textos de error del router para la interfaz. El servidor responde en
 * ingles; aqui se traducen los que la app ve con frecuencia y el resto pasa
 * tal cual, para no perder el detalle.
 */
object ServerErrorText {

    /**
     * Mensaje de un [ApiResult.HttpError]: el texto del router traducido si
     * se conoce, o [fallback] si no trae ninguno. Cuando el router dice que
     * deshizo la escritura se anade, para que se sepa como quedo.
     */
    fun describe(
        error: ApiResult.HttpError,
        fallback: String = tr("El router respondió con error HTTP {0}", error.code),
    ): String {
        val base = error.message?.takeIf { it.isNotBlank() }?.let { translate(it) } ?: fallback
        return if (error.rolledBack == true) tr("{0} (el router deshizo el cambio)", base) else base
    }

    /**
     * Lo que contesta un panel desde gnacho/netgrip#1696 cuando una escritura
     * llega por la puerta remota y solo se acepta desde la red de casa.
     */
    const val HOME_ONLY = "not available from outside: connect at home to do this"

    /** True si el router rechaza la peticion por llegar desde fuera de casa. */
    fun isHomeOnly(error: ApiResult.HttpError): Boolean =
        error.code == 403 && error.message?.trim() == HOME_ONLY

    /** Traduce un mensaje del router si es uno de los conocidos. */
    fun translate(raw: String): String {
        val message = raw.trim()
        exact(message)?.let { return it }
        prefixed(message)?.let { return it }
        return message
    }

    // Verificados en netgrip-git internal/server (server.go, confirm.go,
    // telegram.go, ntfy.go) e internal/modules (wifi.go, remote.go).
    private fun exact(message: String): String? = when (message) {
        "owner only" -> tr("Solo el propietario del router puede hacer esto")
        HOME_ONLY -> tr("Esto solo se puede hacer conectado a la red de casa del router")
        "viewer token: read only" -> tr("Esta sesión es de solo lectura: el router rechaza los cambios")
        "another change is being applied, try again in a moment" ->
            tr("El router está aplicando otro cambio. Inténtalo de nuevo en un momento")
        "no pending confirm" -> tr("No hay ningún cambio pendiente de confirmar")
        "invalid json", "invalid_body" -> tr("El router no ha entendido la petición")
        "nothing to change", "no toggle requested" -> tr("No hay nada que cambiar")
        "WPA key must be between 8 and 63 characters" ->
            tr("La contraseña del WiFi debe tener entre 8 y 63 caracteres")
        "remote access only applies on the gateway (needs WAN and firewall)" ->
            tr("El acceso remoto solo se aplica en el router principal (necesita WAN y cortafuegos)")
        "telegram not configured or disabled" -> tr("Telegram no está configurado o está desactivado")
        "ntfy not configured or disabled" -> tr("ntfy no está configurado o está desactivado")
        "botToken and chatId are required" -> tr("Faltan el token del bot y el chat")
        "save_failed" -> tr("El router no ha podido guardar la configuración")
        else -> null
    }

    private fun prefixed(message: String): String? = when {
        // "wifi healthcheck failed, rolled back" y la variante con las redes
        // que no emiten.
        message.startsWith("wifi healthcheck failed") ->
            tr("El WiFi no superó la comprobación tras el cambio")
        message.startsWith("radio healthcheck failed") ->
            tr("La radio no superó la comprobación tras el cambio")
        message.startsWith("remote access healthcheck failed") ->
            tr("El acceso remoto no superó la comprobación tras el cambio")
        message.startsWith("invalid MAC address") -> withValue(tr("Dirección MAC no válida"), message)
        message.startsWith("invalid channel") -> withValue(tr("Canal no válido"), message)
        message.startsWith("unknown Wi-Fi encryption") -> withValue(tr("Cifrado WiFi desconocido"), message)
        else -> null
    }

    /** Conserva el valor que el router cito tras los dos puntos, si lo hay. */
    private fun withValue(text: String, message: String): String {
        val value = message.substringAfter(": ", missingDelimiterValue = "").trim()
        return if (value.isEmpty()) text else "$text: $value"
    }
}
