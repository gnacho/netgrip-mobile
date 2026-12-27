package dev.gnacho.netgrip.i18n

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * La puerta de las traducciones (#146). Con quince idiomas, una cadena nueva
 * que solo se escribe en castellano y en ingles llega al usuario en ingles en
 * los otros trece sin que nada lo note. Este test lee el codigo de la app,
 * saca cada `tr("...")` y exige que este en todos los catalogos con los mismos
 * marcadores `{0}`. Tambien que todos los catalogos tengan las mismas claves
 * que el ingles y que ninguno sea, en su mayor parte, una copia del ingles.
 */
class CatalogGateTest {

    private val sourceDirs = listOf(
        File("src/commonMain/kotlin"),
        File("src/androidMain/kotlin"),
        File("src/iosMain/kotlin"),
        File("../androidApp/src/main"),
    )

    private val others = Lang.entries.filter { it != Lang.ES }

    private fun catalog(lang: Lang): Map<String, String> = requireNotNull(catalogFor(lang)) { lang.code }

    /** Cadenas de origen pasadas a `tr` como literal, con el fichero y la linea. */
    private fun usedStrings(): Map<String, String> {
        val used = linkedMapOf<String, String>()
        val files = sourceDirs.flatMap { dir -> dir.walk().filter { it.extension == "kt" }.toList() }
            .filterNot { it.path.contains("/i18n/") }
        assertTrue(files.size > 50, "se leen los fuentes desde ${File(".").absolutePath}")
        val call = Regex("""\btr\(\s*"((?:[^"\\\n]|\\.)*)"""")
        files.forEach { file ->
            val text = file.readText()
            call.findAll(text).forEach { match ->
                val line = text.substring(0, match.range.first).count { it == '\n' } + 1
                used.putIfAbsent(unescape(match.groupValues[1]), "${file.name}:$line")
            }
        }
        return used
    }

    private fun unescape(literal: String): String = Regex("""\\(.)""").replace(literal) { match ->
        when (val c = match.groupValues[1]) {
            "n" -> "\n"
            "t" -> "\t"
            else -> c
        }
    }

    private fun placeholders(text: String): List<String> = Regex("""\{\d+\}""").findAll(text).map { it.value }.sorted().toList()

    @Test
    fun every_string_in_the_code_is_in_every_catalog() {
        val used = usedStrings()
        assertTrue(used.size > 1000, "solo ${used.size} cadenas: el lector de tr() no esta leyendo el codigo")
        val missing = others.flatMap { lang ->
            used.filterKeys { it !in catalog(lang) }.map { (text, where) -> "${lang.code} $where: \"$text\"" }
        }
        assertTrue(
            missing.isEmpty(),
            "cadenas sin traducir (anadelas a los catalogos de i18n/, ver CONTRIBUTING):\n" +
                missing.take(40).joinToString("\n"),
        )
    }

    @Test
    fun every_catalog_has_the_keys_of_the_english_one() {
        val english = catalog(Lang.EN).keys
        val drift = others.filter { it != Lang.EN }.flatMap { lang ->
            val keys = catalog(lang).keys
            (english - keys).map { "${lang.code} falta: \"$it\"" } + (keys - english).map { "${lang.code} sobra: \"$it\"" }
        }
        assertTrue(drift.isEmpty(), drift.take(40).joinToString("\n"))
    }

    @Test
    fun placeholders_survive_the_translation() {
        val wrong = others.flatMap { lang ->
            catalog(lang).filter { (source, text) -> placeholders(source) != placeholders(text) }
                .map { (source, text) -> "${lang.code}: \"$source\" -> \"$text\"" }
        }
        assertTrue(wrong.isEmpty(), wrong.take(40).joinToString("\n"))
    }

    @Test
    fun no_catalog_uses_long_dashes() {
        val dashed = others.flatMap { lang ->
            catalog(lang).values.filter { '\u2014' in it || '\u2013' in it }.map { "${lang.code}: \"$it\"" }
        }
        assertTrue(dashed.isEmpty(), dashed.take(20).joinToString("\n"))
    }

    /**
     * Un catalogo copiado del ingles como relleno pasa todo lo anterior, porque
     * sus claves son perfectas, y ensena ingles a quien eligio otro idioma.
     * Los nombres propios y siglas (SSID, WireGuard...) son iguales en todos,
     * de ahi el margen.
     */
    @Test
    fun no_catalog_is_mostly_english() {
        val english = catalog(Lang.EN)
        others.filter { it != Lang.EN }.forEach { lang ->
            val entries = catalog(lang)
            val same = entries.count { (source, text) -> english[source] == text }
            val percent = 100.0 * same / entries.size.coerceAtLeast(1)
            assertTrue(percent <= 15.0, "${lang.code}: ${percent.toInt()} % igual al ingles")
        }
    }
}
