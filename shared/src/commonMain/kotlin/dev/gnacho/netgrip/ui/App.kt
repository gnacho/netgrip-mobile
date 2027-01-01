package dev.gnacho.netgrip.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.gnacho.netgrip.core.storage.SecureStorage
import dev.gnacho.netgrip.i18n.I18n
import dev.gnacho.netgrip.i18n.LanguageController
import dev.gnacho.netgrip.discovery.RouterDiscovery
import dev.gnacho.netgrip.discovery.platformRouterDiscovery
import dev.gnacho.netgrip.discovery.platformRouterIdentityProbe
import dev.gnacho.netgrip.domain.update.AppBuild
import dev.gnacho.netgrip.presentation.SessionViewModel
import dev.gnacho.netgrip.session.DeviceUnlocker
import dev.gnacho.netgrip.session.OwnerAccess
import dev.gnacho.netgrip.session.OwnerVault
import dev.gnacho.netgrip.ui.login.LoginScreen
import dev.gnacho.netgrip.ui.login.PlatformBackHandler
import dev.gnacho.netgrip.ui.login.SessionDialogs
import dev.gnacho.netgrip.ui.common.LoadingBox
import dev.gnacho.netgrip.ui.shell.LocalAppInstaller
import dev.gnacho.netgrip.ui.shell.LocalUpdateChannel
import dev.gnacho.netgrip.presentation.StoredUpdateChannel
import dev.gnacho.netgrip.ui.shell.AppSettingsScreen
import dev.gnacho.netgrip.ui.shell.ShellScreen
import dev.gnacho.netgrip.domain.update.AppInstaller
import androidx.compose.runtime.CompositionLocalProvider
import dev.gnacho.netgrip.ui.sites.DevicesListScreen
import dev.gnacho.netgrip.ui.sites.NetworksListScreen
import dev.gnacho.netgrip.ui.sites.SiteLevel
import dev.gnacho.netgrip.ui.theme.NetGripLoginTheme
import dev.gnacho.netgrip.ui.theme.NetGripTheme
import dev.gnacho.netgrip.ui.theme.SystemBars
import dev.gnacho.netgrip.ui.theme.ThemeController
import dev.gnacho.netgrip.ui.theme.ThemeMode
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

