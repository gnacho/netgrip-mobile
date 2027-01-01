package dev.gnacho.netgrip.domain.fleet

import dev.gnacho.netgrip.core.network.ApiResult
import dev.gnacho.netgrip.data.dto.FleetDto
import dev.gnacho.netgrip.data.dto.FleetRefDto
import dev.gnacho.netgrip.domain.errors.ServerErrorText
import dev.gnacho.netgrip.i18n.tr

/**
 * Quien gestiona la flota y como contar lo que falla al elegirlo o
 * traspasarlo (netgrip#1495). Un panel anterior no manda `manager` ni `self`:
 * ahi se deduce como antes, el que puede gestionar es el maestro.
 */
object FleetManagerRules {

    sealed interface Manager {
        /** El panel no dice nada que permita saberlo. */
        data object Unknown : Manager

        /** La flota no tiene maestro: cualquiera de sus routers puede serlo. */
        data object None : Manager

        /** El router que ha contestado es el maestro. */
        data object Self : Manager

        /** Otro router es el maestro. [address] es host:puerto, puede ir vacio. */
        data class Other(val id: String, val name: String, val address: String) : Manager
    }

    /** Como se nombra un router en los avisos: nombre, direccion o id. */
    fun label(ref: FleetRefDto): String =
        ref.name.trim().ifBlank { ref.address.trim().ifBlank { ref.id.trim() } }

    fun managerOf(fleet: FleetDto): Manager {
        val self = fleet.self
        fleet.supersededBy?.takeIf { it.id.isNotBlank() }?.let { next ->
            return Manager.Other(next.id.trim(), next.name.trim(), next.address.trim())
        }
        fleet.manager?.let { manager ->
            if (fleet.canManage || (self != null && manager.id == self.id)) return Manager.Self
            return Manager.Other(manager.id.trim(), manager.name.trim(), manager.address.trim())
        }
        if (fleet.canManage) return Manager.Self
        val id = fleet.managedBy.trim()
        if (id.isBlank()) return if (fleet.supportsManager) Manager.None else Manager.Unknown
        val node = fleet.nodes.firstOrNull { it.id == id }
        return Manager.Other(id, node?.name.orEmpty(), node?.address.orEmpty())
    }

    /**
     * Lo que se cuenta tras un fallo. [retry] dice que el mismo codigo sigue
     * valiendo (el maestro viejo no pudo guardar); si no, hay que empezar de
     * nuevo desde el primer paso.
     */
    data class Failure(val message: String, val retry: Boolean = false)

    /** POST /api/fleet/claim en el router que va a ser el maestro. Null: cancelado. */
    fun claimFailure(result: ApiResult<*>, target: String): Failure? = when (result) {
        is ApiResult.Ok -> null
        ApiResult.Cancelled -> null
        is ApiResult.HttpError -> homeOnly(result, target) ?: claimProblem(result.problem, target) ?: when (result.code) {
            409 -> Failure(tr("{0} ya es el maestro de la flota.", target))
            403 -> Failure(tr("{0} no acepta la petición: hace falta el permiso de propietario en ese router.", target))
            404 -> Failure(tr("{0} no tiene una versión que permita elegir el maestro. Actualiza su panel.", target))
            else -> Failure(generic(result, target))
        }
        else -> Failure(common(result, target))
    }

    /** POST /api/fleet/claim/confirm (flota sin maestro). Null: cancelado. */
    fun confirmFailure(result: ApiResult<*>, target: String): Failure? = when (result) {
        is ApiResult.Ok -> null
        ApiResult.Cancelled -> null
        is ApiResult.HttpError -> homeOnly(result, target) ?: claimProblem(result.problem, target) ?: when (result.code) {
            403 -> Failure(tr("El código no vale o ha caducado. Vuelve a empezar."))
            409 -> Failure(tr("La flota ya tiene maestro: usa Cambiar maestro."))
            404 -> Failure(tr("{0} no tiene una versión que permita elegir el maestro. Actualiza su panel.", target))
            else -> Failure(generic(result, target))
        }
        is ApiResult.RateLimited -> Failure(wait(result.retryAfterSeconds), retry = true)
        else -> Failure(common(result, target))
    }

