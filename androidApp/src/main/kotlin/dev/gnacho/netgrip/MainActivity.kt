package dev.gnacho.netgrip

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import dev.gnacho.netgrip.core.storage.AndroidOwnerVault
import dev.gnacho.netgrip.core.storage.AndroidSecureStorage
import dev.gnacho.netgrip.discovery.AndroidRouterDiscovery
import dev.gnacho.netgrip.domain.update.AppBuild
import dev.gnacho.netgrip.i18n.tr
import dev.gnacho.netgrip.session.DeviceUnlocker
import dev.gnacho.netgrip.session.UnlockResult
import dev.gnacho.netgrip.ui.App
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

// FragmentActivity (que es una ComponentActivity) porque BiometricPrompt
// necesita su FragmentManager para el dialogo.
class MainActivity : FragmentActivity() {
    /** Quien espera la respuesta: descubrimiento y sesion pueden pedirlo a la vez. */
    private val permissionCallbacks = mutableListOf<(Boolean) -> Unit>()

    /**
     * Peticion del permiso de red local. Se registra como propiedad porque
     * debe existir antes de STARTED. Sustituye a onRequestPermissionsResult,
     * cuya variante de 4 argumentos solo la llama el sistema desde API 35.
     */
    private val localNetworkPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val waiting = permissionCallbacks.toList()
            permissionCallbacks.clear()
            waiting.forEach { it(granted) }
        }

    /** Pide el bloqueo del movil antes de un cambio en el router. */
    private val deviceUnlocker = DeviceUnlocker { title, subtitle ->
        withContext(Dispatchers.Main) { unlock(title, subtitle) }
    }

    /** Descarga e instala actualizaciones desde Ajustes, a peticion del usuario. */
    private val appInstaller by lazy { AndroidAppInstaller(this) }

    /** Enlace de emparejamiento pendiente de entregar a la app. */
    private var pairLink by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        val storage = AndroidSecureStorage(applicationContext)
        val ownerVault = AndroidOwnerVault(applicationContext)
        setContent {
            App(
                secureStorage = storage,
                routerDiscovery = AndroidRouterDiscovery(applicationContext),
                isLocalNetworkGranted = ::isLocalNetworkGranted,
                requestLocalNetworkPermission = ::requestLocalNetworkPermission,
                platformBackHandler = { enabled, onBack ->
                    BackHandler(enabled = enabled, onBack = onBack)
                },
                pairLink = pairLink,
                onPairLinkConsumed = { pairLink = null },
                appBuild = appBuild(),
                ownerVault = ownerVault,
                deviceUnlocker = deviceUnlocker,
                appInstaller = appInstaller,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** netgrip://pair?... llega como ACTION_VIEW desde el QR o el enlace. */
    private fun handleIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (!data.scheme.equals("netgrip", ignoreCase = true)) return
        if (!data.host.equals("pair", ignoreCase = true)) return
        pairLink = data.toString()
    }

    /**
     * Permiso de red local: solo existe y solo se exige desde Android 17
     * (API 37) con targetSdk 37. Por debajo el acceso a la LAN va implicito
     * con INTERNET y la documentacion pide no solicitarlo.
     */
    private fun isLocalNetworkGranted(): Boolean =
        Build.VERSION.SDK_INT < 37 ||
            checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED

    private fun requestLocalNetworkPermission(callback: (Boolean) -> Unit) {
        if (isLocalNetworkGranted()) {
            callback(true)
            return
        }
        permissionCallbacks += callback
        // Con una peticion en curso solo se espera su respuesta.
        if (permissionCallbacks.size == 1) {
            localNetworkPermissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
        }
    }

    /**
     * Huella o cara fuertes, o el PIN, patron o contrasena del movil. En API
     * 28-29 BIOMETRIC_STRONG con DEVICE_CREDENTIAL no esta admitido y se usa
     * BIOMETRIC_WEAK; la clave del Keystore sigue pidiendo una autenticacion
     * valida para descifrar.
     */
    private suspend fun unlock(title: String, subtitle: String): UnlockResult {
        val authenticators = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BIOMETRIC_STRONG or DEVICE_CREDENTIAL
        } else {
            BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        }
        when (BiometricManager.from(this).canAuthenticate(authenticators)) {
            BiometricManager.BIOMETRIC_SUCCESS -> Unit
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> return UnlockResult.NoLock
            else -> return UnlockResult.Failed(tr("El bloqueo del móvil no está disponible ahora mismo"))
        }
        return suspendCancellableCoroutine { continuation ->
            val prompt = BiometricPrompt(
                this,
                ContextCompat.getMainExecutor(this),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        if (continuation.isActive) continuation.resume(UnlockResult.Ok)
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        if (!continuation.isActive) return
                        continuation.resume(
                            when (errorCode) {
                                BiometricPrompt.ERROR_USER_CANCELED,
                                BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                                BiometricPrompt.ERROR_CANCELED,
                                -> UnlockResult.Cancelled
                                BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL -> UnlockResult.NoLock
                                else -> UnlockResult.Failed(errString.toString())
                            },
                        )
                    }
                },
            )
            continuation.invokeOnCancellation { prompt.cancelAuthentication() }
            prompt.authenticate(
                BiometricPrompt.PromptInfo.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setAllowedAuthenticators(authenticators)
                    .build(),
            )
        }
    }

    /**
     * Version instalada, leida del propio paquete en vez de BuildConfig.
     * `longVersionCode` solo existe desde API 28 y el minimo es 26, asi que
     * por debajo se usa el campo antiguo.
     */
    @Suppress("DEPRECATION")
    private fun appBuild(): AppBuild = try {
        val info = packageManager.getPackageInfo(packageName, 0)
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.longVersionCode
        } else {
            info.versionCode.toLong()
        }
        AppBuild(versionName = info.versionName.orEmpty(), versionCode = code)
    } catch (_: PackageManager.NameNotFoundException) {
        AppBuild.UNKNOWN
    }
}
