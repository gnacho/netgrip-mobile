package dev.gnacho.netgrip.domain.sites

import kotlinx.serialization.Serializable
import dev.gnacho.netgrip.i18n.tr

/**
 * Un router guardado en la app. La cookie de sesion no vive aqui: se guarda
 * cifrada aparte, indexada por [id].
 */
@Serializable
data class SavedDevice(
    val id: String,
    val url: String,
    val name: String = "",
    val model: String = "",
    val role: String = "",
    val lastSeenAt: Long = 0,
    /**
     * Como se llega al router desde fuera de la LAN (DDNS o IP fija). Vacio
     * significa que solo se conoce la direccion local. El token es el mismo:
     * el router lo valida igual por la direccion que sea.
     */
    val externalUrl: String = "",
    /**
     * Permiso del token guardado ("owner" o "viewer"). Vacio en dispositivos
     * de antes de este campo. Un token viewer de flota se renueva solo para
     * poder editar el router desde la app.
     */
    val tokenRole: String = "",
    /**
     * Que nodo de la flota es este router, segun el gateway. Vacio en los
     * routers anadidos a mano y en los guardados antes de este campo. Es la
     * unica identidad estable que hay: la direccion cambia y el nombre lo
     * edita cualquiera.
     */
    val fleetNodeId: String = "",
    /**
     * True solo si el router lo dio de alta la importacion de la flota. Es lo
     * que permite que la flota le cambie la direccion: a un router anadido a
     * mano (o guardado antes de este campo) la flota puede ponerle su id de
     * nodo, pero nunca moverlo ni darle otra direccion externa.
     */
    val fromFleet: Boolean = false,
    /**
     * Hostname del router visto con sesion autenticada (GET /api/board). Antes
     * de mandar la sesion por HTTP en claro se compara con lo que contesta la
     * sonda de NetGrip en esa direccion, para no entregarla a otro equipo que
     * tenga la misma IP en otra red.
     */
    val identity: String = "",
    /**
     * El usuario acepto mandar la sesion por HTTP aunque el router no conteste
     * a la sonda de identidad (por ejemplo con el descubrimiento apagado).
     * Una identidad distinta sigue bloqueando.
     */
    val allowUnverifiedHttp: Boolean = false,
    /**
     * True si [name] es un nombre visible puesto en el router y no su
     * hostname (gnacho/netgrip#1496). Decide si se ofrece volver al hostname.
     */
    val displayNameCustom: Boolean = false,
) {
    /** Nombre legible: el del router o, si aun no se conoce, la URL. */
    val label: String get() = name.ifBlank { url.removePrefix("https://").removePrefix("http://") }
}

/** Una red con todos sus routers. */
@Serializable
data class SavedNetwork(
    val id: String,
    val name: String,
    val devices: List<SavedDevice> = emptyList(),
    /**
     * Como se llega a esta red (LAN, FRP, Tailscale, VPN...). Es una nota
     * libre: no cambia como conecta la app, sirve para no tener que recordarlo.
     */
    val note: String = "",
    /**
     * Id del dispositivo que es el maestro de la flota de esta red, segun el
     * ultimo GET /api/fleet. Vacio si no se sabe o la flota no tiene maestro.
     */
    val fleetManagerId: String = "",
)

/** Estado persistido del selector de red y dispositivo. */
@Serializable
data class SavedSites(
    val networks: List<SavedNetwork> = emptyList(),
    val currentNetworkId: String? = null,
    val currentDeviceId: String? = null,
) {
    val currentNetwork: SavedNetwork?
        get() = networks.firstOrNull { it.id == currentNetworkId } ?: networks.firstOrNull()

    val currentDevice: SavedDevice?
        get() = currentNetwork?.devices?.firstOrNull { it.id == currentDeviceId }
            ?: currentNetwork?.devices?.firstOrNull()

    fun network(id: String?): SavedNetwork? = networks.firstOrNull { it.id == id }

    fun device(id: String?): SavedDevice? =
        networks.asSequence().flatMap { it.devices.asSequence() }.firstOrNull { it.id == id }

    /** Reemplaza una red conservando el orden. */
    fun withNetwork(network: SavedNetwork): SavedSites =
        copy(networks = networks.map { if (it.id == network.id) network else it })

    fun withDevice(networkId: String, device: SavedDevice): SavedSites {
        val target = network(networkId) ?: return this
        val exists = target.devices.any { it.id == device.id }
        val devices = if (exists) {
            target.devices.map { if (it.id == device.id) device else it }
        } else {
            target.devices + device
        }
        return withNetwork(target.copy(devices = devices))
    }

    /** Primer dispositivo de la red que apunta al mismo host. */
    fun deviceAtHost(networkId: String, host: String): SavedDevice? {
        if (host.isBlank()) return null
        return network(networkId)?.devices?.firstOrNull { SiteRules.hostOf(it.url) == host }
    }

    fun withoutDevice(networkId: String, deviceId: String): SavedSites {
        val target = network(networkId) ?: return this
        return withNetwork(
            target.copy(
                devices = target.devices.filterNot { it.id == deviceId },
                fleetManagerId = target.fleetManagerId.takeIf { it != deviceId }.orEmpty(),
            ),
        )
            .let { if (it.currentDeviceId == deviceId) it.copy(currentDeviceId = null) else it }
    }
}

