package dev.gnacho.netgrip.domain.sites

import dev.gnacho.netgrip.core.network.normalizeSha256Fingerprint

/**
 * Enlace de emparejamiento que imprime el router (`netgrip pair --url ...`):
 *
 *     netgrip://pair?u=http%3A%2F%2F192.168.1.1%3A8090&t=ngt_...&n=casa&e=https%3A%2F%2Fcasa.example.com
 *
 * El token viaja en el enlace, asi que el enlace es un secreto: se muestra
 * una vez y no se registra. [parse] es tolerante con lo que se pega a mano
 * (espacios, saltos de linea, parametros en otro orden) y estricto con lo que
 * importa: esquema, URL http(s) y token no vacio. [externalUrl] es opcional:
 * los routers antiguos no lo mandan. [fingerprint] es la huella SHA-256 del
 * certificado del router, solo en enlaces https: permite comprobar el router
 * antes de mandarle el token (gnacho/netgrip#1491).
 */
data class PairTarget(
    val url: String,
    val token: String,
    val name: String = "",
    val externalUrl: String = "",
    val fingerprint: String = "",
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
        var fingerprint = ""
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
                "f" -> fingerprint = value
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
            fingerprint = normalizeSha256Fingerprint(fingerprint.trim())
                ?.takeIf { cleanUrl.startsWith("https://") }
                .orEmpty(),
        )
    }

    /**
     * Decodifica un componente de query: %XX y el + que algunos clientes
     * siguen usando para el espacio. Los %XX seguidos se juntan en bytes y se
     * leen como UTF-8, para que "Sal%C3%B3n" sea "Salón" y no "SalÃ³n". Sin
     * dependencias de java.net, para que funcione igual en Android y en los
     * tests de host.
     */
    private fun decode(value: String): String {
        if (!value.contains('%') && !value.contains('+')) return value
        val out = StringBuilder(value.length)
        val pending = ArrayList<Byte>()
        fun flush() {
            if (pending.isEmpty()) return
            out.append(pending.toByteArray().decodeToString())
            pending.clear()
        }
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '%' && i + 2 < value.length && isHex(value[i + 1]) && isHex(value[i + 2])) {
                pending += value.substring(i + 1, i + 3).toInt(16).toByte()
                i += 3
                continue
            }
            flush()
            out.append(if (c == '+') ' ' else c)
            i++
        }
        flush()
        return out.toString()
    }

    private fun isHex(c: Char): Boolean = c in '0'..'9' || c.lowercaseChar() in 'a'..'f'
}
