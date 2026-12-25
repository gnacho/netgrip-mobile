package dev.gnacho.netgrip.domain.update

/**
 * Version instalada de esta app. La plataforma la rellena al arrancar
 * (en Android desde el PackageManager) y la pasa a la UI; sin ella la
 * tarjeta de Ajustes dice que no la sabe en vez de inventarsela.
 */
data class AppBuild(
    val versionName: String,
    val versionCode: Long,
) {
    val known: Boolean get() = versionName.isNotBlank()

    companion object {
        val UNKNOWN = AppBuild(versionName = "", versionCode = 0L)
    }
}

/** Una release publicada, reducida a lo que la app necesita ensenar. */
data class AppRelease(
    val version: String,
    val pageUrl: String,
    val notes: String,
    /** El APK adjunto a la release, si lo hay y sale de este repositorio. */
    val apk: ApkAsset? = null,
)

/**
 * APK publicado en una release. [sha256] es el digest que GitHub calcula para
 * cada adjunto (en minusculas, sin el prefijo `sha256:`); null si la API no
 * lo da. La firma se comprueba aparte, contra la de la app instalada.
 */
data class ApkAsset(
    val url: String,
    val sizeBytes: Long,
    val sha256: String?,
)

/**
 * Descarga e instala un APK de la app. Solo existe en Android; donde no hay
 * instalador la tarjeta ofrece la pagina de la release como hasta ahora.
 */
interface AppInstaller {
    /**
     * Descarga [apk], comprueba digest, paquete y firma, y abre el dialogo de
     * instalacion del sistema. [onProgress] recibe de 0 a 1, o null si no se
     * sabe el tamano; puede llamarse desde cualquier hilo.
     */
    suspend fun install(apk: ApkAsset, onProgress: (Float?) -> Unit): InstallOutcome
}

sealed interface InstallOutcome {
    /** El dialogo de Android esta pidiendo confirmacion al usuario. */
    data object AwaitingConfirmation : InstallOutcome

    /** Falta permitir "instalar apps desconocidas"; se ha abierto ese ajuste. */
    data object NeedsPermission : InstallOutcome

    data object DownloadFailed : InstallOutcome

    /** Lo descargado no coincide con el digest publicado. */
    data object DigestMismatch : InstallOutcome

    /** Otro paquete u otra clave de firma que la app instalada. */
    data object SignatureMismatch : InstallOutcome

    /** versionCode menor que el instalado: Android no deja bajar de version. */
    data object Older : InstallOutcome

    data class Failed(val detail: String) : InstallOutcome
}

/** Estado de la instalacion desde la app, aparte del de la comprobacion. */
sealed interface InstallState {
    data object Idle : InstallState

    data class Downloading(val progress: Float?) : InstallState

    data object AwaitingConfirmation : InstallState

    data object NeedsPermission : InstallState

    data class Failed(val reason: String) : InstallState
}

/** `sha256:<64 hex>` de la API de GitHub a hex en minusculas, o null. */
fun parseAssetDigest(raw: String?): String? {
    val value = raw?.trim()?.lowercase() ?: return null
    if (!value.startsWith("sha256:")) return null
    val hex = value.removePrefix("sha256:")
    return hex.takeIf { it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } }
}

/** Resultado de preguntar por la ultima release publicada. */
sealed interface AppReleaseResult {
    data class Ok(val release: AppRelease) : AppReleaseResult

    /** GitHub limita las peticiones anonimas por IP: 403 o 429. */
    data object RateLimited : AppReleaseResult

    /** Sin red, DNS caido o el movil solo ve la LAN del router. */
    data object Unreachable : AppReleaseResult

    /** Cualquier otra respuesta, con su codigo para poder contarlo. */
    data class Unexpected(val status: Int) : AppReleaseResult
}

/** Lo que la tarjeta de Ajustes pinta en cada momento. */
sealed interface AppUpdateStatus {
    data object Idle : AppUpdateStatus

    data object Checking : AppUpdateStatus

    data class UpToDate(val version: String) : AppUpdateStatus

    data class Available(
        val version: String,
        val pageUrl: String,
        val notes: String,
        val apk: ApkAsset? = null,
    ) : AppUpdateStatus

    data class Failed(val reason: String) : AppUpdateStatus
}

/**
 * Quita la "v" del tag y los espacios. `v0.9.0` y `0.9.0` son la misma
 * version: el tag del repo lleva prefijo y el versionName del APK no.
 */
fun normalizeVersion(raw: String): String =
    raw.trim().removePrefix("v").removePrefix("V").trim()

