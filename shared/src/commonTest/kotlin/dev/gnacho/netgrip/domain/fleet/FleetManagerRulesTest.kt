package dev.gnacho.netgrip.domain.fleet

import dev.gnacho.netgrip.core.network.ApiResult
import dev.gnacho.netgrip.data.api.parseHttpError
import dev.gnacho.netgrip.data.dto.FleetDto
import dev.gnacho.netgrip.data.dto.FleetNodeDto
import dev.gnacho.netgrip.data.dto.FleetRefDto
import dev.gnacho.netgrip.domain.fleet.FleetManagerRules.Manager
import dev.gnacho.netgrip.i18n.I18n
import dev.gnacho.netgrip.i18n.Lang
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FleetManagerRulesTest {

    @BeforeTest
    fun spanish() = I18n.set(Lang.ES)

    @AfterTest
    fun reset() = I18n.set(Lang.ES)

    private val self = FleetRefDto("a", "salon", "a:443")
    private val boss = FleetRefDto("m", "maestro", "m:443")

    @Test
    fun theManagerComesFromTheFleetAnswer() {
        assertEquals(Manager.Self, FleetManagerRules.managerOf(FleetDto(canManage = true, manager = self, self = self)))
        assertEquals(
            Manager.Other("m", "maestro", "m:443"),
            FleetManagerRules.managerOf(FleetDto(canManage = false, managedBy = "m", manager = boss, self = self)),
        )
        assertEquals(Manager.None, FleetManagerRules.managerOf(FleetDto(canManage = false, self = self)))
        // Panel anterior: sin manager ni self, el gateway gestiona.
        assertEquals(Manager.Self, FleetManagerRules.managerOf(FleetDto()))
        assertEquals(
            Manager.Other("m", "maestro", "m:443"),
            FleetManagerRules.managerOf(
                FleetDto(canManage = false, managedBy = "m", nodes = listOf(FleetNodeDto(id = "m", name = "maestro", address = "m:443"))),
            ),
        )
        assertEquals(Manager.Unknown, FleetManagerRules.managerOf(FleetDto(canManage = false)))
        // Maestro antiguo: la flota paso a otro router.
        assertEquals(
            Manager.Other("m", "maestro", "m:443"),
            FleetManagerRules.managerOf(FleetDto(canManage = false, self = self, supersededBy = boss)),
        )
    }

    @Test
    fun theHandoverErrorBodyKeepsTheProblemAndThePeerStatus() {
        val error = parseHttpError(502, """{"error":"peer said no","problem":"peer_error","peer_status":500}""")
        assertEquals("peer_error", error.problem)
        assertEquals(500, error.peerStatus)
        val plain = parseHttpError(403, """{"error":"forbidden"}""")
        assertNull(plain.problem)
        assertNull(plain.peerStatus)
    }

    @Test
    fun desdeFueraDeCasaSeDiceQueHayQueEstarEnCasaNoQueFaltaPermiso() {
        val remote = ApiResult.HttpError(403, "not available from outside: connect at home to do this")
        val expected = "maestro solo acepta esto desde su red de casa. Conéctate a ella y vuelve a intentarlo."
        assertEquals(expected, FleetManagerRules.memberTakeoverFailure(remote, "maestro", "salon")?.message)
        assertEquals(expected, FleetManagerRules.handoverFailure(remote, "maestro", "salon")?.message)
        assertEquals(expected, FleetManagerRules.claimFailure(remote, "maestro")?.message)
        assertEquals(expected, FleetManagerRules.confirmFailure(remote, "maestro")?.message)
        assertEquals(expected, FleetManagerRules.takeoverFailure(remote, "maestro", "viejo")?.message)
        assertEquals(expected, FleetManagerRules.leaveFailure(remote, "maestro")?.message)
        // Un 403 sin esa frase sigue siendo un problema de permisos.
        assertEquals(
            "Falta el permiso de propietario en maestro.",
            FleetManagerRules.memberTakeoverFailure(ApiResult.HttpError(403, "owner only"), "maestro", "salon")?.message,
        )
    }

    private fun handover(code: Int, problem: String? = null, message: String? = null, peer: Int? = null) =
        FleetManagerRules.handoverFailure(ApiResult.HttpError(code, message, problem = problem, peerStatus = peer), "maestro", "salon")

    @Test
    fun everyHandoverProblemIsExplained() {
        assertEquals(
            "maestro no ha podido hablar con salon. Comprueba que salon está encendido y que maestro llega a él.",
            handover(502, "unreachable")?.message,
        )
        assertEquals("salon ha rechazado el código: ha caducado o ya se usó. Vuelve a empezar.", handover(502, "code_rejected")?.message)
        assertFalse(handover(502, "code_rejected")!!.retry)
        assertEquals("salon limita los intentos. Espera unos minutos y vuelve a empezar.", handover(502, "throttled")?.message)
        assertEquals("salon ha contestado con un error (HTTP 500).", handover(502, "peer_error", peer = 500)?.message)
        assertEquals("salon ha contestado con un error.", handover(502, "peer_error")?.message)
        val save = handover(500, "local_save")!!
        assertEquals("maestro no pudo guardar el cambio. Reintenta: el mismo código sigue valiendo.", save.message)
        assertTrue(save.retry)
        val password = handover(400, message = "self_password is not this router's root password")!!
        assertEquals("La contraseña de maestro no es correcta.", password.message)
        assertTrue(password.retry)
        assertEquals("maestro ya no es el maestro, o falta el permiso de propietario en él.", handover(403)?.message)
        assertEquals("maestro ya tiene otro traspaso en curso. Espera a que termine.", handover(409)?.message)
        assertEquals("maestro no tiene una versión que permita traspasar el maestro. Actualiza su panel.", handover(404)?.message)
        assertEquals("maestro no pudo comprobar su contraseña. Reintenta.", handover(502, message = "rpcd unreachable")?.message)
        assertEquals(
            "Demasiados intentos. Espera 30 segundos.",
            FleetManagerRules.handoverFailure(ApiResult.RateLimited(30), "maestro", "salon")?.message,
        )
        assertEquals("No se puede alcanzar maestro.", FleetManagerRules.handoverFailure(ApiResult.Unreachable, "maestro", "salon")?.message)
        assertNull(FleetManagerRules.handoverFailure(ApiResult.Cancelled, "maestro", "salon"), "cancelar el bloqueo no es un fallo")
    }

    @Test
    fun claimAndConfirmErrorsAreExplained() {
        assertEquals("salon ya es el maestro de la flota.", FleetManagerRules.claimFailure(ApiResult.HttpError(409, "x"), "salon")?.message)
        assertEquals(
            "salon no acepta la petición: hace falta el permiso de propietario en ese router.",
            FleetManagerRules.claimFailure(ApiResult.HttpError(403, "x"), "salon")?.message,
        )
        assertEquals(
            "salon no tiene una versión que permita elegir el maestro. Actualiza su panel.",
            FleetManagerRules.claimFailure(ApiResult.HttpError(404, null), "salon")?.message,
        )
        assertNull(FleetManagerRules.claimFailure(ApiResult.Cancelled, "salon"))
        assertEquals(
            "El código no vale o ha caducado. Vuelve a empezar.",
            FleetManagerRules.confirmFailure(ApiResult.HttpError(403, "x"), "salon")?.message,
        )
        assertEquals(
            "La flota ya tiene maestro: usa Cambiar maestro.",
            FleetManagerRules.confirmFailure(ApiResult.HttpError(409, "x"), "salon")?.message,
        )
        val throttled = FleetManagerRules.confirmFailure(ApiResult.RateLimited(null), "salon")!!
        assertEquals("Demasiados intentos. Espera un poco.", throttled.message)
        assertTrue(throttled.retry)
    }

    @Test
    fun theTypedNameMatchesNameOrIdIgnoringCaseAndSpaces() {
        assertTrue(FleetManagerRules.confirmMatches("  MAESTRO ", boss))
        assertTrue(FleetManagerRules.confirmMatches("M", boss))
        assertFalse(FleetManagerRules.confirmMatches("maestr", boss))
        assertFalse(FleetManagerRules.confirmMatches("   ", boss))
    }

    private fun takeover(code: Int, message: String? = null) =
        FleetManagerRules.takeoverFailure(ApiResult.HttpError(code, message), "salon", "maestro")

    @Test
    fun everyTakeoverErrorIsExplained() {
        val mismatch = takeover(400, "type the current manager's name to confirm the takeover")!!
        assertEquals("El nombre escrito no coincide con maestro.", mismatch.message)
        assertTrue(mismatch.retry)
        assertEquals("El código no vale o ha caducado. Vuelve a empezar.", takeover(403, "invalid code")?.message)
        assertEquals("salon no tiene una versión que permita tomar la gestión. Actualiza su panel.", takeover(404)?.message)
        assertEquals(
            "maestro responde: no hace falta tomar la gestión, usa Cambiar maestro.",
            takeover(409, "the fleet manager answers: hand the fleet over from it instead")?.message,
        )
        assertEquals(
            "La flota no tiene maestro: usa Hacer maestro.",
            takeover(409, "nobody manages this fleet: confirm the claim instead")?.message,
        )
        assertEquals("salon ya es el maestro de la flota.", takeover(409, "this node already manages the fleet")?.message)
        val wait = FleetManagerRules.takeoverFailure(ApiResult.RateLimited(12), "salon", "maestro")!!
        assertEquals("Demasiados intentos. Espera 12 segundos.", wait.message)
        assertTrue(wait.retry)
        assertNull(FleetManagerRules.takeoverFailure(ApiResult.Cancelled, "salon", "maestro"))
    }

    private fun member(code: Int, problem: String? = null, message: String? = null) =
        FleetManagerRules.memberTakeoverFailure(ApiResult.HttpError(code, message, problem = problem), "salon", "garaje")

    @Test
    fun everyMemberTakeoverErrorIsExplained() {
        assertEquals(
            "garaje no acepta esa contraseña. Si usaste un permiso guardado, puede que sea de solo lectura.",
            member(400, "wrong_password")?.message,
        )
        assertEquals("garaje ya no está en la flota de salon.", member(404)?.message)
        assertEquals("salon no ha podido hablar con garaje. Comprueba que garaje está encendido.", member(502, "unreachable")?.message)
        assertEquals("salon no ha podido hablar con garaje. Comprueba que garaje está encendido.", member(502, "timeout")?.message)
        assertEquals("garaje ha contestado con un error: boom", member(502, "peer_error", "boom")?.message)
        assertEquals("Falta el permiso de propietario en salon.", member(403)?.message)
        assertNull(FleetManagerRules.memberTakeoverFailure(ApiResult.Cancelled, "salon", "garaje"))
    }

    @Test
    fun everyLeaveErrorIsExplained() {
        fun leave(code: Int) = FleetManagerRules.leaveFailure(ApiResult.HttpError(code, "x"), "maestro")?.message
        assertEquals("maestro gestiona routers todavía: traspasa la flota antes de pasarlo a miembro.", leave(409))
        assertEquals("Falta el permiso de propietario en maestro.", leave(403))
        assertEquals("maestro no tiene una versión que permita salir de la flota. Actualiza su panel.", leave(404))
        assertNull(FleetManagerRules.leaveFailure(ApiResult.Cancelled, "maestro"))
    }

    @Test
    fun theMessagesSpeakEnglishToo() {
        I18n.set(Lang.EN)
        assertEquals("The password of maestro is not correct.", handover(400, message = "self_password is not this router's root password")?.message)
        assertEquals("salon is already the fleet manager.", FleetManagerRules.claimFailure(ApiResult.HttpError(409, "x"), "salon")?.message)
    }

    // #140: el `problem` de gnacho/netgrip#1525 manda sobre el codigo HTTP,
    // que no distingue un 409 de otro. Se parsea el cuerpo real del panel.
    private fun refusal(code: Int, problem: String, error: String = "refused") =
        parseHttpError(code, """{"error":"$error","problem":"$problem"}""")

    @Test
    fun unClaimConNeedsHandoverNoDiceQueYaEsElMaestro() {
        assertEquals(
            "La flota ya tiene maestro: usa Cambiar maestro.",
            FleetManagerRules.claimFailure(refusal(409, "needs_handover"), "salon")?.message,
        )
        assertEquals(
            "salon fue el maestro y otro router tomó la gestión: pásalo a miembro antes.",
            FleetManagerRules.claimFailure(refusal(409, "superseded"), "salon")?.message,
        )
        assertEquals(
            "salon ya tiene otro traspaso en curso. Espera a que termine.",
            FleetManagerRules.claimFailure(refusal(409, "handover_busy"), "salon")?.message,
        )
    }

    @Test
    fun unTakeoverSeLeePorElCodigoYNoPorLaFraseEnIngles() {
        // La frase no trae ninguna de las palabras que buscaba la app.
        assertEquals(
            "La flota no tiene maestro: usa Hacer maestro.",
            FleetManagerRules.takeoverFailure(refusal(409, "no_manager", "refused"), "salon", "maestro")?.message,
        )
        val mismatch = FleetManagerRules.takeoverFailure(refusal(400, "confirm_mismatch"), "salon", "maestro")
        assertEquals("El nombre escrito no coincide con maestro.", mismatch?.message)
        assertTrue(mismatch?.retry == true)
    }

    @Test
    fun unLeaveConHandoverBusyNoDiceQueGestionaRouters() {
        assertEquals(
            "salon ya tiene otro traspaso en curso. Espera a que termine.",
            FleetManagerRules.leaveFailure(refusal(409, "handover_busy"), "salon")?.message,
        )
    }

    @Test
    fun sinProblemOConUnoDesconocidoMandaElCodigoHttpComoAntes() {
        assertEquals("salon ya es el maestro de la flota.", FleetManagerRules.claimFailure(ApiResult.HttpError(409, "x"), "salon")?.message)
        assertEquals("salon ya es el maestro de la flota.", FleetManagerRules.claimFailure(refusal(409, "brand_new"), "salon")?.message)
    }

    @Test
    fun elMensajeNuevoTieneTraduccion() {
        I18n.set(Lang.EN)
        assertEquals(
            "salon used to manage the fleet and another router took over: make it a member first.",
            FleetManagerRules.claimFailure(refusal(409, "superseded"), "salon")?.message,
        )
    }
}
