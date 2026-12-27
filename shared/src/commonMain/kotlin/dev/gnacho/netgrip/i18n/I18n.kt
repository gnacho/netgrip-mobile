package dev.gnacho.netgrip.i18n

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Idioma de la interfaz. Las cadenas de origen estan escritas en castellano.
 *
 * Es la misma lista que el panel web (gnacho/netgrip#1576,
 * app/src/locales/langs.ts), en el mismo orden, para que la app y el panel
 * hablen los mismos idiomas (#146). [nativeName] va escrito en el propio
 * idioma, que es lo que busca quien no entiende el actual. [decimalComma] es el
 * separador decimal del locale del panel (de-DE, pt-PT, hi-IN...).
 */
enum class Lang(val code: String, val nativeName: String, val decimalComma: Boolean) {
    EN("en", "English", false),
    DE("de", "Deutsch", true),
    ES("es", "Español", true),
    FR("fr", "Français", true),
    ID("id", "Bahasa Indonesia", true),
    IT("it", "Italiano", true),
    PT("pt", "Português", true),
    TR("tr", "Türkçe", true),
    VI("vi", "Tiếng Việt", true),
    RU("ru", "Русский", true),
    ZH("zh", "中文", false),
    JA("ja", "日本語", false),
    KO("ko", "한국어", false),
    HI("hi", "हिन्दी", false),
    BN("bn", "বাংলা", false),
    ;

    companion object {
        /** El idioma guardado, o null si no hay ninguno o no es de la lista. */
        fun fromCode(value: String?): Lang? {
            val code = value?.trim()?.lowercase()?.substringBefore('-')?.substringBefore('_') ?: return null
            return entries.firstOrNull { it.code == code }
        }

        fun parse(value: String?): Lang = fromCode(value) ?: ES

        /**
         * El idioma con el que arranca una instalacion nueva: el del sistema si
         * la app lo habla y, si no, ingles, que es la traduccion mas leida.
         */
        fun initial(stored: String?, system: String?): Lang = fromCode(stored) ?: fromCode(system) ?: EN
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
 * Si falta una traduccion se devuelve la inglesa, y si tampoco esta, el
 * castellano: nunca una clave vacia.
 */
fun tr(text: String, vararg args: Any?): String {
    val lang = I18n.lang
    val template = if (lang == Lang.ES) text else lookup(text, catalogFor(lang), EnStrings)
    if (args.isEmpty()) return template
    var out = template
    args.forEachIndexed { index, arg ->
        out = out.replace("{$index}", arg?.toString().orEmpty())
    }
    return out
}

/** La traduccion de [text] en [catalog], o la inglesa, o el propio origen. */
internal fun lookup(text: String, catalog: Map<String, String>?, english: Map<String, String>): String =
    catalog?.get(text) ?: english[text] ?: text
