package dev.gnacho.netgrip.i18n

import dev.gnacho.netgrip.core.storage.SecureStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Idioma elegido por el usuario, persistido en el almacenamiento de la sesion. */
class LanguageController(
    private val storage: SecureStorage,
    private val scope: CoroutineScope,
) {

    fun load() {
        scope.launch {
            I18n.set(Lang.parse(runCatching { storage.read(KEY) }.getOrNull()))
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
