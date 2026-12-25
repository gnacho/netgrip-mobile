package dev.gnacho.netgrip.data.dto

import kotlinx.serialization.Serializable

/** Cuerpo de POST /api/tokens (internal/server/tokens.go). */
@Serializable
data class TokenRequest(
    val name: String,
    val role: String,
)

/** Respuesta de POST /api/tokens: el texto del token llega solo aqui. */
@Serializable
data class TokenCreatedDto(
    val name: String = "",
    val role: String = "",
    val token: String = "",
)

/** Un token de GET /api/tokens: solo nombre y rol, nunca el texto. */
@Serializable
data class TokenInfoDto(
    val name: String = "",
    val role: String = "",
)

/** Respuesta de GET /api/tokens. */
@Serializable
data class TokenListDto(
    val tokens: List<TokenInfoDto> = emptyList(),
)
