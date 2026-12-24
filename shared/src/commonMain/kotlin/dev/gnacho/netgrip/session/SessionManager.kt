package dev.gnacho.netgrip.session

import dev.gnacho.netgrip.core.network.ApiResult
import dev.gnacho.netgrip.core.storage.SecureStorage
import dev.gnacho.netgrip.data.api.NetGripApi
import kotlin.random.Random

/**
 * Ciclo de vida de la sesion contra un router: restaurar, validar y cerrar.
 * Guarda el token de sesion cifrado y la ultima URL usada, nunca la
 * contrasena (ADR 0002). La multiplataforma de perfiles llega en la fase 2;
 * la clave ya va indexada por nombre de perfil.
 */
class SessionManager(private val storage: SecureStorage) {

    /** Ultima URL usada con exito, o null si no hay sesion previa. */
    suspend fun lastUrl(): String? = storage.read(KEY_LAST_URL)

    /** Restaura la cookie guardada y la valida contra GET /api/me. */
    suspend fun restore(api: NetGripApi, profileName: String = DEFAULT_PROFILE): Boolean =
        restoreWithResult(api, profileName) is ApiResult.Ok

    @Suppress("UNCHECKED_CAST")
    suspend fun restoreWithResult(api: NetGripApi, profileName: String = DEFAULT_PROFILE): ApiResult<Unit>? {
        // Un dispositivo emparejado guarda un token, no la cookie del router.
        // Se prueba primero: el token tiene su propio rol y el router lo
        // valida igual que la cookie.
        storage.read(tokenKey(profileName))?.let { token ->
            api.useToken(token)
            return when (val result = api.whoami()) {
                is ApiResult.Ok -> {
                    api.role = result.value.role
                    ApiResult.Ok(Unit)
                }
                ApiResult.Unauthorized -> {
                    // El token fue revocado o el router ya no lo conoce.
                    storage.delete(tokenKey(profileName))
                    ApiResult.Unauthorized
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
        storage.delete(KEY_LAST_URL)
    }

    /**
     * Olvida la cookie sin llamar al router: se usa cuando ya respondio 401 y
     * no hay sesion que revocar. La ultima URL se conserva para reconectar.
     */
    suspend fun forgetSession(profileName: String = DEFAULT_PROFILE) {
        storage.delete(cookieKey(profileName))
        storage.delete(tokenKey(profileName))
    }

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
        val suffix = (0 until 4).joinToString("") { HEX[Random.nextInt(HEX.length)].toString() }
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
        private const val HEX = "0123456789abcdef"
    }
}
