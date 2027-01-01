package dev.gnacho.netgrip.domain.fleet

import dev.gnacho.netgrip.core.network.CertificatePin
import dev.gnacho.netgrip.core.network.routerHost
import dev.gnacho.netgrip.data.dto.FleetPairNodeDto
import dev.gnacho.netgrip.domain.sites.PairTarget

/**
 * Que hacer con lo que contesta POST /api/fleet/pair. El gateway responde 200
 * aunque algun nodo falle, con un error por nodo: sin ese campo la app no
 * distingue "no lo he pedido" de "lo pedi y no se pudo", y acaba pidiendo lo
 * mismo cada minuto mientras el gateway marca un login de 10 s contra un
 * router que no va a contestar.
 */
object FleetPairRules {

    /** Cuanto se espera antes de volver a intentar un nodo que fallo. */
    const val RETRY_AFTER_SECONDS: Long = 15 * 60

    /**
     * Por que no se pudo emparejar. El gateway manda una frase en ingles; se
     * clasifica aqui para contarlo en el idioma de la app, y lo que no encaja
     * se cuenta tal cual en vez de inventarse una causa.
     */
    enum class Failure {
        /** El gateway no guarda la contrasena de ese router. */
        NO_PASSWORD,

        /** No se pudo ni llegar al router. */
        UNREACHABLE,

        /** Se llego, pero el router rechazo el emparejamiento. */
        REJECTED,

        /** El router ya tiene nueve tokens con ese nombre. */
        NAME_TAKEN,

        /** El gateway ya no tiene ese nodo en su flota. */
        NOT_IN_FLEET,

        /** El movil entro como solo lectura y no puede pedir tokens. */
        NO_PERMISSION,

        /** La peticion llego por la puerta remota: solo vale desde casa (#149). */
        HOME_ONLY,

        /** El panel es anterior al emparejamiento de flota. */
        UNSUPPORTED,

        /** Algo que esta version no sabe nombrar. */
        UNKNOWN,
    }

    /**
     * Por que un router va a pedir contrasena. El detalle es la frase cruda
     * del gateway y solo se enseña cuando el tipo es UNKNOWN: ahi vale mas el
     * texto original que una etiqueta vaga.
     */
    data class Issue(val kind: Failure, val detail: String = "")

    /** El nodo trajo token: no hay nada que contar. */
    fun paired(node: FleetPairNodeDto): Boolean = node.link.isNotBlank()

    /** El nodo vino con error del gateway. */
    fun failed(node: FleetPairNodeDto): Boolean = !paired(node) && node.error.isNotBlank()

    /**
     * Clasifica el error del gateway. Va por frases porque es lo que hay: el
     * panel no manda codigos. Lo que no se reconoce queda en UNKNOWN y se
     * enseña con el texto original, que es mas util que una etiqueta vaga.
     */
    fun classify(error: String): Failure {
        val text = error.lowercase()
        return when {
            text.isBlank() -> Failure.UNKNOWN
            text.contains("no fleet password") -> Failure.NO_PASSWORD
            text.contains("node not found") -> Failure.NOT_IN_FLEET
            text.contains("already in use") -> Failure.NAME_TAKEN
            text.contains("http 401") || text.contains("http 403") -> Failure.REJECTED
            text.contains("invalid pair response") -> Failure.REJECTED
            text.contains("answered http") -> Failure.REJECTED
            UNREACHABLE_HINTS.any { text.contains(it) } -> Failure.UNREACHABLE
            else -> Failure.UNKNOWN
        }
    }

    /**
     * Los ids que toca pedir ahora: los que no tienen token y no fallaron hace
     * poco. Un fallo no se reintenta en el siguiente tic porque el minuto no
     * arregla nada de lo que falla aqui: una contrasena que el gateway no
     * guarda sigue sin estar un minuto despues.
     */
    fun idsToPair(
        candidates: List<String>,
        failedAt: Map<String, Long>,
        now: Long,
        retryAfterSeconds: Long = RETRY_AFTER_SECONDS,
    ): List<String> = candidates.filter { id ->
        val last = failedAt[id] ?: return@filter true
        now - last >= retryAfterSeconds
    }

    /**
     * El registro de fallos tras una respuesta: se apunta lo que fallo y se
     * borra lo que ya funciono, para que un router arreglado deje de contarse
     * como roto.
     */
    fun updateFailures(
        previous: Map<String, Long>,
        nodes: List<FleetPairNodeDto>,
        now: Long,
    ): Map<String, Long> {
        val next = previous.toMutableMap()
        nodes.forEach { node ->
            if (node.id.isBlank()) return@forEach
            when {
                paired(node) -> next.remove(node.id)
                failed(node) -> next[node.id] = now
            }
        }
        return next
    }

    /**
     * Cuando falla la peticion entera, no un nodo: [homeOnly] es el router
     * rechazandola por llegar desde fuera de casa, 403 el movil entrando
     * como solo lectura, 404 un panel anterior a este endpoint, y cualquier
     * otra cosa se trata como que no se pudo llegar. Afecta a todos los nodos
     * que se pidieron en esa tanda.
     */
    fun requestFailure(status: Int?, reachable: Boolean, homeOnly: Boolean = false): Failure = when {
        homeOnly -> Failure.HOME_ONLY
        status == 403 -> Failure.NO_PERMISSION
        status == 404 -> Failure.UNSUPPORTED
        !reachable -> Failure.UNREACHABLE
        else -> Failure.UNKNOWN
    }

    /** El aviso de un nodo que vino con error, ya clasificado. */
    fun issueOf(node: FleetPairNodeDto): Issue? =
        if (failed(node)) Issue(classify(node.error), node.error.trim()) else null

    private val UNREACHABLE_HINTS = listOf(
        "connection refused",
        "no such host",
        "timeout",
        "deadline exceeded",
        "network is unreachable",
        "no route to host",
        "i/o timeout",
        "eof",
    )

    /**
     * La huella que trae el enlace de un nodo (`f`, gnacho/netgrip#1532),
     * lista para fijarla en el host al que la app se va a conectar. Solo si
     * ese host es el del enlace y va por https: la direccion externa puede
     * servir otro certificado, y por http no hay nada que fijar. El enlace
     * llega del maestro por una sesion en la que ya se confia, asi que vale
     * lo mismo que escanear el QR de ese nodo (#140).
     */
    fun linkPin(connectUrl: String, target: PairTarget?): CertificatePin? {
        val fingerprint = target?.fingerprint?.takeIf { it.isNotBlank() } ?: return null
        if (!connectUrl.startsWith("https://")) return null
        val host = routerHost(connectUrl) ?: return null
        if (host != routerHost(target.url)) return null
        return CertificatePin(host, fingerprint)
    }
}