/** Identificadores estables y reglas de alta de redes y dispositivos. */
object SiteRules {

    val DEFAULT_NETWORK_NAME: String
        get() = tr("Mi red")

    /** Id estable de un dispositivo a partir de su URL, para no duplicarlo. */
    fun deviceId(url: String): String = "dev-" + slug(normalizeUrl(url)).ifBlank { "router" }

    /** Id de red a partir del nombre, con sufijo si ya existe. */
    fun networkId(name: String, existing: List<SavedNetwork>): String {
        val base = "net-" + slug(name).ifBlank { "red" }
        if (existing.none { it.id == base }) return base
        var index = 2
        while (existing.any { it.id == "$base-$index" }) index++
        return "$base-$index"
    }

    /** URL sin espacios ni barra final, conservando esquema y puerto. */
    fun normalizeUrl(raw: String): String = raw.trim().trimEnd('/')

    /**
     * Direccion externa escrita a mano. Sin esquema se asume https, que es lo
     * que sirve el panel cuando va cifrado; para una IP fija por HTTP hay que
     * escribir el esquema. Vacio se queda vacio (borra la direccion).
     */
    fun normalizeExternalUrl(raw: String): String {
        val clean = raw.trim().trimEnd('/')
        if (clean.isEmpty()) return ""
        return when {
            clean.startsWith("http://", ignoreCase = true) -> clean
            clean.startsWith("https://", ignoreCase = true) -> clean
            else -> "https://$clean"
        }
    }

    /**
     * Host de una URL, sin esquema, puerto ni ruta. Sirve para reconocer el
     * mismo router aunque un lado lo tenga en http y otro en https.
     */
    /**
     * El nombre escrito confirma que se olvida esa red: sin contar mayusculas
     * ni espacios alrededor. Vacio nunca confirma.
     */
    fun forgetConfirmMatches(typed: String, networkName: String): Boolean {
        val clean = typed.trim().lowercase()
        return clean.isNotEmpty() && clean == networkName.trim().lowercase()
    }

    fun hostOf(raw: String): String = normalizeUrl(raw)
        .removePrefix("https://")
        .removePrefix("http://")
        .substringBefore('/')
        .substringBefore(':')

    /**
     * Direcciones a las que se puede mandar la sesion guardada, local primero
     * y externa de respaldo, sin repetir. La externa se descarta si es HTTP en
     * claro hacia una direccion publica: el panel la construye con http://
     * cuando no tiene HTTPS, y por ahi el token o la cookie cruzarian Internet
     * a la vista. La local en HTTP se conserva (no sale de la LAN).
     */
    fun candidateUrls(device: SavedDevice): List<String> {
        val urls = mutableListOf<String>()
        val local = normalizeUrl(device.url)
        if (local.isNotEmpty()) urls += local
        val external = normalizeUrl(device.externalUrl)
        if (external.isNotEmpty() && external !in urls && !TransportRules.isCleartextToRemote(external)) {
            urls += external
        }
        return urls
    }

    /** La direccion externa guardada, si se descarta por ser HTTP publico. */
    fun cleartextExternalUrl(device: SavedDevice): String? =
        normalizeUrl(device.externalUrl).takeIf { it.isNotEmpty() && TransportRules.isCleartextToRemote(it) }

    /**
     * URL de un nodo del fleet. El panel web antepone http:// cuando falta el
     * esquema y deja el puerto tal cual, asi que se copia esa regla.
     */
    fun urlFromFleetAddress(address: String): String {
        val clean = address.trim()
        if (clean.isEmpty()) return ""
        return if (clean.startsWith("http://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true)) {
            normalizeUrl(clean)
        } else {
            normalizeUrl("http://$clean")
        }
    }

    private fun slug(value: String): String = value
        .lowercase()
        .replace(Regex("[^a-z0-9]+"), "-")
        .trim('-')
        .take(48)
}