/**
 * Compara dos versiones por partes numericas, de forma que 0.10.0 gana a
 * 0.9.0 (comparar como texto diria lo contrario). Las partes que faltan
 * valen cero, asi que 1.0 y 1.0.0 empatan. Un sufijo de pre-release
 * (`0.9.0-rc1`) pierde contra la misma version final, como en semver.
 *
 * Devuelve <0 si [left] es anterior, 0 si son la misma y >0 si es posterior.
 */
fun compareAppVersions(left: String, right: String): Int {
    val leftParts = splitVersion(normalizeVersion(left))
    val rightParts = splitVersion(normalizeVersion(right))
    val numbers = maxOf(leftParts.numbers.size, rightParts.numbers.size)
    for (index in 0 until numbers) {
        val a = leftParts.numbers.getOrElse(index) { 0L }
        val b = rightParts.numbers.getOrElse(index) { 0L }
        if (a != b) return a.compareTo(b)
    }
    val leftPre = leftParts.preRelease
    val rightPre = rightParts.preRelease
    return when {
        leftPre == null && rightPre == null -> 0
        leftPre == null -> 1
        rightPre == null -> -1
        else -> comparePreRelease(leftPre, rightPre)
    }
}

/**
 * Compara sufijos de pre-release por trozos: los numeros como numeros, asi
 * que rc10 va despues de rc2. Como en semver, un trozo numerico pierde
 * contra uno de texto y, si todo coincide, el sufijo mas corto va antes.
 */
private fun comparePreRelease(left: String, right: String): Int {
    val a = preReleaseChunks(left)
    val b = preReleaseChunks(right)
    for (index in 0 until minOf(a.size, b.size)) {
        val x = a[index]
        val y = b[index]
        val xNumber = x.toLongOrNull()
        val yNumber = y.toLongOrNull()
        val result = when {
            xNumber != null && yNumber != null -> xNumber.compareTo(yNumber)
            xNumber != null -> -1
            yNumber != null -> 1
            else -> x.compareTo(y)
        }
        if (result != 0) return result
    }
    return a.size.compareTo(b.size)
}

/** "rc.10" y "rc10" dan los mismos trozos: ["rc", "10"]. */
private fun preReleaseChunks(value: String): List<String> =
    Regex("[0-9]+|[^0-9.\\-]+").findAll(value.lowercase()).map { it.value }.toList()

/**
 * True cuando [latest] es posterior a lo instalado. Una version instalada
 * desconocida o una respuesta sin numeros no cuenta como actualizacion:
 * vale mas callar que anunciar una version falsa.
 */
fun isNewerVersion(latest: String, installed: String): Boolean {
    if (normalizeVersion(latest).isBlank() || normalizeVersion(installed).isBlank()) return false
    if (splitVersion(normalizeVersion(latest)).numbers.isEmpty()) return false
    return compareAppVersions(latest, installed) > 0
}

/**
 * Primera linea util de las notas de una release, lista para pintar en una
 * tarjeta. Las notas son Markdown y pueden ocupar pantallas enteras: volcarlas
 * tal cual deja los asteriscos a la vista y empuja los botones fuera del
 * movil, asi que aqui se quedan en un titular.
 */
fun releaseHeadline(notes: String, limit: Int = HEADLINE_LIMIT): String {
    val linea = notes.lineSequence()
        .map { quitarMarcas(it) }
        .firstOrNull { it.isNotBlank() }
        ?: return ""
    if (linea.length <= limit) return linea
    val corte = linea.take(limit)
    val espacio = corte.lastIndexOf(' ')
    val recortado = if (espacio > limit / 2) corte.take(espacio) else corte
    return recortado.trimEnd().trimEnd(',', ';', ':', '.') + "..."
}

private const val HEADLINE_LIMIT = 140

/** Quita lo justo de Markdown para que no se vean los simbolos. */
private fun quitarMarcas(linea: String): String = linea
    .replace("**", "")
    .replace("__", "")
    .replace("`", "")
    .trim()
    .trimStart('#', '>', '-', '*', ' ')
    .trim()

private data class VersionParts(val numbers: List<Long>, val preRelease: String?)

private fun splitVersion(value: String): VersionParts {
    val core = value.substringBefore('-')
    val pre = value.substringAfter('-', missingDelimiterValue = "").takeIf { it.isNotBlank() }
    val numbers = core.split('.')
        .map { part -> part.takeWhile { it.isDigit() } }
        .takeWhile { it.isNotEmpty() }
        .map { it.toLong() }
    return VersionParts(numbers = numbers, preRelease = pre)
}
