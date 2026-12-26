package dev.gnacho.netgrip.domain.sites

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RelayRulesTest {

    private val manager = SavedDevice(id = "rt1", url = "https://192.168.1.1", externalUrl = "https://rt1.example.org:8443/")
    private val ap = SavedDevice(id = "ap", url = "https://192.168.1.4", fleetNodeId = "ap-1")
    private val network = SavedNetwork("casa", "Casa", listOf(manager, ap), fleetManagerId = "rt1")

    @Test
    fun unNodoDeLaFlotaVaPorLaDireccionExternaDelMaestro() {
        assertEquals("https://rt1.example.org:8443/api/fleet/relay/ap-1", RelayRules.relayUrl(network, ap))
    }

    @Test
    fun sinPuenteCuandoNoHayFlotaMaestroExternoNiIdSegura() {
        // El propio maestro.
        assertNull(RelayRules.relayUrl(network, manager))
        // Red sin maestro.
        assertNull(RelayRules.relayUrl(network.copy(fleetManagerId = ""), ap))
        // Anadido a mano: sin id de nodo.
        assertNull(RelayRules.relayUrl(network, ap.copy(fleetNodeId = "")))
        // Una id que se saldria de la ruta.
        assertNull(RelayRules.relayUrl(network, ap.copy(fleetNodeId = "../tokens")))
        // Maestro sin externa, o en HTTP en claro.
        val bare = network.copy(devices = listOf(manager.copy(externalUrl = ""), ap))
        assertNull(RelayRules.relayUrl(bare, ap))
        val http = network.copy(devices = listOf(manager.copy(externalUrl = "http://1.2.3.4:8080"), ap))
        assertNull(RelayRules.relayUrl(http, ap))
        // El maestro ya no esta en la red.
        assertNull(RelayRules.relayUrl(network.copy(devices = listOf(ap)), ap))
    }
}
