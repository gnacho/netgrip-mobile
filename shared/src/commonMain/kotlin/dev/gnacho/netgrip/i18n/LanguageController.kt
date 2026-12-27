package dev.gnacho.netgrip.i18n

import dev.gnacho.netgrip.core.storage.SecureStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Idioma del sistema del movil (codigo ISO 639-1), o null si no se sabe. */
expect fun systemLanguageCode(): String?

/** Idioma elegido por el usuario, persistido en el almacenamiento de la sesion. */
class LanguageController(
    private val storage: SecureStorage,
    private val scope: CoroutineScope,
) {

    /**
     * El guardado manda. Sin ninguno (instalacion nueva) se arranca en el
     * idioma del sistema si la app lo habla, y en ingles si no.
     */
    fun load() {
        scope.launch {
            val stored = runCatching { storage.read(KEY) }.getOrNull()
            I18n.set(Lang.initial(stored, runCatching { systemLanguageCode() }.getOrNull()))
        }
    }

    fun set(lang: Lang) {
        I18n.set(lang)
        scope.launch { runCatching { storage.save(KEY, lang.code) } }
    }

    private companion object {
        const val KEY = "ui.language"
    }
}
