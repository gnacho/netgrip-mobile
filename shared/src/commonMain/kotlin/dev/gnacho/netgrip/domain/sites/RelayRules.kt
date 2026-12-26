package dev.gnacho.netgrip.domain.sites

/**
 * Cuando se puede llegar a un router a traves del maestro de su flota
 * (#144, gnacho/netgrip#1557): un punto de acceso no tiene direccion publica,
 * pero el maestro de la red si, y reenvia a los nodos de su flota.
 */
object RelayRules {

    private val SAFE_NODE_ID = Regex("^[A-Za-z0-9._-]{1,64}$")

    /**
     * La base del puente para [device], o null si no lo hay: el router no es
     * de una flota, es el propio maestro, o el maestro no tiene una direccion
     * externa por HTTPS. Va despues de la local y la externa del router, asi
     * que con una VPN se sigue entrando directo.
     */
    fun relayUrl(network: SavedNetwork, device: SavedDevice): String? {
        val managerId = network.fleetManagerId
        if (managerId.isBlank() || device.id == managerId) return null
        if (!SAFE_NODE_ID.matches(device.fleetNodeId)) return null
        val manager = network.devices.firstOrNull { it.id == managerId } ?: return null
        val external = SiteRules.normalizeUrl(manager.externalUrl)
        if (!external.startsWith("https://", ignoreCase = true)) return null
        return "$external/api/fleet/relay/${device.fleetNodeId}"
    }
}
