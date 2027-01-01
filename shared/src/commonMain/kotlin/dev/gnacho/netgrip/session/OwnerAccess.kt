package dev.gnacho.netgrip.session

import dev.gnacho.netgrip.core.storage.SecureStorage
import dev.gnacho.netgrip.data.api.WriteCredentials
import dev.gnacho.netgrip.data.api.WriteGrant
import dev.gnacho.netgrip.i18n.tr
import kotlin.time.TimeSource
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Almacen del token de propietario atado al bloqueo del movil. En Android es
 * una clave del Keystore que solo descifra si el usuario se ha autenticado
 * hace poco (huella, cara o PIN del movil). Guardar no pide nada: se cifra
 * con la parte publica.
 */
interface OwnerVault {
    /** True si el movil tiene bloqueo de pantalla y la clave se puede usar. */
    suspend fun available(): Boolean
    suspend fun contains(key: String): Boolean
    /** False si no se pudo cifrar (sin bloqueo de pantalla, por ejemplo). */
    suspend fun save(key: String, value: String): Boolean
    suspend fun read(key: String): VaultRead
    suspend fun delete(key: String)

    /** Sin almacen protegido (tests, iOS por ahora): todo va al normal. */
    object None : OwnerVault {
        override suspend fun available(): Boolean = false
        override suspend fun contains(key: String): Boolean = false
        override suspend fun save(key: String, value: String): Boolean = false
        override suspend fun read(key: String): VaultRead = VaultRead.Missing
        override suspend fun delete(key: String) = Unit
    }
}

sealed interface VaultRead {
    data class Value(val value: String) : VaultRead
    data object Missing : VaultRead
    /** La clave pide autenticarse otra vez. */
    data object Locked : VaultRead
    /** La clave ya no sirve (se quito el bloqueo de pantalla...). */
    data object Invalidated : VaultRead
}

/** Pide el bloqueo del movil (huella, cara, PIN o patron). */
fun interface DeviceUnlocker {
    suspend fun unlock(title: String, subtitle: String): UnlockResult
}

sealed interface UnlockResult {
    data object Ok : UnlockResult
    data object Cancelled : UnlockResult
    /** El movil no tiene bloqueo de pantalla. */
    data object NoLock : UnlockResult
    data class Failed(val message: String) : UnlockResult
}

/** Resultado de cambiar el interruptor de proteccion. */
sealed interface ProtectionChange {
    data object Done : ProtectionChange
    data object Cancelled : ProtectionChange
    /** Se pidio activarla y el movil no tiene bloqueo de pantalla. */
    data object NoLock : ProtectionChange
    data class Failed(val message: String) : ProtectionChange
}

/** Para que se pide el bloqueo del movil. */
enum class UnlockPurpose {
    /** Un cambio en el router. */
    WRITE,

    /** Probar el token owner porque el router rechazo el viewer (#170). */
    KEEP_SESSION,
}

/**
 * El token de propietario de cada router y quien puede usarlo.
 *
 * Con la proteccion activa (por defecto, si el movil tiene bloqueo) el token
 * vive en [vault] y cada escritura pide el bloqueo del movil, salvo que se
 * haya desbloqueado hace menos de [unlockWindowMillis] y la app no haya
 * pasado a segundo plano desde entonces. Con la proteccion apagada, o sin
 * bloqueo de pantalla, vive en [storage] como el resto de secretos y las
 * escrituras no piden nada.
 */
