package dev.gnacho.netgrip.domain.fleet

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FleetSyncRulesTest {

    // Un router con id de nodo en estas pruebas lo dio de alta la flota,
    // salvo que se diga lo contrario.
    private fun device(
        id: String,
        host: String,
        node: String = "",
        fromFleet: Boolean = node.isNotBlank(),
        https: Boolean = false,
    ) = FleetSyncRules.Device(id, host, node, fromFleet, https)

    private fun node(id: String, host: String, https: Boolean = false) = FleetSyncRules.Node(id, host, https)

    @Test
    fun unNodoQueCambiaDeIpMueveElRouterQueYaExiste() {
        val actions = FleetSyncRules.reconcile(
            devices = listOf(device("d1", "192.168.1.90", node = "attic")),
            nodes = listOf(node("attic", "192.168.1.91")),
        )
        assertEquals(listOf(FleetSyncRules.Action.Move("d1", "attic")), actions)
    }

    @Test
    fun unNodoQueNoSeHaMovidoNoProduceNingunCambio() {
        val actions = FleetSyncRules.reconcile(
            devices = listOf(device("d1", "192.168.1.90", node = "attic")),
            nodes = listOf(node("attic", "192.168.1.90")),
        )
        assertTrue(actions.isEmpty())
    }

    @Test
    fun unRouterQueYaNoEstaEnLaFlotaSeMarcaPeroNoSeBorra() {
        val actions = FleetSyncRules.reconcile(
            devices = listOf(
                device("d1", "192.168.1.1", node = "casa"),
                device("d2", "192.168.1.90", node = "attic"),
            ),
            nodes = listOf(node("casa", "192.168.1.1")),
        )
        assertEquals(listOf(FleetSyncRules.Action.Gone("d2")), actions)
    }

    @Test
    fun unRouterAnadidoAManoNoLoToccaLaSincronizacion() {
        val actions = FleetSyncRules.reconcile(
            devices = listOf(device("manual", "10.0.0.5")),
            nodes = listOf(node("casa", "192.168.1.1")),
        )
        assertTrue(actions.isEmpty())
    }

    @Test
    fun unRouterGuardadoSinIdentidadLaAdoptaSiLaFlotaLoNombra() {
        val actions = FleetSyncRules.reconcile(
            devices = listOf(device("d1", "192.168.1.1")),
            nodes = listOf(node("casa", "192.168.1.1")),
        )
        assertEquals(listOf(FleetSyncRules.Action.Adopt("d1", "casa")), actions)
    }

    @Test
    fun unaFlotaVaciaNoAcusaANadie() {
        val actions = FleetSyncRules.reconcile(
            devices = listOf(device("d1", "192.168.1.1", node = "casa")),
            nodes = emptyList(),
        )
        assertTrue(actions.isEmpty())
    }

    @Test
    fun noSeMueveUnNodoALaDireccionQueYaOcupaOtroRouter() {
        val actions = FleetSyncRules.reconcile(
            devices = listOf(
                device("d1", "192.168.1.90", node = "attic"),
                device("d2", "192.168.1.91", node = "garage"),
            ),
            nodes = listOf(node("attic", "192.168.1.91"), node("garage", "192.168.1.92")),
        )
        assertEquals(listOf(FleetSyncRules.Action.Move("d2", "garage")), actions)
    }

    @Test
    fun unNodoSinDireccionLegibleNoMueveNada() {
        val actions = FleetSyncRules.reconcile(
            devices = listOf(device("d1", "192.168.1.90", node = "attic")),
            nodes = listOf(node("attic", "")),
        )
        assertTrue(actions.isEmpty())
    }

    @Test
    fun dosNodosEnElMismoHostNoAdoptanElMismoRouterDosVeces() {
        val actions = FleetSyncRules.reconcile(
            devices = listOf(device("d1", "192.168.1.1")),
            nodes = listOf(node("casa", "192.168.1.1"), node("copia", "192.168.1.1")),
        )
        assertEquals(listOf(FleetSyncRules.Action.Adopt("d1", "casa")), actions)
    }

    @Test
    fun unNodoSinIdNoReclamaNingunRouter() {
        val actions = FleetSyncRules.reconcile(
            devices = listOf(device("d1", "192.168.1.1")),
            nodes = listOf(node("", "192.168.1.1")),
        )
        assertTrue(actions.isEmpty())
    }

    @Test
    fun seMueveYSeAdoptaEnLaMismaLectura() {
        val actions = FleetSyncRules.reconcile(
            devices = listOf(
                device("d1", "192.168.1.90", node = "attic"),
                device("d2", "192.168.1.1"),
            ),
            nodes = listOf(node("attic", "192.168.1.95"), node("casa", "192.168.1.1")),
        )
        assertEquals(
            listOf(
                FleetSyncRules.Action.Move("d1", "attic"),
                FleetSyncRules.Action.Adopt("d2", "casa"),
            ),
            actions,
        )
    }

    @Test
    fun unRouterAnadidoAManoQueAdoptoElNodoNoSeMueveNunca() {
        // El usuario lo anadio a mano y luego la flota le puso su id: la
        // direccion la eligio el usuario y la flota no la cambia.
        val actions = FleetSyncRules.reconcile(
            devices = listOf(device("manual", "192.168.1.90", node = "attic", fromFleet = false)),
            nodes = listOf(node("attic", "203.0.113.7")),
        )
        assertTrue(actions.isEmpty())
    }

    @Test
    fun unMovimientoNuncaBajaDeHttpsAHttp() {
        val actions = FleetSyncRules.reconcile(
            devices = listOf(device("d1", "192.168.1.90", node = "attic", https = true)),
            nodes = listOf(node("attic", "192.168.1.91", https = false)),
        )
        assertTrue(actions.isEmpty())
    }

    @Test
    fun unMovimientoDeHttpsAHttpsSiSeHace() {
        val actions = FleetSyncRules.reconcile(
            devices = listOf(device("d1", "192.168.1.90", node = "attic", https = true)),
            nodes = listOf(node("attic", "192.168.1.91", https = true)),
        )
        assertEquals(listOf(FleetSyncRules.Action.Move("d1", "attic")), actions)
    }
}
