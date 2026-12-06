package dev.gnacho.netgrip.i18n

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Idioma de la interfaz. Las cadenas de origen estan escritas en castellano. */
enum class Lang(val code: String) {
    ES("es"),
    EN("en"),
    ;

    companion object {
        fun parse(value: String?): Lang = entries.firstOrNull { it.code == value } ?: ES
    }
}

/**
 * Idioma activo. `tr` lee este estado, asi que un cambio de idioma vuelve a
 * pedir las cadenas a cualquier composable que las pinte.
 */
object I18n {
    var lang by mutableStateOf(Lang.ES)
        private set

    fun set(value: Lang) {
        lang = value
    }
}

/**
 * Traduce una cadena de origen y sustituye `{0}`, `{1}`... por sus argumentos.
 * Si falta una traduccion se devuelve el castellano, nunca una clave vacia.
 */
fun tr(text: String, vararg args: Any?): String {
    val template = if (I18n.lang == Lang.EN) EnStrings[text] ?: text else text
    if (args.isEmpty()) return template
    var out = template
    args.forEachIndexed { index, arg ->
        out = out.replace("{$index}", arg?.toString().orEmpty())
    }
    return out
}
