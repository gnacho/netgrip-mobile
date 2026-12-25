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
    /**
     * El maestro de la flota, null si nadie la gestiona o si el panel es
     * anterior al maestro elegible (netgrip#1495).
     */
    val manager: FleetRefDto? = null,
    /** Este mismo router. Solo lo manda un panel con maestro elegible. */
    val self: FleetRefDto? = null,
    /** Maestro antiguo: la flota paso a este otro router y aqui solo se lee. */
    @SerialName("superseded_by") val supersededBy: FleetRefDto? = null,
) {
    /** El panel sabe elegir y traspasar el maestro (claim y handover). */
    val supportsManager: Boolean
        get() = self != null
}

/** Un router de la flota por su id, nombre y direccion host:puerto. */
@Serializable
data class FleetRefDto(
    val id: String = "",
    val name: String = "",
    val address: String = "",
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
    /** True en el nodo que gestiona la flota (lista de un miembro). */
    val manager: Boolean = false,
    /** El maestro no guarda la contrasena de este nodo: lee, pero no gestiona. */
    @SerialName("needs_password") val needsPassword: Boolean = false,
)

/** POST /api/fleet/check. */
@Serializable
data class FleetIdRequest(val id: String)

/**
 * POST /api/fleet: alta de un nodo sin comprobar nada. La contrasena no va
 * aqui: se manda despues a /api/fleet/address, que si entra en el router.
 */
@Serializable
data class FleetAddRequest(
    val id: String,
    val name: String,
    val address: String,
)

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
    /**
     * Pide al maestro que sustituya en cada nodo el token con este mismo
     * nombre y rol en vez de crear otro con sufijo (netgrip#1516). Solo con
     * el nombre propio de esta instalacion. Un panel anterior lo ignora.
     */
    val replace: Boolean = false,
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

/** POST /api/fleet/claim. Vacio: el maestro que diga la flota, o ninguno. */
@Serializable
data class FleetClaimRequest(
    @SerialName("from_address") val fromAddress: String = "",
)

/** Codigo de un solo uso que el maestro actual tiene que presentar. */
@Serializable
data class FleetClaimDto(
    val code: String = "",
    @SerialName("expires_in") val expiresIn: Int = 0,
    @SerialName("from_address") val fromAddress: String = "",
)

/** POST /api/fleet/claim/confirm. */
@Serializable
data class FleetClaimConfirmRequest(val code: String)

/** POST /api/fleet/handover, en el maestro actual. */
@Serializable
data class FleetHandoverRequest(
    @SerialName("to_address") val toAddress: String,
    @SerialName("to_id") val toId: String = "",
    val code: String,
    @SerialName("self_password") val selfPassword: String = "",
)

@Serializable
data class FleetHandoverDto(
    val status: String = "",
    val manager: FleetRefDto? = null,
    val imported: Int = 0,
)

/**
 * POST /api/fleet/takeover, en el router que toma la gestion cuando el
 * maestro no responde. [confirm] es el nombre (o id) del maestro, escrito.
 */
@Serializable
data class FleetTakeoverRequest(val code: String, val confirm: String)

@Serializable
data class FleetTakeoverDto(
    val status: String = "",
    val manager: FleetRefDto? = null,
    val previous: FleetRefDto? = null,
    /** Miembros que esperan su contrasena para seguir al maestro nuevo. */
    @SerialName("needs_password") val needsPassword: Int = 0,
)

/**
 * POST /api/fleet/address con [password]: el maestro toma un miembro tras
 * un takeover. [password] es la contrasena root del miembro o un token owner.
 */
@Serializable
data class FleetMemberTakeoverRequest(
    val id: String,
    val password: String,
    val address: String = "",
)

/** POST /api/fleet/leave: {"status":"member","managed_by"} o {"status":"detached"}. */
@Serializable
data class FleetLeaveDto(
    val status: String = "",
    @SerialName("managed_by") val managedBy: String = "",
)

@Serializable
class FleetEmptyRequest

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
