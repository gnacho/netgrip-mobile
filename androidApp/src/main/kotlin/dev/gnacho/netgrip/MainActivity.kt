package dev.gnacho.netgrip

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.gnacho.netgrip.core.storage.AndroidSecureStorage
import dev.gnacho.netgrip.discovery.AndroidRouterDiscovery
import dev.gnacho.netgrip.domain.update.AppBuild
import dev.gnacho.netgrip.ui.App

class MainActivity : ComponentActivity() {
    private var permissionCallback: ((Boolean) -> Unit)? = null

    /** Enlace de emparejamiento pendiente de entregar a la app. */
    private var pairLink by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        val storage = AndroidSecureStorage(applicationContext)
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

    private fun localNetworkPermission(): String =
        if (Build.VERSION.SDK_INT >= 37) {
            Manifest.permission.ACCESS_LOCAL_NETWORK
        } else {
            Manifest.permission.NEARBY_WIFI_DEVICES
        }

    private fun isLocalNetworkGranted(): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(localNetworkPermission()) == PackageManager.PERMISSION_GRANTED

    @Suppress("DEPRECATION")
    private fun requestLocalNetworkPermission(callback: (Boolean) -> Unit) {
        if (isLocalNetworkGranted()) {
            callback(true)
            return
        }
        permissionCallback = callback
        requestPermissions(arrayOf(localNetworkPermission()), LOCAL_NETWORK_REQUEST)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
        deviceId: Int,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults, deviceId)
        if (requestCode != LOCAL_NETWORK_REQUEST) return
        permissionCallback?.invoke(grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED)
        permissionCallback = null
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

    private companion object {
        const val LOCAL_NETWORK_REQUEST = 5141
    }
}