    /**
     * POST /api/fleet/handover en el maestro actual [from] hacia [to]. Null:
     * cancelado. Los 502/500 traen `problem`, que dice de que lado fallo.
     */
    fun handoverFailure(result: ApiResult<*>, from: String, to: String): Failure? = when (result) {
        is ApiResult.Ok -> null
        ApiResult.Cancelled -> null
        is ApiResult.HttpError -> homeOnly(result, from) ?: when (result.problem) {
            PROBLEM_UNREACHABLE -> Failure(tr("{0} no ha podido hablar con {1}. Comprueba que {1} está encendido y que {0} llega a él.", from, to))
            PROBLEM_CODE_REJECTED -> Failure(tr("{0} ha rechazado el código: ha caducado o ya se usó. Vuelve a empezar.", to))
            PROBLEM_THROTTLED -> Failure(tr("{0} limita los intentos. Espera unos minutos y vuelve a empezar.", to))
            PROBLEM_PEER_ERROR -> Failure(
                result.peerStatus?.let { tr("{0} ha contestado con un error (HTTP {1}).", to, it) }
                    ?: tr("{0} ha contestado con un error.", to),
            )
            PROBLEM_LOCAL_SAVE -> Failure(tr("{0} no pudo guardar el cambio. Reintenta: el mismo código sigue valiendo.", from), retry = true)
            else -> when (result.code) {
                400 -> if (result.message.orEmpty().contains("self_password")) {
                    Failure(tr("La contraseña de {0} no es correcta.", from), retry = true)
                } else {
                    Failure(tr("{0} ha rechazado el cambio: {1}", from, result.message ?: tr("datos incompletos")))
                }
                403 -> Failure(tr("{0} ya no es el maestro, o falta el permiso de propietario en él.", from))
                404 -> Failure(tr("{0} no tiene una versión que permita traspasar el maestro. Actualiza su panel.", from))
                409 -> Failure(tr("{0} ya tiene otro traspaso en curso. Espera a que termine.", from))
                502 -> Failure(tr("{0} no pudo comprobar su contraseña. Reintenta.", from), retry = true)
                else -> Failure(generic(result, from))
            }
        }
        is ApiResult.RateLimited -> Failure(wait(result.retryAfterSeconds), retry = true)
        else -> Failure(common(result, from))
    }

    /**
     * El nombre escrito confirma el maestro viejo: nombre o id, sin contar
     * mayusculas ni espacios alrededor (lo mismo que compara el router).
     */
    fun confirmMatches(typed: String, manager: FleetRefDto): Boolean {
        val clean = typed.trim().lowercase()
        if (clean.isEmpty()) return false
        return clean == manager.name.trim().lowercase() || clean == manager.id.trim().lowercase()
    }

    /** POST /api/fleet/takeover en el router nuevo. Null: cancelado. */
    fun takeoverFailure(result: ApiResult<*>, target: String, manager: String): Failure? = when (result) {
        is ApiResult.Ok -> null
        ApiResult.Cancelled -> null
        is ApiResult.HttpError -> homeOnly(result, target) ?: claimProblem(result.problem, target, manager) ?: when (result.code) {
            400 -> Failure(tr("El nombre escrito no coincide con {0}.", manager), retry = true)
            403 -> Failure(tr("El código no vale o ha caducado. Vuelve a empezar."))
            404 -> Failure(tr("{0} no tiene una versión que permita tomar la gestión. Actualiza su panel.", target))
            // Paneles anteriores a gnacho/netgrip#1525: sin `problem`, solo
            // queda leer la frase en ingles.
            409 -> {
                val text = result.message.orEmpty().lowercase()
                when {
                    "already" in text -> Failure(tr("{0} ya es el maestro de la flota.", target))
                    "claim" in text || "no manager" in text || "nobody" in text ->
                        Failure(tr("La flota no tiene maestro: usa Hacer maestro."))
                    else -> Failure(tr("{0} responde: no hace falta tomar la gestión, usa Cambiar maestro.", manager))
                }
            }
            else -> Failure(generic(result, target))
        }
        is ApiResult.RateLimited -> Failure(wait(result.retryAfterSeconds), retry = true)
        else -> Failure(common(result, target))
    }

    /** POST /api/fleet/address con password, en el maestro. Null: cancelado. */
    fun memberTakeoverFailure(result: ApiResult<*>, manager: String, member: String): Failure? = when (result) {
        is ApiResult.Ok -> null
        ApiResult.Cancelled -> null
        is ApiResult.HttpError -> homeOnly(result, manager) ?: when {
            result.problem == PROBLEM_WRONG_PASSWORD ->
                Failure(tr("{0} no acepta esa contraseña. Si usaste un permiso guardado, puede que sea de solo lectura.", member), retry = true)
            result.code == 404 -> Failure(tr("{0} ya no está en la flota de {1}.", member, manager))
            result.problem == PROBLEM_UNREACHABLE || result.problem == PROBLEM_TIMEOUT ->
                Failure(tr("{0} no ha podido hablar con {1}. Comprueba que {1} está encendido.", manager, member), retry = true)
            result.code == 403 -> Failure(tr("Falta el permiso de propietario en {0}.", manager))
            result.code == 502 -> Failure(
                result.message?.let { tr("{0} ha contestado con un error: {1}", member, it) } ?: tr("{0} ha contestado con un error.", member),
                retry = true,
            )
            else -> Failure(generic(result, manager), retry = true)
        }
        else -> Failure(common(result, manager), retry = true)
    }

