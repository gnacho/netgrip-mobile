package dev.gnacho.netgrip.ui.shell

import androidx.compose.runtime.staticCompositionLocalOf
import dev.gnacho.netgrip.domain.update.AppInstaller
import dev.gnacho.netgrip.presentation.UpdateChannelStore

/**
 * Instalador de actualizaciones de la plataforma (solo Android). Va por
 * CompositionLocal para no pasarlo a mano por cada pantalla hasta Ajustes.
 */
val LocalAppInstaller = staticCompositionLocalOf<AppInstaller?> { null }

/** Donde se guarda si se quieren tambien las versiones de prueba. */
val LocalUpdateChannel = staticCompositionLocalOf<UpdateChannelStore?> { null }
