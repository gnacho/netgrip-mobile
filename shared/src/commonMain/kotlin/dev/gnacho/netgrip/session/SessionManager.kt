package dev.gnacho.netgrip.session

import dev.gnacho.netgrip.core.network.ApiResult
import dev.gnacho.netgrip.core.storage.SecureStorage
import dev.gnacho.netgrip.data.api.NetGripApi
import dev.gnacho.netgrip.data.api.WriteGrant
import kotlin.random.Random

/**
 * Ciclo de vida de la sesion contra un router: restaurar, validar y cerrar.
 * Guarda el token de sesion cifrado y la ultima URL usada, nunca la
 * contrasena (ADR 0002). La multiplataforma de perfiles llega en la fase 2;
 * la clave ya va indexada por nombre de perfil.
 */
class SessionManager(
    private val storage: SecureStorage,
    /**
     * Tokens de propietario por router. Con el, entrar con contrasena emite
     * un token viewer para leer y uno owner para los cambios, y la sesion ya
     * no caduca a las 12 horas.
     */
    val ownerAccess: OwnerAccess? = null,
) {

    /** Ultima URL usada con exito, o null si no hay sesion previa. */
    suspend fun lastUrl(): String? = storage.read(KEY_LAST_URL)

    /** Restaura la cookie guardada y la valida contra GET /api/me. */
    suspend fun restore(api: NetGripApi, profileName: String = DEFAULT_PROFILE): Boolean =
        restoreWithResult(api, profileName) is ApiResult.Ok

    /**
     * [askUnlock]: si el viewer da 401 y el owner esta protegido, se puede
     * pedir el bloqueo del movil para probarlo. Solo en acciones del usuario.
     */
    @Suppress("UNCHECKED_CAST")
    suspend fun restoreWithResult(
        api: NetGripApi,
        profileName: String = DEFAULT_PROFILE,
        askUnlock: Boolean = false,
    ): ApiResult<Unit>? {
        // Un dispositivo emparejado guarda un token, no la cookie del router.
        // Se prueba primero: el token tiene su propio rol y el router lo
        // valida igual que la cookie.
        storage.read(tokenKey(profileName))?.let { token ->
            api.useToken(token)
            return when (val result = api.whoami()) {
                is ApiResult.Ok -> {
                    api.role = result.value.role
                    settleTokens(api, profileName)
                    ApiResult.Ok(Unit)
                }
                // El viewer ya no vale, pero el owner se emitio aparte y
                // puede seguir vivo: solo si el router rechaza los dos se
                // olvidan (#170).
                ApiResult.Unauthorized -> when (val owner = tryOwner(api, profileName, askUnlock)) {
                    OwnerCheck.Valid -> ApiResult.Ok(Unit)
                    OwnerCheck.Rejected, OwnerCheck.Unverified -> ApiResult.Unauthorized
                    is OwnerCheck.Failed -> owner.result
                }
                // Todo lo que no es Ok es una de las variantes sin valor
                // (Unauthorized, Unreachable...), que ya son ApiResult<Unit>.
                else -> result as ApiResult<Unit>
            }
        }
        val cookie = storage.read(cookieKey(profileName)) ?: return null
        api.restoreSessionCookie(cookie)
        api.role = ROLE_OWNER
        val result = api.me()
        // Solo un 401 dice que la cookie ya no vale. Sin red, un timeout o un
        // fallo de TLS no prueban nada: la cookie se conserva para reintentar.
        if (result == ApiResult.Unauthorized) storage.delete(cookieKey(profileName))
        return result
    }

    suspend fun onLoginOk(api: NetGripApi, baseUrl: String, profileName: String = DEFAULT_PROFILE) {
        val cookie = api.sessionCookie ?: return
        storage.save(cookieKey(profileName), cookie)
        storage.save(KEY_LAST_URL, baseUrl)
    }

    suspend fun logout(api: NetGripApi, profileName: String = DEFAULT_PROFILE) {
        api.logout()
        storage.delete(cookieKey(profileName))
        storage.delete(tokenKey(profileName))
        ownerAccess?.delete(profileName)
        storage.delete(mintedKey(profileName))
        storage.delete(mintedViewerKey(profileName))
        storage.delete(KEY_LAST_URL)
    }

    /**
     * Olvida la cookie sin llamar al router: se usa cuando ya respondio 401 y
     * no hay sesion que revocar. La ultima URL se conserva para reconectar.
     */
    suspend fun forgetSession(profileName: String = DEFAULT_PROFILE) {
        storage.delete(cookieKey(profileName))
        storage.delete(tokenKey(profileName))
        ownerAccess?.delete(profileName)
        storage.delete(mintedKey(profileName))
        storage.delete(mintedViewerKey(profileName))
    }

    /** Lo que dice el router de la sesion guardada al recomprobarla tras un 401. */
    enum class Recheck {
        /** Sigue valiendo (el 401 no era de la sesion): se continua. */
        VALID,

        /** El router rechaza viewer y owner, o era una cookie: ya se han olvidado. */
        REJECTED,

        /** El viewer no vale y el owner no se ha podido probar: no se borra nada. */
        UNVERIFIED,

        /** No se ha podido preguntar al router: no prueba nada y no se toca nada. */
        UNREACHABLE,
    }

    /**
     * Recomprueba la sesion de [api] despues de que una lectura diera 401.
     * Un 401 suelto no prueba que el emparejamiento se perdio: los tokens del
     * panel no caducan. Se pregunta a /api/whoami con el viewer y, si lo
     * rechaza, con el owner; solo si el router rechaza los dos se olvidan
     * (#170). Sin respuesta el cliente queda como estaba.
     */
    suspend fun recheck(api: NetGripApi, profileName: String = DEFAULT_PROFILE, askUnlock: Boolean = false): Recheck {
        // La cookie si caduca (12 h): su 401 basta y no se pregunta mas.
        if (api.bearerToken == null) {
            forgetSession(profileName)
            return Recheck.REJECTED
        }
        when (api.whoami()) {
            is ApiResult.Ok -> return Recheck.VALID
            ApiResult.Unauthorized -> Unit
            else -> return Recheck.UNREACHABLE
        }
        val read = api.bearerToken
        val writes = api.writeCredentials
        val role = api.role
        return when (tryOwner(api, profileName, askUnlock)) {
            OwnerCheck.Valid -> Recheck.VALID
            OwnerCheck.Rejected -> {
                forgetSession(profileName)
                Recheck.REJECTED
            }
            OwnerCheck.Unverified -> Recheck.UNVERIFIED
            is OwnerCheck.Failed -> {
                if (read != null) {
                    if (writes != null) api.useTokens(read, writes) else api.useToken(read)
                }
                api.role = role
                Recheck.UNREACHABLE
            }
        }
    }

    private sealed interface OwnerCheck {
        /** El owner vale: el cliente queda con el y con un viewer nuevo si se pudo emitir. */
        data object Valid : OwnerCheck

        /** No hay owner o el router lo rechaza: los tokens ya se han olvidado. */
        data object Rejected : OwnerCheck

        /** El owner esta protegido y no se ha desbloqueado: no se sabe nada. */
        data object Unverified : OwnerCheck

        /** El router no ha contestado a la prueba del owner. */
        data class Failed(val result: ApiResult<Unit>) : OwnerCheck
    }

    /** Prueba el token owner guardado cuando el viewer ha dado 401. */
    @Suppress("UNCHECKED_CAST")
    private suspend fun tryOwner(api: NetGripApi, profileName: String, askUnlock: Boolean): OwnerCheck {
        val access = ownerAccess
        var grant = access?.ownerToken(profileName, interactive = false) ?: WriteGrant.Missing
        if (grant == WriteGrant.Cancelled && askUnlock && access != null) {
            grant = access.ownerToken(profileName, interactive = true, purpose = UnlockPurpose.KEEP_SESSION)
        }
        val owner = when (grant) {
            is WriteGrant.Token -> grant.token
            WriteGrant.Missing -> {
                dropTokens(profileName)
                return OwnerCheck.Rejected
            }
            WriteGrant.Cancelled, is WriteGrant.Refused -> return OwnerCheck.Unverified
        }
        api.useToken(owner)
        return when (val result = api.whoami()) {
            is ApiResult.Ok -> {
                api.role = result.value.role
                // Con el owner en la mano settleTokens emite un viewer nuevo
                // para leer; si no puede, se sigue leyendo con el owner.
                settleTokens(api, profileName)
                OwnerCheck.Valid
            }
            ApiResult.Unauthorized -> {
                dropTokens(profileName)
                OwnerCheck.Rejected
            }
            else -> OwnerCheck.Failed(result as ApiResult<Unit>)
        }
    }

    /**
     * El router ya no conoce los tokens: se olvidan viewer y owner y el
     * siguiente login con contrasena los vuelve a emitir.
     */
    private suspend fun dropTokens(profileName: String) {
        storage.delete(tokenKey(profileName))
        ownerAccess?.delete(profileName)
        storage.delete(mintedKey(profileName))
    }

    /**
     * Tras entrar con contrasena (cookie de propietario) emite dos tokens de
     * dispositivo: viewer para leer sin pedir nada y owner para los cambios.
     * Despues cierra la sesion de la cookie y deja el cliente con los tokens.
     * Si el router no los emite (panel viejo, 4xx) devuelve false y todo
     * sigue con la cookie, como antes.
     */
    suspend fun mintDeviceTokens(api: NetGripApi, profileName: String): Boolean {
        val access = ownerAccess ?: return false
        val cookie = api.sessionCookie ?: return false
        val base = tokenBaseName(profileName)
        val viewer = createOrReplace(api, "$base$SUFFIX_VIEWER", VIEWER) ?: return false
        val owner = createOrReplace(api, "$base$SUFFIX_OWNER", ROLE_OWNER)
        if (owner == null) {
            api.deleteToken("$base$SUFFIX_VIEWER")
            return false
        }
        access.save(profileName, owner)
        storage.save(tokenKey(profileName), viewer)
        storage.save(mintedKey(profileName), base)
        storage.delete(cookieKey(profileName))
        // Primero los tokens y despues cerrar la cookie: el cliente nunca se
        // queda sin sesion entre medias.
        api.useTokens(viewer, access.credentialsFor(profileName))
        api.dropCookieSession(cookie)
        return true
    }

    /**
     * Ordena los tokens de un router recien validado. Un token owner suelto
     * (enlace de emparejamiento, flota) se cambia por un viewer para leer y
     * el owner pasa al almacen de [ownerAccess]; si ya hay viewer y owner, el
     * cliente queda con los dos. Sin red o con un panel viejo no se toca nada
     * y se reintenta en la siguiente conexion.
     */
    suspend fun settleTokens(api: NetGripApi, profileName: String) {
        val access = ownerAccess ?: return
        val current = api.bearerToken ?: return
        if (api.role == ROLE_OWNER) {
            val base = tokenBaseName(profileName)
            val viewer = createOrReplace(api, "$base$SUFFIX_VIEWER", VIEWER) ?: return
            access.save(profileName, current)
            storage.save(tokenKey(profileName), viewer)
            // Solo el viewer es nuestro: el owner lo emitio el enlace o la
            // flota y lleva otro nombre.
            storage.save(mintedViewerKey(profileName), base)
            api.useTokens(viewer, access.credentialsFor(profileName))
            return
        }
        if (access.has(profileName)) {
            access.settle(profileName)
            api.useTokens(current, access.credentialsFor(profileName))
            return
        }
        // Router de la flota que aun lee con viewer: se trata como de
        // propietario y la primera escritura consigue su token owner.
        if (access.isAwaitingOwner(profileName)) {
            api.useTokens(current, access.credentialsFor(profileName))
        }
    }

    /** Lo que dejo [revokeDeviceTokens]. */
    enum class Revoke { DONE, CANCELLED, FAILED, NONE }

    /**
     * Revoca en el router los tokens que emitio esta app para el dispositivo:
     * primero el viewer y al final el owner, que es el que firma las bajas.
     * Pide el bloqueo del movil si toca. No borra nada local.
     */
    suspend fun revokeDeviceTokens(api: NetGripApi, profileName: String): Revoke {
        val minted = storage.read(mintedKey(profileName))
        val viewerOnly = storage.read(mintedViewerKey(profileName))
        val names = when {
            minted != null -> listOf("$minted$SUFFIX_VIEWER", "$minted$SUFFIX_OWNER")
            viewerOnly != null -> listOf("$viewerOnly$SUFFIX_VIEWER")
            else -> return Revoke.NONE
        }
        for (name in names) {
            when (val result = api.deleteToken(name)) {
                is ApiResult.Ok -> Unit
                ApiResult.Cancelled -> return Revoke.CANCELLED
                else -> if (!(result is ApiResult.HttpError && result.code == 404)) return Revoke.FAILED
            }
        }
        storage.delete(mintedKey(profileName))
        storage.delete(mintedViewerKey(profileName))
        return Revoke.DONE
    }

    /**
     * Revoca en el router todo lo que dejo este movil: los tokens que emitio
     * la app ([revokeDeviceTokens]) y los que emitio la flota con el nombre de
     * esta instalacion ([fleetTokenName], con los sufijos que pone el router
     * si el nombre ya existia). Los viewer van primero y los owner al final:
     * el owner es el que firma las bajas. No borra nada local salvo la marca
     * de tokens emitidos.
     */
    suspend fun revokeAllDeviceTokens(api: NetGripApi, profileName: String): Revoke {
        val minted = storage.read(mintedKey(profileName))
        val viewerOnly = storage.read(mintedViewerKey(profileName))
        val own = when {
            minted != null -> listOf("$minted$SUFFIX_VIEWER", "$minted$SUFFIX_OWNER")
            viewerOnly != null -> listOf("$viewerOnly$SUFFIX_VIEWER")
            else -> emptyList()
        }
        val fleet = fleetTokenName()
        val listed = (api.tokens() as? ApiResult.Ok)?.value?.tokens
        val roles = listed?.associate { it.name to it.role }.orEmpty()
        // Sin la lista (panel viejo, sin red a medias) se prueban los dos
        // nombres de siempre: borrar uno que no existe no es un error.
        val fleetNames = listed?.map { it.name }?.filter { isFleetTokenOf(it, fleet) }
            ?: listOf("$fleet$SUFFIX_VIEWER", fleet)
        val names = (own + fleetNames).distinct().sortedBy { name ->
            (roles[name] ?: if (isViewerName(name)) VIEWER else ROLE_OWNER) == ROLE_OWNER
        }
        for (name in names) {
            when (val result = api.deleteToken(name)) {
                is ApiResult.Ok -> Unit
                ApiResult.Cancelled -> return Revoke.CANCELLED
                else -> if (!(result is ApiResult.HttpError && result.code == 404)) return Revoke.FAILED
            }
        }
        storage.delete(mintedKey(profileName))
        storage.delete(mintedViewerKey(profileName))
        return if (names.isEmpty()) Revoke.NONE else Revoke.DONE
    }

    /** True si [name] es un token de flota de esta instalacion: N, N-ro, N-2, N-ro-2... */
    private fun isFleetTokenOf(name: String, fleet: String): Boolean {
        if (!name.startsWith(fleet)) return false
        return FLEET_SUFFIX.matches(name.removePrefix(fleet))
    }

    private fun isViewerName(name: String): Boolean =
        name.endsWith(SUFFIX_VIEWER) || VIEWER_NUMBERED.containsMatchIn(name)

    /**
     * Emite un token con ese nombre. Si ya existe es de esta instalacion (el
     * nombre lleva su id) y su texto se perdio: se borra y se emite otra vez.
     */
    private suspend fun createOrReplace(api: NetGripApi, name: String, role: String): String? {
        when (val first = api.createToken(name, role)) {
            is ApiResult.Ok -> return first.value.token.takeIf { it.isNotBlank() }
            is ApiResult.HttpError -> if (first.code != 400 || first.message?.contains("already exists") != true) return null
            else -> return null
        }
        if (api.deleteToken(name) !is ApiResult.Ok) return null
        return (api.createToken(name, role) as? ApiResult.Ok)?.value?.token?.takeIf { it.isNotBlank() }
    }

    /**
     * Prefijo de los tokens de un router: "netgrip-mobile-<instalacion>-<router>".
     * El router valida nombres de hasta 40 caracteres ([A-Za-z0-9._-]).
     */
    private suspend fun tokenBaseName(profileName: String): String {
        val install = storage.read(KEY_INSTALL_ID) ?: randomHex(6).also { storage.save(KEY_INSTALL_ID, it) }
        val device = (profileName.hashCode().toLong() and 0xffffL).toString(16).padStart(4, '0')
        return "netgrip-mobile-$install-$device"
    }

    private fun randomHex(length: Int) = (0 until length).joinToString("") { HEX[Random.nextInt(HEX.length)].toString() }

    private fun mintedKey(profileName: String) = "minted.device.$profileName"

    private fun mintedViewerKey(profileName: String) = "minted.viewer.device.$profileName"

    /** Cookie guardada de un dispositivo, sin validarla. */
    suspend fun cookie(profileName: String): String? = storage.read(cookieKey(profileName))

    /**
     * Migra la cookie del perfil unico antiguo al perfil de un dispositivo.
     * Si el destino ya tiene cookie, no se toca.
     */
    suspend fun moveCookie(from: String, to: String) {
        if (from == to) return
        if (storage.read(cookieKey(to)) != null) return
        val cookie = storage.read(cookieKey(from)) ?: return
        storage.save(cookieKey(to), cookie)
        storage.delete(cookieKey(from))
    }

    /**
     * El perfil unico antiguo conserva su clave; los dispositivos usan
     * "session.device.<id>" para no chocar con el ni entre ellos.
     */
    private fun cookieKey(profileName: String) =
        if (profileName == DEFAULT_PROFILE) "session.$profileName" else "session.device.$profileName"

    /**
     * Guarda el token de un dispositivo emparejado. El enlace que lo trajo no
     * se guarda: solo el token, cifrado, indexado por dispositivo.
     */
    suspend fun onPairOk(
        api: NetGripApi,
        baseUrl: String,
        token: String,
        profileName: String,
    ) {
        api.useToken(token)
        storage.save(tokenKey(profileName), token)
        storage.save(KEY_LAST_URL, baseUrl)
    }

    suspend fun deviceToken(profileName: String): String? = storage.read(tokenKey(profileName))

    /** True si esta app emitio tokens en ese router y siguen sin revocar. */
    suspend fun hasMintedTokens(profileName: String): Boolean =
        storage.read(mintedKey(profileName)) != null || storage.read(mintedViewerKey(profileName)) != null

    /**
     * Guarda un token emitido a traves de otro router (la flota) sin tocar la
     * ultima URL ni la cookie: solo se anade la sesion de ese dispositivo.
     */
    suspend fun saveDeviceToken(profileName: String, token: String) {
        storage.save(tokenKey(profileName), token)
    }

    /**
     * Nombre estable de esta instalacion para los tokens que emite el
     * gateway. Evita que dos moviles choquen y que una reinstalacion repita
     * el mismo nombre hasta agotar los sufijos.
     */
    suspend fun fleetTokenName(): String {
        storage.read(KEY_FLEET_NAME)?.let { return it }
        // 8 hex: con replace (netgrip#1516) dos moviles con el mismo nombre se
        // revocarian el token entre si. Las instalaciones antiguas conservan el suyo.
        val suffix = (0 until 8).joinToString("") { HEX[Random.nextInt(HEX.length)].toString() }
        val name = "netgrip-mobile-$suffix"
        storage.save(KEY_FLEET_NAME, name)
        return name
    }

    private fun tokenKey(profileName: String) =
        if (profileName == DEFAULT_PROFILE) "token.$profileName" else "token.device.$profileName"

    companion object {
        const val DEFAULT_PROFILE = "default"
        const val ROLE_OWNER = "owner"
        const val VIEWER = "viewer"
        private const val KEY_LAST_URL = "last.url"
        private const val KEY_FLEET_NAME = "fleet.token.name"
        private const val KEY_INSTALL_ID = "auth.install.id"
        private const val SUFFIX_VIEWER = "-ro"
        private const val SUFFIX_OWNER = "-rw"
        private const val HEX = "0123456789abcdef"
        /** Lo que el router puede anadir al nombre de flota (fleet_pair.go). */
        private val FLEET_SUFFIX = Regex("^(-ro)?(-[2-9])?$")
        private val VIEWER_NUMBERED = Regex("-ro-[2-9]$")
    }
}
