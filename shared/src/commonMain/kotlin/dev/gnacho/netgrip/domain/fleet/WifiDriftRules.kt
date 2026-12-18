package dev.gnacho.netgrip.domain.fleet

import dev.gnacho.netgrip.data.dto.FleetWifiDriftDto
import dev.gnacho.netgrip.data.dto.FleetWifiMemberDto

/**
 * Que decir de /api/fleet/wifi-drift. El router ya compara SSID, cifrado y el
 * hash de la clave de cada nodo: aqui solo se elige que veredicto contar
 * primero y cuando callarse, porque un "todo igual" calculado sin la mitad de
 * los nodos no es un "todo igual".
 */
object WifiDriftRules {

    enum class Verdict {
        /** Mismos SSID, mismo cifrado y mismas claves en todos los nodos. */
        EQUAL,

        /** Un nodo sirve redes distintas: el roaming no funciona asi. */
        SSID_MISMATCH,

        /** Mismos SSID, pero una clave distinta en algun nodo. */
        KEY_MISMATCH,

        /** Lo comparado coincide, pero falta algun nodo por contestar. */
        INCOMPLETE,
    }

    /**
     * Con menos de dos nodos no hay nada que comparar y la tarjeta no se
     * dibuja. Tampoco si el panel no respondio al endpoint.
     */
    fun showsCard(drift: FleetWifiDriftDto?): Boolean = (drift?.members?.size ?: 0) >= 2

    /**
     * El veredicto, del problema mas grave al mas leve. Un SSID distinto tapa
     * cualquier otra cosa: hasta que no sea la misma red, comparar claves no
     * lleva a ningun sitio.
     */
    fun verdict(drift: FleetWifiDriftDto?): Verdict = when {
        drift == null -> Verdict.INCOMPLETE
        drift.ssidMismatch -> Verdict.SSID_MISMATCH
        drift.keyMismatch -> Verdict.KEY_MISMATCH
        drift.unreachable > 0 -> Verdict.INCOMPLETE
        drift.equal -> Verdict.EQUAL
        // Ni igualdad ni diferencia: el router no se moja, la app tampoco.
        else -> Verdict.INCOMPLETE
    }

    /**
     * Las claves no se compararon: sin el hash de todos los nodos, que las
     * firmas difieran no prueba nada sobre las contrasenas.
     */
    fun keysUnknown(drift: FleetWifiDriftDto?): Boolean =
        drift != null && !drift.keysCompared

    /** Los nodos, con los que no contestaron al final. */
    fun members(drift: FleetWifiDriftDto?): List<FleetWifiMemberDto> =
        drift?.members.orEmpty().sortedBy { !it.reachable }

    /** Las redes que sirve un nodo, o nada si no se pudo leer. */
    fun ssids(member: FleetWifiMemberDto): List<String> =
        if (member.reachable) member.ssids.filter { it.isNotBlank() } else emptyList()
}