    /** POST /api/fleet/leave en un maestro sustituido. Null: cancelado. */
    fun leaveFailure(result: ApiResult<*>, target: String): Failure? = when (result) {
        is ApiResult.Ok -> null
        ApiResult.Cancelled -> null
        is ApiResult.HttpError -> homeOnly(result, target) ?: claimProblem(result.problem, target) ?: when (result.code) {
            409 -> Failure(tr("{0} gestiona routers todavía: traspasa la flota antes de pasarlo a miembro.", target))
            403 -> Failure(tr("Falta el permiso de propietario en {0}.", target))
            404 -> Failure(tr("{0} no tiene una versión que permita salir de la flota. Actualiza su panel.", target))
            else -> Failure(generic(result, target))
        }
        else -> Failure(common(result, target))
    }

    /**
     * El codigo estable que mandan claim, confirm, takeover y leave desde
     * gnacho/netgrip#1525. Un mismo 409 puede ser cinco cosas distintas, y
     * por el codigo HTTP la app contaba siempre la misma (#140). Null: sin
     * codigo (panel viejo) o uno que esta version no conoce; entonces manda
     * el codigo HTTP, como antes. [manager] solo lo sabe takeover.
     */
    private fun claimProblem(problem: String?, target: String, manager: String? = null): Failure? = when (problem) {
        PROBLEM_CODE_REJECTED -> Failure(tr("El código no vale o ha caducado. Vuelve a empezar."))
        PROBLEM_CONFIRM_MISMATCH -> manager?.let { Failure(tr("El nombre escrito no coincide con {0}.", it), retry = true) }
        PROBLEM_MANAGER_REACHABLE -> manager?.let { Failure(tr("{0} responde: no hace falta tomar la gestión, usa Cambiar maestro.", it)) }
        PROBLEM_NEEDS_HANDOVER -> Failure(tr("La flota ya tiene maestro: usa Cambiar maestro."))
        PROBLEM_NO_MANAGER -> Failure(tr("La flota no tiene maestro: usa Hacer maestro."))
        PROBLEM_ALREADY_MANAGER -> Failure(tr("{0} ya es el maestro de la flota.", target))
        PROBLEM_SUPERSEDED -> Failure(tr("{0} fue el maestro y otro router tomó la gestión: pásalo a miembro antes.", target))
        PROBLEM_ACTIVE_MANAGER -> Failure(tr("{0} gestiona routers todavía: traspasa la flota antes de pasarlo a miembro.", target))
        PROBLEM_HANDOVER_BUSY -> Failure(tr("{0} ya tiene otro traspaso en curso. Espera a que termine.", target))
        else -> null
    }

    private fun wait(seconds: Long?): String =
        seconds?.takeIf { it > 0 }?.let { tr("Demasiados intentos. Espera {0} segundos.", it) }
            ?: tr("Demasiados intentos. Espera un poco.")

    /**
     * El router ha rechazado la peticion porque llega por la puerta remota
     * (gnacho/netgrip#1696). No es un problema de permisos: desde la red de
     * casa funciona (#149). Null: es otro fallo.
     */
    private fun homeOnly(result: ApiResult.HttpError, target: String): Failure? =
        if (ServerErrorText.isHomeOnly(result)) {
            Failure(tr("{0} solo acepta esto desde su red de casa. Conéctate a ella y vuelve a intentarlo.", target))
        } else {
            null
        }

    private fun common(result: ApiResult<*>, target: String): String = when (result) {
        ApiResult.Unreachable -> tr("No se puede alcanzar {0}.", target)
        ApiResult.Unauthorized -> tr("La sesión guardada de {0} ya no vale. Vuelve a entrar en él.", target)
        is ApiResult.RateLimited -> wait(result.retryAfterSeconds)
        is ApiResult.Unknown -> result.message ?: tr("Error desconocido")
        is ApiResult.CertificateUnsupported -> result.message
        is ApiResult.CertificateChanged -> tr("El certificado de {0} ha cambiado. Ábrelo y confírmalo antes.", target)
        else -> tr("Error desconocido")
    }

    private fun generic(result: ApiResult.HttpError, target: String): String =
        result.message?.let { tr("{0} contesta: {1}", target, it) } ?: tr("{0} contesta con HTTP {1}.", target, result.code)

    const val PROBLEM_UNREACHABLE = "unreachable"
    const val PROBLEM_CODE_REJECTED = "code_rejected"
    const val PROBLEM_THROTTLED = "throttled"
    const val PROBLEM_PEER_ERROR = "peer_error"
    const val PROBLEM_LOCAL_SAVE = "local_save"
    const val PROBLEM_WRONG_PASSWORD = "wrong_password"
    const val PROBLEM_TIMEOUT = "timeout"
    const val PROBLEM_CONFIRM_MISMATCH = "confirm_mismatch"
    const val PROBLEM_MANAGER_REACHABLE = "manager_reachable"
    const val PROBLEM_NEEDS_HANDOVER = "needs_handover"
    const val PROBLEM_NO_MANAGER = "no_manager"
    const val PROBLEM_ALREADY_MANAGER = "already_manager"
    const val PROBLEM_SUPERSEDED = "superseded"
    const val PROBLEM_ACTIVE_MANAGER = "active_manager"
    const val PROBLEM_HANDOVER_BUSY = "handover_busy"
}
