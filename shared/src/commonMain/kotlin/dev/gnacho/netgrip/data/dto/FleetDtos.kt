package dev.gnacho.netgrip.data.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * GET /api/fleet: routers que el panel conoce para gestionarlos juntos.
 *
 * [canManage] dice si este router puede cambiar la flota y actuar sobre los
 * nodos (solo el gateway). Un panel antiguo no lo manda: entonces se asume
 * que si, como hace el panel web. [managedBy] es el id del gateway que
 * empujo la lista, vacio si este router no la recibio de otro.
 */
@Serializable
data class FleetDto(
    val nodes: List<FleetNodeDto> = emptyList(),
    @SerialName("can_manage") val canManage: Boolean = true,
    @SerialName("managed_by") val managedBy: String = "",
)

/**
 * Un router del fleet. `GET /api/fleet` devuelve el ultimo estado conocido
 * (el que dejo el ultimo check) y `POST /api/fleet/check` devuelve uno fresco,
 * con la misma forma. Todo viene del panel: la app no sondea al router desde
 * el telefono, porque no tiene su contrasena.
 */
@Serializable
data class FleetNodeDto(
    val id: String = "",
    val name: String = "",
    val address: String = "",
    val reachable: Boolean = false,
    @SerialName("current_version") val currentVersion: String = "",
    @SerialName("latest_version") val latestVersion: String = "",
    @SerialName("update_available") val updateAvailable: Boolean = false,
    val error: String? = null,
)

/** POST /api/fleet/check. */
@Serializable
data class FleetIdRequest(val id: String)

/**
 * POST /api/fleet/pair: el gateway entra en cada nodo con la contrasena que ya
 * guarda y le pide un token para este movil. Asi los routers de la flota no
 * piden contrasena al abrirlos desde la app.
 */
@Serializable
data class FleetPairRequest(
    val ids: List<String> = emptyList(),
    val name: String = "",
    val role: String = "",
)

@Serializable
data class FleetPairResponse(
    val nodes: List<FleetPairNodeDto> = emptyList(),
)

@Serializable
data class FleetPairNodeDto(
    val id: String = "",
    val name: String = "",
    val address: String = "",
    /** Direccion que uso el gateway para entrar en el nodo. */
    val url: String = "",
    @SerialName("external_url") val externalUrl: String = "",
    /** netgrip://pair?... con el token dentro. Es un secreto, no se registra. */
    val link: String = "",
    val error: String = "",
)

/** GET /api/fleet/discovered: routers que se anuncian en la LAN y aun no estan. */
@Serializable
data class FleetPeersDto(
    val peers: List<DiscoveredPeerDto> = emptyList(),
)

@Serializable
data class DiscoveredPeerDto(
    val id: String = "",
    val name: String = "",
    val version: String = "",
    val address: String = "",
    val port: Int = 0,
    /** RFC3339 del ultimo anuncio. */
    @SerialName("seen_at") val seenAt: String = "",
)

/**
 * POST /api/fleet/adopt. El panel comprueba que puede entrar en el peer antes
 * de guardarlo, asi que la contrasena es la de administracion de ESE router.
 */
@Serializable
data class FleetAdoptRequest(
    val id: String,
    val name: String,
    val address: String,
    val password: String,
)

/**
 * GET y POST /api/fleet/discovery-config. Sin valor por defecto: al apagar el
 * descubrimiento hay que enviar `enabled: false` explícito, no omitirlo.
 */
@Serializable
data class FleetDiscoveryConfigDto(
    val enabled: Boolean,
)

/** Respuestas de estado simples: {"status":"updating"} o {"status":"adopted"}. */
@Serializable
data class FleetStatusResponse(
    val status: String = "",
)

/** POST /api/fleet/reboot: una fila por nodo, con lo que respondio cada uno. */
@Serializable
data class FleetRebootRequest(
    // Sin valores por defecto: kotlinx omite los defaults y el router
    // interpretaria "all" ausente como false (#961).
    val all: Boolean,
    val ids: List<String>,
)

@Serializable
data class FleetActionRowDto(
    val id: String = "",
    val name: String = "",
    /** applied | rolled_back | unconfirmed | failed | skipped */
    val state: String = "",
    val error: String? = null,
)

@Serializable
data class FleetActionRowsDto(
    val results: List<FleetActionRowDto> = emptyList(),
)

/**
 * GET /api/fleet/wifi-drift: el panel lee el WiFi principal de cada miembro y
 * compara SSID, cifrado y el hash de la clave. Los veredictos los calcula el
 * router; la app no vuelve a juzgar, solo los cuenta.
 */
@Serializable
data class FleetWifiDriftDto(
    val equal: Boolean = false,
    @SerialName("ssid_mismatch") val ssidMismatch: Boolean = false,
    @SerialName("key_mismatch") val keyMismatch: Boolean = false,
    /** Hubo hashes de todos: sin esto, comparar claves no dice nada. */
    @SerialName("keys_compared") val keysCompared: Boolean = false,
    val unreachable: Int = 0,
    val members: List<FleetWifiMemberDto> = emptyList(),
)

@Serializable
data class FleetWifiMemberDto(
    val id: String = "",
    val name: String = "",
    val local: Boolean = false,
    val reachable: Boolean = false,
    val error: String = "",
    val ssids: List<String> = emptyList(),
)