class OwnerAccess(
    private val storage: SecureStorage,
    private val vault: OwnerVault = OwnerVault.None,
    private val nowMillis: () -> Long = monotonicMillis(),
    private val unlockWindowMillis: Long = UNLOCK_WINDOW_MILLIS,
) {
    /** La pone la Activity: sin ella no se puede pedir el bloqueo. */
    var unlocker: DeviceUnlocker? = null

    /**
     * Se llama tras cada desbloqueo correcto. La app lo usa para pedir al
     * maestro de la flota los tokens owner que faltan sin un segundo aviso.
     */
    var onUnlocked: (() -> Unit)? = null

    /**
     * Consigue el token owner de un router de la flota que aun lee con viewer
     * (ver [markAwaitingOwner]). Se llama con el movil ya desbloqueado.
     */
    var upgrader: (suspend (deviceId: String) -> Unit)? = null

    private val mutex = Mutex()
    private var unlockedAt: Long? = null

    /**
     * True mientras el dialogo del sistema esta delante: pedir el PIN puede
     * mandar la app a segundo plano un momento, y eso no debe contar.
     */
    private var authenticating = false

    /** Lo que eligio el usuario; true por defecto. */
    suspend fun protectionWanted(): Boolean = storage.read(KEY_PROTECT) != OFF

    /** El movil tiene bloqueo de pantalla y la clave protegida se puede crear. */
    suspend fun lockAvailable(): Boolean = vault.available()

    suspend fun protectionActive(): Boolean = protectionWanted() && vault.available()

    suspend fun has(deviceId: String): Boolean =
        storage.read(plainKey(deviceId)) != null || vault.contains(vaultKey(deviceId))

    /** True si el token de este router esta en el almacen protegido. */
    suspend fun isProtected(deviceId: String): Boolean = vault.contains(vaultKey(deviceId))

    /** Guarda el token owner en el almacen que toque segun la proteccion. */
    suspend fun save(deviceId: String, token: String) {
        clearAwaitingOwner(deviceId)
        if (protectionActive() && vault.save(vaultKey(deviceId), token)) {
            storage.delete(plainKey(deviceId))
            return
        }
        storage.save(plainKey(deviceId), token)
        vault.delete(vaultKey(deviceId))
    }

    suspend fun delete(deviceId: String) {
        storage.delete(plainKey(deviceId))
        vault.delete(vaultKey(deviceId))
        clearAwaitingOwner(deviceId)
    }

    /**
     * Routers de una flota que entraron con un token viewer y esperan su
     * token owner. Se consigue en el siguiente desbloqueo, o antes de la
     * primera escritura en ese router.
     */
    suspend fun awaitingOwner(): Set<String> =
        storage.read(KEY_AWAITING)?.split(',')?.filter { it.isNotBlank() }?.toSet() ?: emptySet()

    suspend fun isAwaitingOwner(deviceId: String): Boolean = deviceId in awaitingOwner()

    suspend fun markAwaitingOwner(deviceId: String) {
        val current = awaitingOwner()
        if (deviceId in current) return
        storage.save(KEY_AWAITING, (current + deviceId).joinToString(","))
    }

    suspend fun clearAwaitingOwner(deviceId: String) {
        val current = awaitingOwner()
        if (deviceId !in current) return
        val next = current - deviceId
        if (next.isEmpty()) storage.delete(KEY_AWAITING) else storage.save(KEY_AWAITING, next.joinToString(","))
    }

    /** True si ahora mismo se puede usar un token owner sin pedir el bloqueo. */
    suspend fun usableWithoutPrompt(): Boolean = !protectionActive() || unlockedRecently()

    /**
     * Pasa al almacen protegido un token que esta en el normal, si la
     * proteccion esta activa. No pide nada: cifrar no necesita el bloqueo.
     */
    suspend fun settle(deviceId: String) {
        if (!protectionActive()) return
        val plain = storage.read(plainKey(deviceId)) ?: return
        if (vault.save(vaultKey(deviceId), plain)) storage.delete(plainKey(deviceId))
    }

    /**
     * Las credenciales de escritura de un router, para [NetGripApi.useTokens].
     * Si es un router de la flota sin token owner todavia, una escritura
     * pedida por el usuario desbloquea, lo consigue a traves del maestro y
     * escribe, en vez de fallar.
     */
    fun credentialsFor(deviceId: String): WriteCredentials =
        WriteCredentials { interactive ->
            val grant = ownerToken(deviceId, interactive)
            if (grant != WriteGrant.Missing || !interactive) return@WriteCredentials grant
            val upgrade = upgrader ?: return@WriteCredentials grant
            if (!isAwaitingOwner(deviceId)) return@WriteCredentials grant
            if (protectionActive() && !unlockedRecently()) {
                mutex.withLock { unlockGrant(requestUnlock()) }?.let { return@WriteCredentials it }
            }
            upgrade(deviceId)
            when (val after = ownerToken(deviceId, interactive)) {
                WriteGrant.Missing -> WriteGrant.Refused(
                    tr("No se pudo conseguir el permiso de cambios de este router a través del maestro de la flota."),
                )
                else -> after
            }
        }

    /** La app paso a segundo plano: la proxima escritura vuelve a pedir el bloqueo. */
    fun onBackground() {
        if (authenticating) return
        unlockedAt = null
    }

    /** True si la ultima autenticacion sigue valiendo. */
    fun unlockedRecently(): Boolean {
        val at = unlockedAt ?: return false
        return nowMillis() - at < unlockWindowMillis
    }

    /**
     * [purpose] elige el texto del bloqueo: una escritura o la recomprobacion
     * de la sesion tras un 401 ([UnlockPurpose.KEEP_SESSION], #170).
     */
    suspend fun ownerToken(
        deviceId: String,
        interactive: Boolean,
        purpose: UnlockPurpose = UnlockPurpose.WRITE,
    ): WriteGrant = mutex.withLock {
        storage.read(plainKey(deviceId))?.let { plain ->
            if (!protectionActive()) return@withLock WriteGrant.Token(plain)
            // La proteccion se activo despues de guardarlo: se mueve ahora.
            if (!vault.save(vaultKey(deviceId), plain)) return@withLock WriteGrant.Token(plain)
            storage.delete(plainKey(deviceId))
        }
        if (!vault.contains(vaultKey(deviceId))) return@withLock WriteGrant.Missing
        if (!unlockedRecently()) {
            if (!interactive) return@withLock WriteGrant.Cancelled
            unlockGrant(requestUnlock(purpose))?.let { return@withLock it }
        }
        when (val read = vault.read(vaultKey(deviceId))) {
            is VaultRead.Value -> WriteGrant.Token(read.value)
            VaultRead.Missing -> WriteGrant.Missing
            VaultRead.Invalidated -> invalidated(deviceId)
            VaultRead.Locked -> {
                // El Keystore cuenta su propio plazo: si caduco antes que el
                // de la app se pide otra vez, una sola.
                unlockedAt = null
                if (!interactive) return@withLock WriteGrant.Cancelled
                unlockGrant(requestUnlock(purpose))?.let { return@withLock it }
                when (val again = vault.read(vaultKey(deviceId))) {
                    is VaultRead.Value -> WriteGrant.Token(again.value)
                    VaultRead.Invalidated -> invalidated(deviceId)
                    else -> WriteGrant.Refused(tr("El móvil no ha desbloqueado la clave de los cambios. Prueba con el PIN del móvil."))
                }
            }
        }
    }

    /**
     * Activa o apaga la proteccion. Las dos cosas piden el bloqueo del movil:
     * apagarla no puede estar al alcance de quien coja el movil desbloqueado,
     * y activarla comprueba que el bloqueo funciona. Los tokens de [deviceIds]
     * se mueven de un almacen a otro.
     */
    suspend fun setProtection(enabled: Boolean, deviceIds: Collection<String>): ProtectionChange = mutex.withLock {
        if (enabled == protectionWanted()) return@withLock ProtectionChange.Done
        if (!vault.available()) {
            if (enabled) return@withLock ProtectionChange.NoLock
            // Sin bloqueo la proteccion no estaba activa: no hay nada que mover.
            storage.save(KEY_PROTECT, OFF)
            return@withLock ProtectionChange.Done
        }
        when (val result = requestUnlock()) {
            UnlockResult.Ok -> Unit
            UnlockResult.Cancelled -> return@withLock ProtectionChange.Cancelled
            UnlockResult.NoLock -> return@withLock if (enabled) ProtectionChange.NoLock else ProtectionChange.Cancelled
            is UnlockResult.Failed -> return@withLock ProtectionChange.Failed(result.message)
        }
        if (enabled) {
            storage.save(KEY_PROTECT, ON)
            deviceIds.forEach { id ->
                val plain = storage.read(plainKey(id)) ?: return@forEach
                if (vault.save(vaultKey(id), plain)) storage.delete(plainKey(id))
            }
            return@withLock ProtectionChange.Done
        }
        // Primero se copia todo al almacen normal y solo despues se borra: un
        // fallo a medias no deja ningun router sin su token.
        val moved = mutableListOf<String>()
        for (id in deviceIds) {
            if (!vault.contains(vaultKey(id))) continue
            when (val read = vault.read(vaultKey(id))) {
                is VaultRead.Value -> {
                    storage.save(plainKey(id), read.value)
                    moved += id
                }
                VaultRead.Missing -> Unit
                VaultRead.Invalidated -> vault.delete(vaultKey(id))
                VaultRead.Locked -> {
                    moved.forEach { storage.delete(plainKey(it)) }
                    return@withLock ProtectionChange.Failed(tr("El móvil no ha desbloqueado la clave de los cambios. Prueba con el PIN del móvil."))
                }
            }
        }
        moved.forEach { vault.delete(vaultKey(it)) }
        storage.save(KEY_PROTECT, OFF)
        ProtectionChange.Done
    }

    private fun unlockGrant(result: UnlockResult): WriteGrant? = when (result) {
        UnlockResult.Ok -> null
        UnlockResult.Cancelled -> WriteGrant.Cancelled
        UnlockResult.NoLock -> WriteGrant.Refused(tr("El móvil ya no tiene bloqueo de pantalla. Vuelve a entrar en el router con la contraseña."))
        is UnlockResult.Failed -> WriteGrant.Refused(result.message)
    }

    private suspend fun invalidated(deviceId: String): WriteGrant {
        vault.delete(vaultKey(deviceId))
        return WriteGrant.Refused(tr("La clave de los cambios ya no vale (cambió el bloqueo del móvil). Vuelve a entrar en el router con la contraseña."))
    }

    private suspend fun requestUnlock(purpose: UnlockPurpose = UnlockPurpose.WRITE): UnlockResult {
        val current = unlocker ?: return UnlockResult.Failed(tr("No se puede pedir el bloqueo del móvil ahora mismo"))
        authenticating = true
        val result = try {
            when (purpose) {
                UnlockPurpose.WRITE -> current.unlock(
                    tr("Confirmar el cambio"),
                    tr("Usa la huella, la cara o el PIN del móvil para cambiar el router"),
                )
                UnlockPurpose.KEEP_SESSION -> current.unlock(
                    tr("Confirmar para seguir conectado a este router"),
                    tr("El router no aceptó el acceso de lectura de este móvil."),
                )
            }
        } finally {
            authenticating = false
        }
        if (result == UnlockResult.Ok) {
            unlockedAt = nowMillis()
            onUnlocked?.invoke()
        }
        return result
    }

    private fun plainKey(deviceId: String) = "owner.device.$deviceId"

    private fun vaultKey(deviceId: String) = "owner.device.$deviceId"

    companion object {
        /** Cinco minutos: lo que dura el desbloqueo si la app no se cierra. */
        const val UNLOCK_WINDOW_MILLIS = 5 * 60 * 1000L
        private const val KEY_PROTECT = "auth.protect.writes"
        private const val KEY_AWAITING = "fleet.awaiting.owner"
        private const val ON = "on"
        private const val OFF = "off"

        fun monotonicMillis(): () -> Long {
            val start = TimeSource.Monotonic.markNow()
            return { start.elapsedNow().inWholeMilliseconds }
        }
    }
}
