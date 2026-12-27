package dev.gnacho.netgrip.i18n

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Una frase partida en dos o tres `tr(...)` unidos con `+` se lee bien en
 * castellano y en ingles porque comparten el orden de las palabras, pero no
 * en el resto de los quince idiomas: el verbo se mueve y la frase pegada
 * suena forzada o queda mal formada (#148). Este test falla si vuelve a
 * aparecer ese patron, con el fichero y la linea donde empieza.
 */
class NoSplitSentencesTest {

    private val sourceDirs = listOf(
        File("src/commonMain/kotlin"),
        File("src/androidMain/kotlin"),
        File("src/iosMain/kotlin"),
        File("../androidApp/src/main"),
    )

    @Test
    fun no_tr_call_is_concatenated_with_another_string() {
        // Solo marca tr(...) seguido de otro tr(...): una traduccion literal
        // pegada a otra. No marca tr("etiqueta: ") + <lista o valor calculado
        // en tiempo de ejecucion>, que es un patron "etiqueta + valor" valido.
        val pattern = Regex("""tr\(\s*"(?:[^"\\]|\\.)*"\s*\)\s*\+\s*tr\(""")
        val files = sourceDirs.flatMap { dir -> dir.walk().filter { it.extension == "kt" }.toList() }
            .filterNot { it.path.contains("/i18n/") }
        assertTrue(files.size > 50, "se leen los fuentes desde ${File(".").absolutePath}")
        val hits = files.flatMap { file ->
            val text = file.readText()
            pattern.findAll(text).map { match ->
                val line = text.substring(0, match.range.first).count { it == '\n' } + 1
                "${file.name}:$line"
            }
        }
        assertTrue(
            hits.isEmpty(),
            "cadena partida con '+' (traduce la frase entera en los 15 catalogos en vez de concatenar fragmentos):\n" +
                hits.joinToString("\n"),
        )
    }
}
