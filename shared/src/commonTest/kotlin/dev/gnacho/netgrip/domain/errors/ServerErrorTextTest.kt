package dev.gnacho.netgrip.domain.errors

import dev.gnacho.netgrip.core.network.ApiResult
import dev.gnacho.netgrip.i18n.I18n
import dev.gnacho.netgrip.i18n.Lang
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ServerErrorTextTest {

    @BeforeTest
    fun reset() {
        I18n.set(Lang.ES)
    }

    @AfterTest
    fun restore() {
        I18n.set(Lang.ES)
    }

    @Test
    fun loQueSoloValeDesdeCasaNoSeConfundeConPermisos() {
        val remote = ApiResult.HttpError(403, "not available from outside: connect at home to do this")
        assertEquals("Esto solo se puede hacer conectado a la red de casa del router", ServerErrorText.describe(remote))
        kotlin.test.assertTrue(ServerErrorText.isHomeOnly(remote))
        kotlin.test.assertFalse(ServerErrorText.isHomeOnly(ApiResult.HttpError(403, "owner only")))
        kotlin.test.assertFalse(ServerErrorText.isHomeOnly(ApiResult.HttpError(400, "not available from outside: connect at home to do this")))
    }

    @Test
    fun permisosYSoloLecturaSalenEnCastellano() {
        assertEquals("Solo el propietario del router puede hacer esto", ServerErrorText.translate("owner only"))
        assertEquals(
            "Esta sesión es de solo lectura: el router rechaza los cambios",
            ServerErrorText.translate("viewer token: read only"),
        )
    }

    @Test
    fun laVentanaDeConfirmacionYElCambioEnCurso() {
        assertEquals("No hay ningún cambio pendiente de confirmar", ServerErrorText.translate("no pending confirm"))
        assertEquals(
            "El router está aplicando otro cambio. Inténtalo de nuevo en un momento",
            ServerErrorText.translate("another change is being applied, try again in a moment"),
        )
    }

    @Test
    fun validacionDeWifiYAccesoRemoto() {
        assertEquals(
            "La contraseña del WiFi debe tener entre 8 y 63 caracteres",
            ServerErrorText.translate("WPA key must be between 8 and 63 characters"),
        )
        assertEquals("No hay nada que cambiar", ServerErrorText.translate("nothing to change"))
        assertEquals("No hay nada que cambiar", ServerErrorText.translate("no toggle requested"))
        assertEquals(
            "El WiFi no superó la comprobación tras el cambio",
            ServerErrorText.translate("wifi healthcheck failed, not broadcasting: casa, rolled back"),
        )
        assertEquals(
            "El acceso remoto no superó la comprobación tras el cambio",
            ServerErrorText.translate("remote access healthcheck failed, rolled back"),
        )
        assertEquals(
            "El acceso remoto solo se aplica en el router principal (necesita WAN y cortafuegos)",
            ServerErrorText.translate("remote access only applies on the gateway (needs WAN and firewall)"),
        )
    }

    @Test
    fun conPrefijoSeConservaElValorCitado() {
        assertEquals("Canal no válido: \"200\"", ServerErrorText.translate("invalid channel: \"200\""))
        assertEquals("Dirección MAC no válida: \"zz\"", ServerErrorText.translate("invalid MAC address: \"zz\""))
    }

    @Test
    fun unMensajeDesconocidoPasaTalCual() {
        assertEquals("update: dial tcp: i/o timeout", ServerErrorText.translate("update: dial tcp: i/o timeout"))
        // Solo coincidencia exacta: un texto que contiene una clave no se traduce.
        assertEquals("owner only for now", ServerErrorText.translate("owner only for now"))
    }

    @Test
    fun describeAnadeElRollbackYUsaElCodigoSinMensaje() {
        assertEquals(
            "sqm reload failed (el router deshizo el cambio)",
            ServerErrorText.describe(ApiResult.HttpError(500, "sqm reload failed", rolledBack = true)),
        )
        assertEquals(
            "No hay nada que cambiar",
            ServerErrorText.describe(ApiResult.HttpError(500, "nothing to change", rolledBack = false)),
        )
        assertEquals(
            "El router respondió con error HTTP 502",
            ServerErrorText.describe(ApiResult.HttpError(502)),
        )
        assertEquals("Error HTTP 502", ServerErrorText.describe(ApiResult.HttpError(502), "Error HTTP 502"))
    }

    @Test
    fun enInglesSeTraduceTambien() {
        I18n.set(Lang.EN)
        assertEquals("Only the router owner can do this", ServerErrorText.translate("owner only"))
        assertEquals(
            "The WiFi failed the check after the change (the router reverted the change)",
            ServerErrorText.describe(
                ApiResult.HttpError(500, "wifi healthcheck failed, rolled back", rolledBack = true),
            ),
        )
    }
}
