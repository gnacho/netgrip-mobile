package dev.gnacho.netgrip.domain.sites

/**
 * Enlace de emparejamiento que imprime el router (`netgrip pair --url ...`):
 *
 *     netgrip://pair?u=http%3A%2F%2F192.168.1.1%3A8090&t=ngt_...&n=casa&e=https%3A%2F%2Fcasa.example.com
 *
 * El token viaja en el enlace, asi que el enlace es un secreto: se muestra
 * una vez y no se registra. [parse] es tolerante con lo que se pega a mano
 * (espacios, saltos de linea, parametros en otro orden) y estricto con lo que
 * importa: esquema, URL http(s) y token no vacio. [externalUrl] es opcional:
 * los routers antiguos no lo mandan.
 */
data class PairTarget(
    val url: String,
    val token: String,
    val name: String = "",
    val externalUrl: String = "",
)

object PairLinks {

    const val SCHEME = "netgrip"
    private const val HOST = "pair"

    /** Devuelve null si el texto no es un enlace de emparejamiento valido. */
    fun parse(raw: String): PairTarget? {
        val text = raw.trim().replace("\n", "").replace("\r", "")
        // Android normaliza un enlace sin ruta a "netgrip://pair/?...", con
        // barra antes de la query. El enlace que imprime el router no la
        // lleva, asi que las dos formas son el mismo enlace.
        val prefix = listOf("$SCHEME://$HOST?", "$SCHEME://$HOST/?")
            .firstOrNull { text.startsWith(it, ignoreCase = true) }
            ?: return null
        val query = text.substring(prefix.length)
        var url: String? = null
        var token: String? = null
        var name = ""
        var externalUrl = ""
        for (part in query.split('&')) {
            if (part.isEmpty()) continue
            val index = part.indexOf('=')
            if (index <= 0) continue
            val key = part.substring(0, index)
            val value = decode(part.substring(index + 1))
            when (key) {
                "u" -> url = value
                "t" -> token = value
                "n" -> name = value
                "e" -> externalUrl = value
            }
        }
        val cleanUrl = url?.trim()?.trimEnd('/') ?: return null
        if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) return null
        val cleanToken = token?.trim() ?: return null
        if (cleanToken.isEmpty()) return null
        val cleanExternal = externalUrl.trim().trimEnd('/')
            .takeIf { it.startsWith("http://") || it.startsWith("https://") }
            .orEmpty()
        return PairTarget(
            url = cleanUrl,
            token = cleanToken,
            name = name.trim(),
            externalUrl = cleanExternal,
        )
    }

    /**
     * Decodifica un componente de query: %XX y el + que algunos clientes
     * siguen usando para el espacio. Sin dependencias de java.net, para que
     * funcione igual en Android y en los tests de host.
     */
    private fun decode(value: String): String {
        if (!value.contains('%') && !value.contains('+')) return value
        val out = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val c = value[i]
            when {
                c == '+' -> {
                    out.append(' ')
                    i++
                }
                c == '%' && i + 2 < value.length -> {
                    val hex = value.substring(i + 1, i + 3).toIntOrNull(16)
                    if (hex != null) {
                        out.append(hex.toChar())
                        i += 3
                    } else {
                        out.append(c)
                        i++
                    }
                }
                else -> {
                    out.append(c)
                    i++
                }
            }
        }
        return out.toString()
    }
}
