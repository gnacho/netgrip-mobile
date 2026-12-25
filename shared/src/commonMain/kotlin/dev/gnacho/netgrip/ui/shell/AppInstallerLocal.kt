package dev.gnacho.netgrip.ui.shell

import androidx.compose.runtime.staticCompositionLocalOf
import dev.gnacho.netgrip.domain.update.AppInstaller

/**
 * Instalador de actualizaciones de la plataforma (solo Android). Va por
 * CompositionLocal para no pasarlo a mano por cada pantalla hasta Ajustes.
 */
val LocalAppInstaller = staticCompositionLocalOf<AppInstaller?> { null }
