package dev.gnacho.netgrip.data.api

import dev.gnacho.netgrip.core.network.ApiResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

private const val GO_ERROR_PREFIX = "{\"error\":\""
private const val GO_ERROR_SUFFIX = "\"}"

/**
 * Convierte el cuerpo de un non-2xx en [ApiResult.HttpError].
 *
 * Formas que manda el router (internal/server):
 *  - writeError: {"error":"..."} como application/json.
 *  - writeModuleResult / finishRiskyApply: {"status","rolled_back","state","error"}
 *    con 500 cuando la escritura falla.
 *  - http.Error en telegram.go y ntfy.go: el mismo {"error":"..."} pero como
 *    text/plain y con el texto del error pegado sin escapar, asi que puede
 *    no ser JSON valido si el error lleva comillas.
 *
 * Otro texto (HTML de un proxy, un error suelto) no se ensena: queda el
 * codigo HTTP.
 */
internal fun parseHttpError(code: Int, body: String?): ApiResult.HttpError {
    val text = body?.trim().orEmpty()
    if (text.isEmpty()) return ApiResult.HttpError(code)
    val element = try {
        // Json estricto: el lenient de la API aceptaria texto suelto.
        Json.parseToJsonElement(text)
    } catch (_: Throwable) {
        null
    }
    if (element is JsonObject) {
        val message = (element["error"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        val rolledBack = (element["rolled_back"] as? JsonPrimitive)?.booleanOrNull
        val state = element["state"]?.takeIf { it !is JsonNull }
        val problem = (element["problem"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        val peerStatus = (element["peer_status"] as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 }
        return ApiResult.HttpError(code, message, rolledBack, state, problem, peerStatus)
    }
    if (element != null) return ApiResult.HttpError(code)
    // El {"error":"..."} de http.Error con comillas sin escapar dentro.
    if (text.startsWith(GO_ERROR_PREFIX) && text.endsWith(GO_ERROR_SUFFIX)) {
        val message = text.removePrefix(GO_ERROR_PREFIX).removeSuffix(GO_ERROR_SUFFIX).trim()
        return ApiResult.HttpError(code, message.takeIf { it.isNotEmpty() })
    }
    return ApiResult.HttpError(code)
}