@Composable
fun App(
    secureStorage: SecureStorage,
    platformBackHandler: PlatformBackHandler = { _, _ -> },
    routerDiscovery: RouterDiscovery = platformRouterDiscovery(),
    isLocalNetworkGranted: () -> Boolean = { true },
    requestLocalNetworkPermission: (callback: (Boolean) -> Unit) -> Unit = { callback ->
        callback(true)
    },
    /** Enlace netgrip://pair recibido por intent, si lo hay. */
    pairLink: String? = null,
    onPairLinkConsumed: () -> Unit = {},
    /** Version instalada de la app, la dice la plataforma al arrancar. */
    appBuild: AppBuild = AppBuild.UNKNOWN,
    /** Almacen del token de propietario atado al bloqueo del movil. */
    ownerVault: OwnerVault = OwnerVault.None,
    /** Dialogo de huella/PIN del movil; null donde no lo hay. */
    deviceUnlocker: DeviceUnlocker? = null,
    /** Descarga e instala actualizaciones de la app; null donde no se puede. */
    appInstaller: AppInstaller? = null,
) {
    // En el ViewModelStore de la plataforma (la Activity en Android): sobrevive
    // a una recreacion y su viewModelScope se cancela al cerrarse de verdad.
    val updateChannel = remember(secureStorage) { StoredUpdateChannel(secureStorage) }
    val sessionViewModel = viewModel {
        SessionViewModel(
            secureStorage,
            ownerAccess = OwnerAccess(secureStorage, ownerVault),
            identityProbe = platformRouterIdentityProbe(),
        )
    }
    // El dialogo del bloqueo vive en la Activity, que cambia al recrearse.
    DisposableEffect(sessionViewModel, deviceUnlocker) {
        sessionViewModel.bindUnlocker(deviceUnlocker)
        onDispose { sessionViewModel.bindUnlocker(null) }
    }
    // Pasar a segundo plano cierra el desbloqueo de los cambios.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, sessionViewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) sessionViewModel.onAppBackground()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // Antes de conectar con una direccion de la LAN la sesion pide el permiso
    // de red local con la API de callback de la plataforma. Se enlaza aqui y
    // no en la fabrica: el ViewModel sobrevive a la Activity que lo pide.
    DisposableEffect(sessionViewModel, isLocalNetworkGranted, requestLocalNetworkPermission) {
        sessionViewModel.bindLocalNetworkGate {
            if (isLocalNetworkGranted()) {
                true
            } else {
                suspendCancellableCoroutine { continuation ->
                    requestLocalNetworkPermission { granted ->
                        if (continuation.isActive) continuation.resume(granted)
                    }
                }
            }
        }
        onDispose { sessionViewModel.bindLocalNetworkGate(null) }
    }
    val scope = rememberCoroutineScope()
    val themeController = remember { ThemeController(secureStorage, scope) }
    val languageController = remember { LanguageController(secureStorage, scope) }
    // Tras una recreacion el ViewModel ya tiene las redes cargadas: no se
    // vuelve a restaurar la sesion (podria reabrir una recien cerrada).
    LaunchedEffect(sessionViewModel) {
        if (!sessionViewModel.sitesLoaded) sessionViewModel.autoRestore()
    }
    // Un enlace de emparejamiento llega por intent (o se pega en el login).
    // Se consume una vez: el enlace lleva un token y no se reutiliza. Por
    // intent no se empareja directamente: cualquier web puede abrir
    // netgrip://pair, asi que antes se ensena a donde va y se pide permiso.
    LaunchedEffect(pairLink) {
        if (!pairLink.isNullOrBlank()) {
            sessionViewModel.offerPairLink(pairLink)
            onPairLinkConsumed()
        }
    }
    LaunchedEffect(Unit) { themeController.load() }
    LaunchedEffect(Unit) { languageController.load() }

    val language = I18n.lang
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeController.mode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    SystemBars(darkTheme = dark)

    var level by remember { mutableStateOf<SiteLevel>(SiteLevel.Networks) }
    val sites = sessionViewModel.sites
    val loggedIn = sessionViewModel.loggedIn

    // Conectar con un dispositivo lleva a su configuracion; perder la sesion
    // devuelve a la lista de dispositivos de esa red.
    LaunchedEffect(loggedIn) {
        if (loggedIn) {
            level = SiteLevel.Device
        } else if (level is SiteLevel.Device) {
            val networkId = sessionViewModel.currentNetwork?.id
            level = if (networkId != null) SiteLevel.Devices(networkId) else SiteLevel.Networks
        }
    }

    // Confirmar un enlace o un certificado, o el error de un emparejamiento
    // por enlace, con cualquier pantalla delante.
    NetGripTheme(darkTheme = dark) { SessionDialogs(sessionViewModel) }

    when {
        !sessionViewModel.sitesLoaded -> NetGripTheme(darkTheme = dark) { LoadingBox() }
        !loggedIn && (sites.networks.isEmpty() || sessionViewModel.forceLogin) -> NetGripLoginTheme {
            LoginScreen(
                viewModel = sessionViewModel,
                initialUrl = sessionViewModel.pendingLoginUrl,
                platformBackHandler = platformBackHandler,
                routerDiscovery = routerDiscovery,
                isLocalNetworkGranted = isLocalNetworkGranted,
                requestLocalNetworkPermission = requestLocalNetworkPermission,
                language = language,
                onLanguageChange = { languageController.set(it) },
            )
        }
        loggedIn && level is SiteLevel.Device -> NetGripTheme(darkTheme = dark) {
            CompositionLocalProvider(
                LocalAppInstaller provides appInstaller,
                LocalUpdateChannel provides updateChannel,
            ) {
            ShellScreen(
                sessionViewModel = sessionViewModel,
                platformBackHandler = platformBackHandler,
                themeMode = themeController.mode,
                onThemeModeChange = { themeController.set(it) },
                language = language,
                onLanguageChange = { languageController.set(it) },
                appBuild = appBuild,
                onBack = {
                    val networkId = sessionViewModel.currentNetwork?.id
                    level = if (networkId != null) SiteLevel.Devices(networkId) else SiteLevel.Networks
                },
            )
            }
        }
        level is SiteLevel.AppSettings -> NetGripTheme(darkTheme = dark) {
            platformBackHandler(true) { level = SiteLevel.Networks }
            CompositionLocalProvider(
                LocalAppInstaller provides appInstaller,
                LocalUpdateChannel provides updateChannel,
            ) {
                AppSettingsScreen(
                    session = sessionViewModel,
                    themeMode = themeController.mode,
                    onThemeModeChange = { themeController.set(it) },
                    language = language,
                    onLanguageChange = { languageController.set(it) },
                    appBuild = appBuild,
                    onBack = { level = SiteLevel.Networks },
                )
            }
        }
        level is SiteLevel.Devices -> NetGripTheme(darkTheme = dark) {
            platformBackHandler(true) { level = SiteLevel.Networks }
            val networkId = (level as SiteLevel.Devices).networkId
            DevicesListScreen(
                viewModel = sessionViewModel,
                network = sites.network(networkId),
                onBack = { level = SiteLevel.Networks },
                onOpened = { level = SiteLevel.Device },
            )
        }
        else -> NetGripTheme(darkTheme = dark) {
            NetworksListScreen(
                viewModel = sessionViewModel,
                onOpen = { network -> level = SiteLevel.Devices(network.id) },
                onOpenAppSettings = { level = SiteLevel.AppSettings },
            )
        }
    }
}
