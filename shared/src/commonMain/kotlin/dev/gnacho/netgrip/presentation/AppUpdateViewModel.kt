package dev.gnacho.netgrip.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.gnacho.netgrip.data.api.AppReleaseSource
import dev.gnacho.netgrip.domain.update.AppBuild
import dev.gnacho.netgrip.domain.update.AppReleaseResult
import dev.gnacho.netgrip.domain.update.AppUpdateStatus
import dev.gnacho.netgrip.domain.update.isNewerVersion
import dev.gnacho.netgrip.i18n.tr
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Comprueba si hay una version mas nueva de la app publicada. Solo trabaja
 * cuando se pulsa el boton: ni al arrancar, ni al abrir Ajustes, ni en
 * segundo plano. La app no descarga ni instala nada, se limita a avisar y a
 * ofrecer la pagina de la release.
 */
class AppUpdateViewModel(
    private val build: AppBuild,
    private val source: AppReleaseSource,
) : ViewModel() {

    private val _status = MutableStateFlow<AppUpdateStatus>(AppUpdateStatus.Idle)
    val status: StateFlow<AppUpdateStatus> = _status.asStateFlow()

    fun check() {
        if (_status.value is AppUpdateStatus.Checking) return
        if (!build.known) {
            _status.value = AppUpdateStatus.Failed(
                tr("No se sabe qué versión lleva este móvil, así que no hay nada que comparar"),
            )
            return
        }
        _status.value = AppUpdateStatus.Checking
        viewModelScope.launch {
            _status.value = when (val result = source.latest()) {
                is AppReleaseResult.Ok -> {
                    val latest = result.release.version
                    if (isNewerVersion(latest, build.versionName)) {
                        AppUpdateStatus.Available(
                            version = latest,
                            pageUrl = result.release.pageUrl,
                            notes = result.release.notes,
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
    }
}
