package dev.gnacho.netgrip

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import dev.gnacho.netgrip.domain.update.ApkAsset
import dev.gnacho.netgrip.domain.update.AppInstaller
import dev.gnacho.netgrip.domain.update.InstallOutcome
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.coroutineContext

/**
 * Descarga el APK de una release y se lo pasa al instalador de Android con
 * una sesion de PackageInstaller. Antes de instalar comprueba:
 * - el digest SHA-256 que publica GitHub, si lo da;
 * - que el APK es de este mismo paquete;
 * - que lo firma la misma clave que la app instalada;
 * - que su versionCode no es menor (Android no deja bajar de version).
 *
 * La confirmacion final siempre la da el usuario en el dialogo del sistema.
 */
class AndroidAppInstaller(private val activity: Context) : AppInstaller {

    private val app: Context = activity.applicationContext

    override suspend fun install(apk: ApkAsset, onProgress: (Float?) -> Unit): InstallOutcome =
        withContext(Dispatchers.IO) {
            val pm = app.packageManager
            if (!pm.canRequestPackageInstalls()) {
                withContext(Dispatchers.Main) {
                    activity.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${app.packageName}"),
                        ),
                    )
                }
                return@withContext InstallOutcome.NeedsPermission
            }
            val dir = File(app.cacheDir, UPDATES_DIR).apply {
                mkdirs()
                listFiles()?.forEach { it.delete() }
            }
            val file = File(dir, "netgrip-update.apk")
            try {
                val digest = try {
                    download(apk, file, onProgress)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    return@withContext InstallOutcome.DownloadFailed
                }
                if (apk.sha256 != null && !digest.equals(apk.sha256, ignoreCase = true)) {
                    return@withContext InstallOutcome.DigestMismatch
                }
                checkArchive(pm, file)?.let { return@withContext it }
                commit(pm, file)
            } finally {
                file.delete()
            }
        }

    /** Descarga a [file] y devuelve el SHA-256 en hex calculado al vuelo. */
    private suspend fun download(apk: ApkAsset, file: File, onProgress: (Float?) -> Unit): String {
        val sha = MessageDigest.getInstance("SHA-256")
        val connection = (URL(apk.url).openConnection() as HttpURLConnection).apply {
            // GitHub redirige el adjunto a su CDN (HTTPS a HTTPS, que
            // HttpURLConnection sigue solo). La firma se comprueba despues.
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "netgrip-mobile")
        }
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                error("HTTP ${connection.responseCode}")
            }
            val total = connection.contentLengthLong.takeIf { it > 0 } ?: apk.sizeBytes.takeIf { it > 0 }
            if (total != null && total > MAX_APK_BYTES) error("too large")
            var read = 0L
            var lastStep = -1
            onProgress(if (total != null) 0f else null)
            connection.inputStream.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        sha.update(buffer, 0, n)
                        read += n
                        if (read > MAX_APK_BYTES) error("too large")
                        if (total != null) {
                            val step = (read * 100 / total).toInt()
                            if (step != lastStep) {
                                lastStep = step
                                onProgress((read.toFloat() / total).coerceAtMost(1f))
                            }
                        }
                    }
                }
            }
            if (total != null && read != total) error("truncated")
        } finally {
            connection.disconnect()
        }
        return sha.digest().joinToString("") { "%02x".format(it) }
    }

    /** null si el APK se puede instalar; si no, el motivo. */
    private fun checkArchive(pm: PackageManager, file: File): InstallOutcome? {
        val flags = signingFlags()
        val archive = pm.getPackageArchiveInfo(file.path, flags)
            ?: return InstallOutcome.Failed("not a valid APK")
        if (archive.packageName != app.packageName) return InstallOutcome.SignatureMismatch
        val installed = pm.getPackageInfo(app.packageName, flags)
        val newSigners = signers(archive)
        if (newSigners.isEmpty() || newSigners != signers(installed)) {
            return InstallOutcome.SignatureMismatch
        }
        if (versionCode(archive) < versionCode(installed)) return InstallOutcome.Older
        return null
    }

    private suspend fun commit(pm: PackageManager, file: File): InstallOutcome {
        val installer = pm.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(app.packageName)
        }
        val sessionId = installer.createSession(params)
        val action = "${app.packageName}.INSTALL_STATUS.$sessionId"
        val status = CompletableDeferred<InstallOutcome>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (val code = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                        val confirm = confirmIntent(intent)
                        if (confirm == null) {
                            status.complete(InstallOutcome.Failed("no confirmation dialog"))
                        } else {
                            activity.startActivity(confirm)
                            status.complete(InstallOutcome.AwaitingConfirmation)
                        }
                    }
                    PackageInstaller.STATUS_SUCCESS -> status.complete(InstallOutcome.AwaitingConfirmation)
                    else -> status.complete(
                        InstallOutcome.Failed(
                            intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "status $code",
                        ),
                    )
                }
            }
        }
        ContextCompat.registerReceiver(app, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
        try {
            installer.openSession(sessionId).use { session ->
                file.inputStream().use { input ->
                    session.openWrite("base.apk", 0, file.length()).use { output ->
                        input.copyTo(output)
                        session.fsync(output)
                    }
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                val pending = PendingIntent.getBroadcast(
                    app,
                    sessionId,
                    Intent(action).setPackage(app.packageName),
                    flags,
                )
                session.commit(pending.intentSender)
            }
            return withTimeoutOrNull(STATUS_TIMEOUT_MS) { status.await() }
                ?: InstallOutcome.Failed("no answer from the installer")
        } catch (cancellation: CancellationException) {
            runCatching { installer.abandonSession(sessionId) }
            throw cancellation
        } catch (error: Exception) {
            runCatching { installer.abandonSession(sessionId) }
            return InstallOutcome.Failed(error.message ?: error.javaClass.simpleName)
        } finally {
            runCatching { app.unregisterReceiver(receiver) }
        }
    }

    @Suppress("DEPRECATION")
    private fun confirmIntent(intent: Intent): Intent? =
        if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        } else {
            intent.getParcelableExtra(Intent.EXTRA_INTENT)
        }

    @Suppress("DEPRECATION")
    private fun signingFlags(): Int =
        if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

    /** SHA-256 de los certificados que firman el contenido del paquete. */
    @Suppress("DEPRECATION")
    private fun signers(info: PackageInfo): Set<String> {
        val certificates = if (Build.VERSION.SDK_INT >= 28) {
            info.signingInfo?.apkContentsSigners
        } else {
            info.signatures
        } ?: return emptySet()
        return certificates.map { signature ->
            MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())
                .joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    @Suppress("DEPRECATION")
    private fun versionCode(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()

    private companion object {
        const val UPDATES_DIR = "updates"
        const val MAX_APK_BYTES = 200L * 1024 * 1024
        const val STATUS_TIMEOUT_MS = 60_000L
    }
}
