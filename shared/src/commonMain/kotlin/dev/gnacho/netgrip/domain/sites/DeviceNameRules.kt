package dev.gnacho.netgrip.domain.sites

import dev.gnacho.netgrip.data.dto.BoardDto
import dev.gnacho.netgrip.i18n.tr

/**
 * Nombre visible del router (gnacho/netgrip#1496). Vive en el propio router,
 * no en la app: asi lo ven igual el panel, la flota y cualquier movil. Las
 * reglas copian las del servidor (modules.NormalizeDisplayName) para avisar
 * antes de mandar nada; el router valida igual.
 */
object DeviceNameRules {

    const val MAX_CHARS = 48

    /**
     * Nombre que se muestra: el visible si el router lo manda, si no el
     * hostname (routers sin esta funcion). Null si no trae ninguno.
     */
    fun effectiveName(board: BoardDto?): String? =
        board?.displayName?.trim()?.takeIf { it.isNotBlank() }
            ?: board?.hostname?.trim()?.takeIf { it.isNotBlank() }

    /**
     * Lo que pinta una fila de router en las listas: el nombre visible, debajo
     * la marca y el modelo de la placa ("Xiaomi AX9000") si ya se conocen, y
     * la direccion. Un router importado de la flota que aun no se ha abierto
     * no tiene modelo: sale con el nombre del nodo y la direccion.
     */
    fun listLines(device: SavedDevice): DeviceLines =
        DeviceLines(
            title = device.label,
            model = device.model.trim().takeIf { it.isNotBlank() },
            url = device.url,
        )

    /** Caracteres, no bytes ni unidades UTF-16: un emoji cuenta uno. */
    fun length(name: String): Int {
        val text = name.trim()
        var count = 0
        var i = 0
        while (i < text.length) {
            i += if (text[i].isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()) 2 else 1
            count++
        }
        return count
    }

    /** Error a mostrar o null si el router lo aceptara. Vacio es valido: vuelve al hostname. */
    fun error(name: String): String? {
        val text = name.trim()
        return when {
            length(text) > MAX_CHARS -> tr("Como máximo {0} caracteres.", MAX_CHARS)
            text.any { it.isISOControl() || it == ';' || it == '`' } ->
                tr("Quita los saltos de línea, el punto y coma y las comillas invertidas.")
            else -> null
        }
    }
}

/** Lineas de una fila de router: ver [DeviceNameRules.listLines]. */
data class DeviceLines(val title: String, val model: String?, val url: String)
