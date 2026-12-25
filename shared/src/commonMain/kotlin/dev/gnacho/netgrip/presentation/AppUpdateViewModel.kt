package dev.gnacho.netgrip.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.gnacho.netgrip.data.api.AppReleaseSource
import dev.gnacho.netgrip.domain.update.AppBuild
import dev.gnacho.netgrip.domain.update.AppInstaller
import dev.gnacho.netgrip.domain.update.AppReleaseResult
import dev.gnacho.netgrip.domain.update.AppUpdateStatus
import dev.gnacho.netgrip.domain.update.InstallOutcome
import dev.gnacho.netgrip.domain.update.InstallState
import dev.gnacho.netgrip.domain.update.isNewerVersion
import dev.gnacho.netgrip.i18n.tr
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Comprueba si hay una version mas nueva de la app publicada. Solo trabaja
 * cuando se pulsa el boton: ni al arrancar, ni al abrir Ajustes, ni en
 * segundo plano. Con un [installer] (Android) descarga e instala el APK
 * cuando el usuario lo pide; sin el, solo ofrece la pagina de la release.
 */
class AppUpdateViewModel(
    private val build: AppBuild,
    private val source: AppReleaseSource,
    private val installer: AppInstaller? = null,
    private val channel: UpdateChannelStore? = null,
) : ViewModel() {

    private val _status = MutableStateFlow<AppUpdateStatus>(AppUpdateStatus.Idle)
    val status: StateFlow<AppUpdateStatus> = _status.asStateFlow()

    private val _preReleases = MutableStateFlow(false)

    /** Canal de pruebas: la comprobacion cuenta tambien las pre-releases. */
    val preReleases: StateFlow<Boolean> = _preReleases.asStateFlow()

    init {
        channel?.let { store -> viewModelScope.launch { _preReleases.value = store.includePreReleases() } }
    }

    /** Cambia de canal; el resultado anterior ya no vale y se borra. */
    fun setPreReleases(value: Boolean) {
        if (_preReleases.value == value) return
        _preReleases.value = value
        if (_status.value !is AppUpdateStatus.Checking) reset()
        channel?.let { store -> viewModelScope.launch { store.setIncludePreReleases(value) } }
    }

    private val _install = MutableStateFlow<InstallState>(InstallState.Idle)
    val install: StateFlow<InstallState> = _install.asStateFlow()

    /** Si la tarjeta puede ofrecer "Instalar": hay instalador y un APK publicado. */
    val canInstall: Boolean
        get() = installer != null && (_status.value as? AppUpdateStatus.Available)?.apk != null

    /** Descarga e instala la version disponible. Solo a peticion del usuario. */
    fun installUpdate() {
        val installer = installer ?: return
        val apk = (_status.value as? AppUpdateStatus.Available)?.apk ?: return
        if (_install.value is InstallState.Downloading) return
        _install.value = InstallState.Downloading(null)
        viewModelScope.launch {
            val outcome = installer.install(apk) { progress ->
                if (_install.value is InstallState.Downloading) {
                    _install.value = InstallState.Downloading(progress?.coerceIn(0f, 1f))
                }
            }
            _install.value = when (outcome) {
                InstallOutcome.AwaitingConfirmation -> InstallState.AwaitingConfirmation
                InstallOutcome.NeedsPermission -> InstallState.NeedsPermission
                InstallOutcome.DownloadFailed -> InstallState.Failed(
                    tr("No se ha podido descargar el APK. Comprueba la conexión y vuelve a intentarlo."),
                )
                InstallOutcome.DigestMismatch -> InstallState.Failed(
                    tr("El APK descargado no coincide con el publicado. No se instala."),
                )
                InstallOutcome.SignatureMismatch -> InstallState.Failed(
                    tr("El APK no está firmado con la misma clave que esta app. No se instala."),
                )
                InstallOutcome.Older -> InstallState.Failed(
                    tr("El APK publicado es anterior a la versión instalada. No se instala."),
                )
                is InstallOutcome.Failed -> InstallState.Failed(
                    tr("Android no ha podido preparar la instalación: {0}", outcome.detail),
                )
            }
        }
    }

    fun check() {
        if (_status.value is AppUpdateStatus.Checking) return
        if (!build.known) {
            _status.value = AppUpdateStatus.Failed(
                tr("No se sabe qué versión lleva este móvil, así que no hay nada que comparar"),
            )
            return
        }
        _status.value = AppUpdateStatus.Checking
        _install.value = InstallState.Idle
        viewModelScope.launch {
            _status.value = when (val result = source.latest(_preReleases.value)) {
                is AppReleaseResult.Ok -> {
                    val latest = result.release.version
                    if (isNewerVersion(latest, build.versionName)) {
                        AppUpdateStatus.Available(
                            version = latest,
                            pageUrl = result.release.pageUrl,
                            notes = result.release.notes,
                            apk = result.release.apk,
                        )
                    } else {
                        AppUpdateStatus.UpToDate(build.versionName)
                    }
                }
                AppReleaseResult.RateLimited -> AppUpdateStatus.Failed(
                    tr("GitHub ha limitado las consultas desde esta red. Inténtalo dentro de un rato."),
                )
                AppReleaseResult.Unreachable -> AppUpdateStatus.Failed(
                    tr("No se ha podido llegar a GitHub. Comprueba que este móvil tiene salida a Internet."),
                )
                is AppReleaseResult.Unexpected -> AppUpdateStatus.Failed(
                    tr("GitHub ha respondido algo inesperado (código {0}).", result.status),
                )
            }
        }
    }

    /** Vuelve al estado inicial, por ejemplo al cambiar de dispositivo. */
    fun reset() {
        _status.value = AppUpdateStatus.Idle
        _install.value = InstallState.Idle
    }
}
