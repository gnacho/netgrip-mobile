package dev.gnacho.netgrip.domain.fleet

/**
 * Como se casa la flota del gateway con los routers ya guardados. Hasta ahora
 * la identidad de un dispositivo importado era su direccion, asi que un nodo
 * que cambiaba de IP entraba otra vez como router nuevo y el viejo se quedaba
 * para siempre apuntando a una direccion muerta. El gateway si tiene una
 * identidad estable por nodo: se guarda y se casa por ella.
 *
 * Aqui no se borra nada. Un router retirado de la flota puede seguir siendo
 * util (el usuario quiza se conecta a el a mano), asi que se marca y lo borra
 * quien quiera borrarlo.
 */
object FleetSyncRules {

    /**
     * Un nodo tal y como lo cuenta el gateway, ya resuelto a host. [https]
     * dice si la direccion que da el gateway va cifrada.
     */
    data class Node(val id: String, val host: String, val https: Boolean = false)

    /**
     * Un router guardado. [fleetNodeId] vacio = aun no se sabe de que nodo es.
     * [fromFleet] = lo dio de alta la importacion de la flota, no el usuario.
     */
    data class Device(
        val id: String,
        val host: String,
        val fleetNodeId: String,
        val fromFleet: Boolean = false,
        val https: Boolean = false,
    )

    sealed interface Action {
        val deviceId: String

        /**
         * El router ya estaba guardado y resulta ser este nodo: se le pone la
         * identidad para poder seguirlo cuando cambie de direccion. Cubre los
         * dispositivos de antes de este campo y los anadidos a mano que luego
         * aparecen en la flota.
         */
        data class Adopt(override val deviceId: String, val nodeId: String) : Action

        /**
         * Ese nodo esta ahora en otra direccion: se mueve el que ya existe.
         * Solo para routers que creo la propia flota.
         */
        data class Move(override val deviceId: String, val nodeId: String) : Action

        /** Ese router ya no esta en la flota del gateway. Solo se avisa. */
        data class Gone(override val deviceId: String) : Action
    }

    /**
     * Decide que hacer con los routers guardados a la vista de la flota que
     * acaba de contestar el gateway.
     *
     * Reglas que importan:
     * - Una flota vacia no acusa a nadie. Un panel sin flota configurada y una
     *   flota que se acaba de vaciar se leen igual, y marcar de golpe todos
     *   los routers de la red seria ruido con una sola causa posible.
     * - Si la direccion nueva de un nodo ya la ocupa otro router guardado, no
     *   se mueve: dejar dos dispositivos en el mismo host es peor que dejar
     *   uno desfasado, y eso lo tiene que mirar una persona.
     * - Un router sin identidad de nodo y que la flota no menciona no se toca
     *   nunca: es un alta a mano y no es asunto de esta sincronizacion.
     * - Solo se mueve un router que dio de alta la propia flota
     *   ([Device.fromFleet]). Uno anadido a mano puede adoptar el id del nodo
     *   que comparte su direccion, pero su direccion la eligio el usuario: si
     *   la flota la cambiara, la sesion de ese router (su token o su cookie,
     *   indexados por id) acabaria en el host que diga el gateway.
     * - Nunca se baja de HTTPS a HTTP: la sesion de un router cifrado no se
     *   manda en claro porque el gateway lo diga.
     */
    fun reconcile(devices: List<Device>, nodes: List<Node>): List<Action> {
        if (nodes.isEmpty()) return emptyList()
        val byNodeId = nodes.filter { it.id.isNotBlank() }.associateBy { it.id }
        val claimed = devices.mapNotNull { it.fleetNodeId.takeIf(String::isNotBlank) }.toSet()
        val actions = mutableListOf<Action>()

        devices.forEach { device ->
            val nodeId = device.fleetNodeId
            if (nodeId.isBlank()) return@forEach
            val node = byNodeId[nodeId]
            if (node == null) {
                actions += Action.Gone(device.id)
                return@forEach
            }
            if (node.host.isBlank() || node.host == device.host) return@forEach
            if (!device.fromFleet) return@forEach
            if (device.https && !node.https) return@forEach
            val occupied = devices.any { it.id != device.id && it.host == node.host }
            if (occupied) return@forEach
            actions += Action.Move(device.id, nodeId)
        }

        // Lo que la flota dice y nadie reclama todavia: si hay un router
        // guardado en esa misma direccion, es el mismo aparato.
        val taken = mutableSetOf<String>()
        nodes.forEach { node ->
            if (node.id.isBlank() || node.id in claimed || node.host.isBlank()) return@forEach
            val device = devices.firstOrNull {
                it.fleetNodeId.isBlank() && it.host == node.host && it.id !in taken
            } ?: return@forEach
            taken += device.id
            actions += Action.Adopt(device.id, node.id)
        }
        return actions
    }
}
