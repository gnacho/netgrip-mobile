package dev.gnacho.netgrip.domain.clients

import dev.gnacho.netgrip.data.dto.ClientDto
import dev.gnacho.netgrip.i18n.tr

/** Etiquetas legibles de un cliente para la lista y el detalle. */
object ClientLabels {

    fun type(type: String): String = when (type) {
        "wifi24" -> tr("WiFi 2,4 GHz")
        "wifi5" -> tr("WiFi 5 GHz")
        "cable" -> tr("Cable")
        else -> if (type.isBlank()) tr("Desconocido") else type
    }

    /** Avisos activos del cliente, en orden de importancia. */
    fun flags(client: ClientDto): List<String> = buildList {
        if (client.self) add(tr("Este dispositivo"))
        if (client.blocked) add(tr("Bloqueado"))
        if (client.parentalBlocked) add(tr("Bloqueo parental"))
        if (client.quotaExceeded) add(tr("Cuota agotada"))
        if (client.quotaThrottled) add(tr("Cuota limitada"))
        if (client.reserved) add(tr("IP reservada"))
        if (client.quotaLimit > 0 && !client.quotaExceeded) add(tr("Con cuota"))
    }

    /** Texto del origen de la concesión DHCP, o null si no hay dato. */
    fun leaseSource(client: ClientDto): String? = when (client.leaseSource) {
        "local" -> tr("Concesión local")
        "gateway" -> tr("Concesión del gateway")
        else -> client.leaseSource?.takeIf { it.isNotBlank() }
    }

    /** Texto del origen de la IP, o null si no hay dato. */
    fun ipSource(client: ClientDto): String? = when (client.ipSource) {
        "arp" -> tr("Vista en ARP")
        "reservation" -> tr("Reserva DHCP")
        else -> client.ipSource?.takeIf { it.isNotBlank() }
    }
}
