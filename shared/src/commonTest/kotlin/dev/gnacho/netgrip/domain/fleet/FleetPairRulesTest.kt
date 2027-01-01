package dev.gnacho.netgrip.domain.fleet

import dev.gnacho.netgrip.data.dto.FleetPairNodeDto
import dev.gnacho.netgrip.domain.sites.PairTarget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FleetPairRulesTest {

    private fun node(id: String, link: String = "", error: String = "") =
        FleetPairNodeDto(id = id, name = id, address = "192.168.1.9", link = link, error = error)

    @Test
    fun unNodoConEnlaceEstaEmparejadoYNoDejaAviso() {
        val ok = node("ap", link = "netgrip://pair?u=http%3A%2F%2Fx&t=ngt&n=ap")
        assertTrue(FleetPairRules.paired(ok))
        assertFalse(FleetPairRules.failed(ok))
        assertNull(FleetPairRules.issueOf(ok))
    }

    @Test
    fun unNodoSinEnlaceYSinErrorNoCuentaComoFallo() {
        // Es el nodo que no se pidio: no se puede distinguir de uno pedido si
        // no se mira el error, y de ahi venia el bucle.
        val silent = node("ap")
        assertFalse(FleetPairRules.paired(silent))
        assertFalse(FleetPairRules.failed(silent))
    }

    @Test
    fun unNodoConErrorYEnlaceCuentaComoEmparejado() {
        val both = node("ap", link = "netgrip://pair?u=http%3A%2F%2Fx&t=ngt&n=ap", error = "warning")
        assertTrue(FleetPairRules.paired(both))
        assertFalse(FleetPairRules.failed(both))
    }

    @Test
    fun cadaFraseDelGatewaySeClasifica() {
        assertEquals(
            FleetPairRules.Failure.NO_PASSWORD,
            FleetPairRules.classify("no fleet password stored for AP salon"),
        )
        assertEquals(FleetPairRules.Failure.NOT_IN_FLEET, FleetPairRules.classify("node not found"))
        assertEquals(FleetPairRules.Failure.NAME_TAKEN, FleetPairRules.classify("token name already in use"))
        assertEquals(FleetPairRules.Failure.REJECTED, FleetPairRules.classify("login failed: http 401"))
        assertEquals(FleetPairRules.Failure.REJECTED, FleetPairRules.classify("invalid pair response from rt4"))
        assertEquals(FleetPairRules.Failure.REJECTED, FleetPairRules.classify("rt4 answered http 500"))
        assertEquals(FleetPairRules.Failure.UNREACHABLE, FleetPairRules.classify("dial tcp: i/o timeout"))
        assertEquals(FleetPairRules.Failure.UNREACHABLE, FleetPairRules.classify("connection refused"))
        assertEquals(FleetPairRules.Failure.UNREACHABLE, FleetPairRules.classify("no such host"))
    }

    @Test
    fun loQueNoSeReconoceSeEnseñaTalCual() {
        val issue = FleetPairRules.issueOf(node("ap", error = "  raro del futuro  "))
        assertEquals(FleetPairRules.Failure.UNKNOWN, issue?.kind)
        assertEquals("raro del futuro", issue?.detail)
    }

    @Test
    fun elFalloDeLaPeticionEnteraSeDistingueDelDeUnNodo() {
        assertEquals(FleetPairRules.Failure.NO_PERMISSION, FleetPairRules.requestFailure(403, reachable = true))
        assertEquals(FleetPairRules.Failure.HOME_ONLY, FleetPairRules.requestFailure(403, reachable = true, homeOnly = true))
        assertEquals(FleetPairRules.Failure.UNSUPPORTED, FleetPairRules.requestFailure(404, reachable = true))
        assertEquals(FleetPairRules.Failure.UNREACHABLE, FleetPairRules.requestFailure(null, reachable = false))
        assertEquals(FleetPairRules.Failure.UNKNOWN, FleetPairRules.requestFailure(500, reachable = true))
    }

    @Test
    fun unNodoQueFalloNoSePideEnElSiguienteTic() {
        val ids = listOf("ap", "attic")
        val failed = mapOf("ap" to 1_000L)
        assertEquals(listOf("attic"), FleetPairRules.idsToPair(ids, failed, now = 1_060))
    }

    @Test
    fun pasadoElPlazoSeVuelveAIntentar() {
        val failed = mapOf("ap" to 1_000L)
        val now = 1_000L + FleetPairRules.RETRY_AFTER_SECONDS
        assertEquals(listOf("ap"), FleetPairRules.idsToPair(listOf("ap"), failed, now))
        assertEquals(emptyList(), FleetPairRules.idsToPair(listOf("ap"), failed, now - 1))
    }

    @Test
    fun unNodoQueYaFuncionaDejaDeContarComoRoto() {
        val previous = mapOf("ap" to 1_000L, "attic" to 1_000L)
        val next = FleetPairRules.updateFailures(
            previous,
            listOf(node("ap", link = "netgrip://pair?u=http%3A%2F%2Fx&t=ngt&n=ap"), node("attic", error = "node not found")),
            now = 2_000L,
        )
        assertNull(next["ap"])
        assertEquals(2_000L, next["attic"])
    }

    @Test
    fun unNodoSinIdNoEnsuciaElRegistro() {
        val next = FleetPairRules.updateFailures(emptyMap(), listOf(node("", error = "boom")), now = 5L)
        assertEquals(emptyMap(), next)
    }

    private val fp = "ab".repeat(32)

    @Test
    fun laHuellaDelEnlaceSeFijaEnElHostDelEnlaceSoloPorHttps() {
        val target = PairTarget(url = "https://192.168.1.4", token = "ngt", fingerprint = fp)
        val pin = FleetPairRules.linkPin("https://192.168.1.4", target)
        assertEquals("192.168.1.4", pin?.host)
        assertEquals(fp, pin?.sha256)
        // Por http no hay certificado que fijar.
        assertNull(FleetPairRules.linkPin("http://192.168.1.4", target))
        // La direccion externa puede servir otro certificado (#140).
        assertNull(FleetPairRules.linkPin("https://ap.example.org", target))
        // Un enlace sin f, o sin enlace, no fija nada.
        assertNull(FleetPairRules.linkPin("https://192.168.1.4", target.copy(fingerprint = "")))
        assertNull(FleetPairRules.linkPin("https://192.168.1.4", null))
    }
}
