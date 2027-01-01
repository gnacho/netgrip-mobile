package dev.gnacho.netgrip.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.gnacho.netgrip.i18n.Lang
import dev.gnacho.netgrip.i18n.tr
import dev.gnacho.netgrip.presentation.SessionViewModel
import dev.gnacho.netgrip.ui.sites.SiteHeader
import dev.gnacho.netgrip.domain.update.AppBuild
import dev.gnacho.netgrip.ui.theme.ThemeMode

/**
 * Ajustes de la app (#162): lo que vale para todos los routers guardados y no
 * depende de que ninguno responda. Se abre desde la lista de redes y desde
 * los ajustes de un router; los de cada router se quedan en su pestana.
 */
@Composable
fun AppSettingsScreen(
    session: SessionViewModel,
    themeMode: ThemeMode,
    onThemeModeChange: (ThemeMode) -> Unit,
    language: Lang,
    onLanguageChange: (Lang) -> Unit,
    appBuild: AppBuild,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        SiteHeader(
            title = tr("Ajustes de la app"),
            subtitle = tr("Valen para todos los routers de este móvil"),
            onBack = onBack,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { AppearanceCard(themeMode, onThemeModeChange, language, onLanguageChange) }
            item { AppCard(appBuild) }
            item { PhoneLockCard(session) }
        }
    }
}
