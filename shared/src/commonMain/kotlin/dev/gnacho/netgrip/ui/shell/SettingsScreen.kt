package dev.gnacho.netgrip.ui.shell

import androidx.compose.material3.LinearProgressIndicator

import dev.gnacho.netgrip.domain.update.InstallState

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.gnacho.netgrip.ui.sites.DeviceNameDialog
import dev.gnacho.netgrip.core.network.platformEngine
import dev.gnacho.netgrip.data.api.GitHubReleaseSource
import dev.gnacho.netgrip.data.dto.AccessDto
import dev.gnacho.netgrip.data.dto.ChangeJournalDto
import dev.gnacho.netgrip.data.dto.EmailSetRequest
import dev.gnacho.netgrip.data.dto.ExternalCandidateDto
import dev.gnacho.netgrip.data.dto.BoardDto
import dev.gnacho.netgrip.data.dto.Ipv6Dto
import dev.gnacho.netgrip.data.dto.KernelCveDto
import dev.gnacho.netgrip.data.dto.ReleaseSupportDto
import dev.gnacho.netgrip.data.dto.TimeDto
import dev.gnacho.netgrip.data.dto.MdnsDto
import dev.gnacho.netgrip.data.dto.ModeDto
import dev.gnacho.netgrip.data.dto.SelfUpdateDto
import dev.gnacho.netgrip.data.dto.NtfyDto
import dev.gnacho.netgrip.data.dto.SelfUpdateScheduleDto
import dev.gnacho.netgrip.data.dto.TelegramDto
import dev.gnacho.netgrip.domain.advisories.AdvisoryRules
import dev.gnacho.netgrip.domain.advisories.KernelVerdict
import dev.gnacho.netgrip.domain.advisories.ReleaseVerdict
import dev.gnacho.netgrip.domain.changes.ChangeRules
import dev.gnacho.netgrip.domain.format.Formats
import dev.gnacho.netgrip.domain.sites.SavedDevice
import dev.gnacho.netgrip.domain.sites.SiteRules
import dev.gnacho.netgrip.domain.sites.TransportRules
import dev.gnacho.netgrip.ui.login.CleartextExternalWarning
import dev.gnacho.netgrip.domain.update.AppBuild
import dev.gnacho.netgrip.domain.update.AppUpdateStatus
import dev.gnacho.netgrip.domain.update.releaseHeadline
import dev.gnacho.netgrip.i18n.Lang
import dev.gnacho.netgrip.data.dto.UpdateCheckDto
import dev.gnacho.netgrip.presentation.AppUpdateViewModel
import dev.gnacho.netgrip.presentation.ConnectResult
import dev.gnacho.netgrip.presentation.DeviceAccess
import dev.gnacho.netgrip.presentation.SessionViewModel
import dev.gnacho.netgrip.presentation.SettingsState
import dev.gnacho.netgrip.presentation.ShellViewModel
import dev.gnacho.netgrip.ui.common.LanguagePicker
import dev.gnacho.netgrip.ui.common.Banner
import dev.gnacho.netgrip.ui.common.CardDivider
import dev.gnacho.netgrip.ui.common.ErrorBox
import dev.gnacho.netgrip.ui.common.IconTile
import dev.gnacho.netgrip.ui.common.InfoRow
import dev.gnacho.netgrip.ui.common.InlineWarning
import dev.gnacho.netgrip.ui.common.LoadingBox
import dev.gnacho.netgrip.ui.common.NetGripCard
import dev.gnacho.netgrip.ui.common.NetGripIcons
import dev.gnacho.netgrip.ui.common.Pill
import dev.gnacho.netgrip.ui.common.ToggleRow
import dev.gnacho.netgrip.ui.common.SegmentedControl
import dev.gnacho.netgrip.ui.common.Tone
import dev.gnacho.netgrip.ui.common.PasswordVisibilityToggle
import dev.gnacho.netgrip.ui.common.passwordTransformation
import dev.gnacho.netgrip.ui.common.rememberPasswordVisible
import dev.gnacho.netgrip.ui.theme.MonoStyle
import dev.gnacho.netgrip.ui.theme.MonoStyle
import dev.gnacho.netgrip.ui.theme.ThemeMode
import dev.gnacho.netgrip.ui.theme.netGrip
import dev.gnacho.netgrip.i18n.tr

@Composable
fun SettingsScreen(
    viewModel: ShellViewModel,
    session: SessionViewModel,
    baseUrl: String?,
    onLogout: () -> Unit,
    onOpenAppSettings: () -> Unit = {},
) {
    val state by viewModel.settings.collectAsState()
    val confirmWindow by viewModel.confirmWindow.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { viewModel.ensureSettings() }

    // Los errores se pintan en su tarjeta o en su dialogo, donde el usuario
    // puede corregirlos: el snackbar solo confirma acciones.
    val feedback = state.actionMessage
    LaunchedEffect(feedback) {
        if (feedback != null) {
            snackbarHostState.showSnackbar(feedback)
            viewModel.clearSettingsFeedback()
        }
    }

    when {
        state.loading && !state.loaded -> LoadingBox()
        state.error != null && state.board == null && state.access == null ->
            ErrorBox(state.error!!) { viewModel.loadSettings() }
        else -> Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Banner(
                    text = tr("Desde la app se cambian los clientes, el WiFi, la hora, mDNS, IPv6 y las luces. El resto de ajustes, desde el panel web de NetGrip."),
                    tone = Tone.ACCENT,
                    icon = NetGripIcons.Info,
                )
            }
            state.error?.let { message -> item { InlineWarning(message) } }
            confirmWindow?.let { pending ->
                item {
                    PendingConfirmCard(
                        pending = pending,
                        onKeep = viewModel::keepPendingChanges,
                        onRevert = viewModel::revertPendingChanges,
                    )
                }
            }
            item { AppSettingsLinkCard(onOpenAppSettings) }
            item { DeviceCard(state.board) }
            item { AppDeviceCard(session, baseUrl) }
            item { WriteProtectionCard(session) }
            item { ModeCard(state.mode) }
            item { AccessCard(state.access) }
            item {
                TimeCard(
                    time = state.time,
                    busy = state.preferenceBusy,
                    onSave = viewModel::saveTime,
                )
            }
            item {
                MdnsCard(
                    mdns = state.mdns,
                    busy = state.preferenceBusy,
                    onChange = viewModel::setMdnsEnabled,
                )
            }
            item {
                Ipv6Card(
                    ipv6 = state.ipv6,
                    busy = state.preferenceBusy,
                    onChange = viewModel::setIpv6Enabled,
                )
            }
            state.rebooting.takeIf { it }?.let { _ ->
                item {
                    Banner(
                        state.updateProgress
                            ?: tr("El router se está reiniciando. La app espera a que vuelva; no hace falta reintentar."),
                        Tone.WARN,
                        icon = NetGripIcons.Refresh,
                    )
                }
            }
            item { AdvisoriesCard(state.kernelCve, state.releaseSupport) }
            item {
                ChangesCard(
                    journal = state.changes,
                    busy = state.actionBusy,
                    blocked = confirmWindow != null,
                    onUndo = viewModel::undoChange,
                )
            }
            item { FirmwareCard(state.firmware, state.actionBusy) { viewModel.installFirmware() } }
            item {
                NotificationsCard(
                    state = state,
                    onSaveTelegram = viewModel::saveTelegram,
                    onTestTelegram = viewModel::testTelegram,
                    onSaveNtfy = viewModel::saveNtfy,
                    onTestNtfy = viewModel::testNtfy,
                )
            }
            item {
                EmailCard(
                    state = state,
                    onSave = viewModel::saveEmail,
                    onTest = viewModel::testEmail,
                )
            }
            item {
                UpdateCard(
                    update = state.selfUpdate,
                    busy = state.actionBusy,
                    schedule = state.selfUpdateSchedule,
                    scheduleSaving = state.scheduleSaving,
                    onUpdate = viewModel::updateNetGrip,
                    onSchedule = viewModel::saveSelfUpdateSchedule,
                )
            }
            item {
                SystemActionsCard(
                    state = state,
                    onReboot = viewModel::rebootRouter,
                    onChangePassword = viewModel::changePassword,
                    onClearFeedback = viewModel::clearSettingsFeedback,
                )
            }
            item { ConnectionCard(baseUrl, onLogout) }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
        )
        }
    }
}

@Composable
internal fun AppearanceCard(
    themeMode: ThemeMode,
    onChange: (ThemeMode) -> Unit,
    language: Lang,
    onLanguageChange: (Lang) -> Unit,
) {
    NetGripCard(
        title = tr("Apariencia"),
        icon = NetGripIcons.Sun,
        iconTone = Tone.VIOLET,
    ) {
        // Tema e idioma en la misma fila (#164). El control segmentado se
        // ajusta a su texto: sus segmentos no se estiran, asi que a todo el
        // ancho dejaba la capsula vacia tras "Oscuro". Si no caben (pantalla
        // estrecha, traduccion larga) el idioma baja a la linea siguiente.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            SegmentedControl(
                options = listOf(
                    ThemeMode.SYSTEM to tr("Auto"),
                    ThemeMode.LIGHT to tr("Claro"),
                    ThemeMode.DARK to tr("Oscuro"),
                ),
                selected = themeMode,
                onSelect = onChange,
            )
            LanguagePicker(
                selected = language,
                onSelect = onLanguageChange,
            )
        }
    }
}

/**
 * La app en si: que version lleva este movil y si hay una mas nueva
 * publicada. La consulta a GitHub sale solo al pulsar el boton y la app no
 * descarga ni instala el APK: abre la pagina de la version y la instalacion
 * la decide quien tiene el movil en la mano.
 */
@Composable
internal fun AppCard(build: AppBuild) {
    val uriHandler = LocalUriHandler.current
    // En el ViewModelStore y no con remember: la tarjeta vive en un
    // LazyColumn y sale de la composicion al desplazarse, lo que perdia el
    // resultado de la comprobacion y creaba otro cliente HTTP.
    val installer = LocalAppInstaller.current
    val channel = LocalUpdateChannel.current
    val viewModel = viewModel(key = "app-update:${build.versionName}:${build.versionCode}") {
        val source = GitHubReleaseSource(platformEngine())
        AppUpdateViewModel(build, source, installer, channel).also { it.addCloseable(source) }
    }
    val preReleases by viewModel.preReleases.collectAsState()
    val status by viewModel.status.collectAsState()
    val installState by viewModel.install.collectAsState()
    val current = status
    val installing = installState

    NetGripCard(
        title = "NetGrip Mobile",
        subtitle = if (build.known) null else tr("Versión desconocida"),
        icon = NetGripIcons.DevicePhone,
        iconTone = Tone.ACCENT,
    ) {
        InfoRow(
            tr("Versión instalada"),
            if (build.known) build.versionName else tr("Sin dato"),
            mono = true,
        )
        InfoRow(
            tr("Compilación"),
            if (build.versionCode > 0L) build.versionCode.toString() else tr("Sin dato"),
            mono = true,
        )
        Spacer(Modifier.size(10.dp))
        when (current) {
            // El boton ya dice que hace; sin estado no hace falta texto (#166).
            AppUpdateStatus.Idle -> Unit
            AppUpdateStatus.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    tr("Preguntando a GitHub"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            is AppUpdateStatus.UpToDate -> Pill(tr("Al día"), Tone.SUCCESS)
            is AppUpdateStatus.Available -> {
                Pill(tr("Hay una versión nueva"), Tone.WARN)
                Spacer(Modifier.size(6.dp))
                InfoRow(tr("Última publicada"), current.version, mono = true)
                releaseHeadline(current.notes).takeIf { it.isNotBlank() }?.let { titular ->
                    Spacer(Modifier.size(6.dp))
                    Text(
                        titular,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.size(6.dp))
                if (viewModel.canInstall) {
                    InstallProgress(installing)
                } else {
                    Text(
                        tr("La app no instala nada: abre la página de la versión y el APK se instala a mano."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            is AppUpdateStatus.Failed -> {
                Pill(tr("Error al comprobar"), Tone.WARN)
                Spacer(Modifier.size(6.dp))
                Text(
                    current.reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.size(10.dp))
        ToggleRow(
            title = tr("Canal de pruebas"),
            subtitle = tr("Versiones de prueba, pueden tener fallos"),
            checked = preReleases,
            onChange = { viewModel.setPreReleases(it) },
            enabled = current !is AppUpdateStatus.Checking,
        )
        Spacer(Modifier.size(10.dp))
        OutlinedButton(
            onClick = { viewModel.check() },
            enabled = current !is AppUpdateStatus.Checking,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(NetGripIcons.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(tr("Buscar actualizaciones"))
        }
        if (current is AppUpdateStatus.Available) {
            if (viewModel.canInstall) {
                Spacer(Modifier.size(8.dp))
                Button(
                    onClick = { viewModel.installUpdate() },
                    enabled = installing !is InstallState.Downloading,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) { Text(tr("Instalar la versión {0}", current.version)) }
                Spacer(Modifier.size(8.dp))
                OutlinedButton(
                    onClick = { uriHandler.openUri(current.pageUrl) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) { Text(tr("Ver la versión {0}", current.version)) }
            } else {
                Spacer(Modifier.size(8.dp))
                Button(
                    onClick = { uriHandler.openUri(current.pageUrl) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) { Text(tr("Ver la versión {0}", current.version)) }
            }
        }
    }
}

/** Texto y barra del estado de la instalacion desde la app. */
@Composable
private fun InstallProgress(state: InstallState) {
    val hint: String
    when (state) {
        InstallState.Idle -> hint = tr("Se descarga el APK de GitHub, se comprueba que lleva la misma firma que esta app y Android pide confirmar la instalación.")
        is InstallState.Downloading -> {
            val progress = state.progress
            if (progress != null) {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.size(6.dp))
            hint = if (progress != null) {
                tr("Descargando ({0} %)", (progress * 100).toInt())
            } else {
                tr("Descargando")
            }
        }
        InstallState.AwaitingConfirmation -> hint = tr("Confirma la instalación en el diálogo de Android. Si lo has cancelado, vuelve a pulsar Instalar.")
        InstallState.NeedsPermission -> hint = tr("Permite instalar apps desde NetGrip en el ajuste que se ha abierto y vuelve a pulsar Instalar.")
        is InstallState.Failed -> {
            Pill(tr("No se ha instalado"), Tone.WARN)
            Spacer(Modifier.size(6.dp))
            hint = state.reason
        }
    }
    Text(
        hint,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun DeviceCard(board: BoardDto?) {
    NetGripCard(
        eyebrow = tr("Equipo"),
        title = board?.hostname?.takeIf { it.isNotBlank() } ?: tr("Router"),
        subtitle = board?.model?.takeIf { it.isNotBlank() },
        icon = NetGripIcons.Router,
        iconTone = Tone.TEAL,
    ) {
        val release = board?.release
        InfoRow(
            tr("Firmware"),
            listOfNotNull(release?.distribution, release?.version)
                .filter { it.isNotBlank() }
                .joinToString(" ")
                .ifBlank { tr("Sin dato") },
        )
        release?.revision?.takeIf { it.isNotBlank() }?.let { InfoRow(tr("Revisión"), it, mono = true) }
        InfoRow(tr("Kernel"), board?.kernel?.takeIf { it.isNotBlank() } ?: tr("Sin dato"), mono = true)
    }
}

@Composable
private fun ModeCard(mode: ModeDto?) {
    NetGripCard(
        eyebrow = tr("Función"),
        title = tr("Modo de trabajo"),
        icon = NetGripIcons.Settings,
        iconTone = Tone.ACCENT,
    ) {
        if (mode == null) {
            Text(
                tr("Sin datos del modo."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(mode.effectiveRole.uppercase(), Tone.ACCENT, dot = false)
            Pill(if (mode.hasWifi) tr("Con WiFi") else tr("Sin WiFi"), if (mode.hasWifi) Tone.SUCCESS else Tone.NEUTRAL, dot = false)
        }
        Spacer(Modifier.size(8.dp))
        InfoRow(tr("Modo"), mode.mode.ifBlank { tr("Sin dato") })
        InfoRow(tr("Puertos"), mode.portCount.toString())
        mode.dnsmasqOn?.let { InfoRow(tr("DNS local (dnsmasq)"), yesNo(it)) }
        mode.firewallOn?.let { InfoRow(tr("Cortafuegos"), yesNo(it)) }
    }
}

@Composable
private fun AccessCard(access: AccessDto?) {
    NetGripCard(
        eyebrow = tr("Administración"),
        title = tr("Acceso"),
        icon = NetGripIcons.Settings,
        iconTone = Tone.WARN,
    ) {
        if (access == null) {
            Text(
                tr("Sin datos de acceso."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }
        InfoRow(tr("Panel, puerto HTTP"), access.panel.httpPort.toString(), mono = true)
        InfoRow(tr("Panel, HTTPS"), yesNo(access.panel.httpsEnabled))
        InfoRow(tr("Panel, forzar HTTPS"), yesNo(access.panel.forceHttps))
        InfoRow(tr("Duración de sesión"), access.panel.sessionTtl.ifBlank { tr("Sin dato") })
        InfoRow(tr("Panel web"), if (access.web.enabled) tr("Activo") else tr("Apagado"))
        if (access.web.enabled) {
            InfoRow(tr("Panel web, puertos"), "${access.web.httpPort} / ${access.web.httpsPort}", mono = true)
            InfoRow(tr("Panel web, forzar HTTPS"), yesNo(access.web.forceHttps))
        }
        InfoRow(tr("SSH"), if (access.ssh.enabled) tr("Activo, puerto {0}", access.ssh.port) else tr("Apagado"))
    }
}

/**
 * Avisos del panel: fallos conocidos del kernel en marcha y si la serie de
 * OpenWrt sigue mantenida. Los dos los calcula el router; aqui solo se
 * reparte lo que se puede afirmar y lo que no.
 */
@Composable
private fun AdvisoriesCard(kernelCve: KernelCveDto?, release: ReleaseSupportDto?) {
    val verdict = AdvisoryRules.kernelVerdict(kernelCve)
    val showsRelease = AdvisoryRules.showsReleaseWarning(release)
    // Un kernel limpio y una serie mantenida no son noticia: sin aviso que
    // dar, la tarjeta no ocupa sitio en el movil.
    if (verdict == KernelVerdict.CLEAN && !showsRelease) return
    if (verdict == KernelVerdict.UNKNOWN && !showsRelease) return

    NetGripCard(
        eyebrow = tr("Avisos"),
        title = tr("Seguridad del sistema"),
        icon = NetGripIcons.Shield,
        iconTone = if (verdict == KernelVerdict.CLEAN) Tone.WARN else Tone.DANGER,
    ) {
        if (verdict != KernelVerdict.CLEAN && verdict != KernelVerdict.UNKNOWN) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(tr("Kernel {0}", kernelCve?.kernel.orEmpty()), Tone.DANGER)
                Pill(
                    if (verdict == KernelVerdict.FIXABLE) tr("Hay versión con el arreglo") else tr("Sin arreglo en esta rama"),
                    if (verdict == KernelVerdict.FIXABLE) Tone.WARN else Tone.DANGER,
                )
            }
            Spacer(Modifier.size(8.dp))
            AdvisoryRules.sortedFindings(kernelCve).forEach { finding ->
                InfoRow(
                    finding.id,
                    if (finding.fixedIn.isNotBlank()) {
                        tr("arreglado en {0}", finding.fixedIn)
                    } else {
                        tr("sin versión con el arreglo")
                    },
                    mono = true,
                )
                Text(
                    finding.what,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.size(6.dp))
            }
            Text(
                if (verdict == KernelVerdict.FIXABLE) {
                    tr("Actualizar el firmware del router trae el kernel con el arreglo.")
                } else {
                    tr("La rama de este kernel ya no recibe arreglos: hace falta cambiar de serie.")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (showsRelease) {
            if (verdict != KernelVerdict.CLEAN && verdict != KernelVerdict.UNKNOWN) {
                Spacer(Modifier.size(12.dp))
                CardDivider()
                Spacer(Modifier.size(12.dp))
            }
            val eol = AdvisoryRules.releaseVerdict(release) == ReleaseVerdict.EOL
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(
                    release?.version?.takeIf { it.isNotBlank() } ?: release?.series.orEmpty(),
                    if (eol) Tone.DANGER else Tone.NEUTRAL,
                )
                Pill(if (eol) tr("Sin mantenimiento") else tr("Estado desconocido"), if (eol) Tone.DANGER else Tone.WARN)
            }
            Spacer(Modifier.size(8.dp))
            if (release?.newest?.isNotBlank() == true) {
                InfoRow(tr("Serie más nueva"), release.newest, mono = true)
            }
            Text(
                if (eol) {
                    tr("Esta serie de OpenWrt ya no recibe arreglos de seguridad.")
                } else {
                    release?.reason?.takeIf { it.isNotBlank() }
                        ?: tr("No se pudo comprobar si esta serie sigue mantenida.")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Lo ultimo que el panel cambio en el router, con su deshacer. El historial
 * entero vive en el panel web: aqui caben las ultimas entradas, que son las
 * que se quieren deshacer cuando algo se acaba de romper.
 */
@Composable
private fun ChangesCard(
    journal: ChangeJournalDto?,
    busy: Boolean,
    blocked: Boolean,
    onUndo: (String) -> Unit,
) {
    // Sin cambios registrados no hay nada que contar ni que deshacer.
    if (!ChangeRules.hasEntries(journal)) return
    val entries = ChangeRules.recent(journal)

    NetGripCard(
        eyebrow = tr("Historial"),
        title = tr("Últimos cambios"),
        subtitle = tr("Deshacer devuelve la configuración que había antes de ese cambio."),
        icon = NetGripIcons.Refresh,
        iconTone = Tone.NEUTRAL,
    ) {
        entries.forEachIndexed { index, change ->
            if (index > 0) {
                Spacer(Modifier.size(10.dp))
                CardDivider()
                Spacer(Modifier.size(10.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        Formats.clock(change.time),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val touched = ChangeRules.touched(change)
                    Text(
                        if (touched.isEmpty()) tr("Sin detalle") else touched.joinToString(", "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (ChangeRules.canUndo(change)) {
                    OutlinedButton(
                        onClick = { onUndo(change.id) },
                        enabled = !busy && !blocked,
                        shape = RoundedCornerShape(12.dp),
                    ) { Text(tr("Deshacer")) }
                } else {
                    Pill(tr("Deshecho"), Tone.NEUTRAL)
                }
            }
        }
        if (blocked) {
            Spacer(Modifier.size(10.dp))
            Text(
                tr("Hay un cambio sin confirmar: resuélvelo antes de deshacer otro."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (ChangeRules.showsCapped(journal)) {
            Spacer(Modifier.size(10.dp))
            Text(
                tr("El historial llegó a su tope y el router descartó las entradas más viejas."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Hora del router: zona horaria y servidor NTP. El catalogo de zonas lo da el
 * propio equipo, asi que la app no lleva una lista que se quede vieja; el
 * campo filtra sobre ese catalogo y solo se guarda un identificador que el
 * router conoce.
 */
@Composable
private fun TimeCard(
    time: TimeDto?,
    busy: Boolean,
    onSave: (String, String) -> Unit,
) {
    NetGripCard(
        eyebrow = tr("Sistema"),
        title = tr("Hora del router"),
        icon = NetGripIcons.Clock,
        iconTone = Tone.ACCENT,
    ) {
        if (time == null) {
            Text(
                tr("Este router no informa de su hora."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(
                if (time.ntpEnabled) tr("NTP activo") else tr("NTP apagado"),
                if (time.ntpEnabled) Tone.SUCCESS else Tone.NEUTRAL,
            )
            Pill(
                if (time.ntpSynced) tr("En hora") else tr("Sin sincronizar"),
                if (time.ntpSynced) Tone.SUCCESS else Tone.WARN,
            )
        }
        Spacer(Modifier.size(8.dp))
        InfoRow(tr("Hora del equipo"), time.localTime.ifBlank { tr("Sin dato") }, mono = true)
        InfoRow(tr("Zona actual"), time.zone.ifBlank { tr("Sin dato") }, mono = true)
        if (time.posixTz.isNotBlank()) {
            InfoRow(tr("TZ POSIX"), time.posixTz, mono = true)
        }
        if (!time.applicable) {
            Spacer(Modifier.size(8.dp))
            Text(
                tr("Este equipo no deja cambiar la hora desde el panel."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }

        var zone by remember(time.zone) { mutableStateOf(time.zone) }
        var ntp by remember(time.ntpServer) { mutableStateOf(time.ntpServer) }
        val suggestions = remember(zone, time.zones) {
            val typed = zone.trim()
            if (typed.isBlank() || time.zones.any { it.id == typed }) {
                emptyList()
            } else {
                time.zones.filter { it.id.contains(typed, ignoreCase = true) }.take(6)
            }
        }

        Spacer(Modifier.size(12.dp))
        OutlinedTextField(
            value = zone,
            onValueChange = { zone = it },
            label = { Text(tr("Zona horaria")) },
            singleLine = true,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        )
        suggestions.forEach { candidate ->
            TextButton(
                onClick = { zone = candidate.id },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(candidate.id, style = MaterialTheme.typography.bodySmall)
            }
        }
        Spacer(Modifier.size(8.dp))
        OutlinedTextField(
            value = ntp,
            onValueChange = { ntp = it },
            label = { Text(tr("Servidor NTP")) },
            singleLine = true,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.size(10.dp))
        Button(
            onClick = { onSave(zone, ntp) },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) {
            Text(tr("Guardar hora"))
        }
    }
}

/**
 * IPv6 del router. El panel hace copia y comprobacion antes de dejarlo, y lo
 * deshace si la red se cae, asi que aqui se avisa de eso y se cuenta el
 * veredicto que devolvio.
 */
@Composable
private fun Ipv6Card(ipv6: Ipv6Dto?, busy: Boolean, onChange: (Boolean) -> Unit) {
    NetGripCard(
        eyebrow = tr("Red"),
        title = "IPv6",
        icon = NetGripIcons.Globe,
        iconTone = Tone.TEAL,
    ) {
        if (ipv6 == null) {
            Text(
                tr("Sin datos de IPv6."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }
        val enabled = ipv6.state == "enabled"
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(
                when (ipv6.state) {
                    "enabled" -> tr("Activado")
                    "partial" -> tr("A medias")
                    else -> tr("Desactivado")
                },
                when (ipv6.state) {
                    "enabled" -> Tone.SUCCESS
                    "partial" -> Tone.WARN
                    else -> Tone.NEUTRAL
                },
            )
            if (ipv6.odhcpdRunning) Pill(tr("odhcpd en marcha"), Tone.SUCCESS)
        }
        Spacer(Modifier.size(8.dp))
        if (ipv6.lanIpv6.isNotBlank()) InfoRow(tr("LAN"), ipv6.lanIpv6, mono = true)
        if (ipv6.wanIpv6.isNotBlank()) InfoRow(tr("WAN"), ipv6.wanIpv6, mono = true)
        Spacer(Modifier.size(10.dp))
        ToggleRow(
            title = tr("IPv6 en esta red"),
            subtitle = tr("El router guarda una copia antes de aplicarlo y la restaura si la red se cae."),
            checked = enabled,
            onChange = onChange,
            enabled = !busy,
        )
    }
}

@Composable
private fun MdnsCard(mdns: MdnsDto?, busy: Boolean = false, onChange: ((Boolean) -> Unit)? = null) {
    NetGripCard(
        eyebrow = tr("Descubrimiento"),
        title = "mDNS",
        icon = NetGripIcons.Search,
        iconTone = Tone.TEAL,
    ) {
        if (mdns == null) {
            Text(
                tr("Sin datos de mDNS."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }
        if (!mdns.installed) {
            Text(
                tr("umdns no está instalado en este equipo."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(if (mdns.enabled) tr("Activado") else tr("Desactivado"), if (mdns.enabled) Tone.SUCCESS else Tone.NEUTRAL)
            Pill(if (mdns.running) tr("En marcha") else tr("Parado"), if (mdns.running) Tone.SUCCESS else Tone.WARN)
        }
        Spacer(Modifier.size(8.dp))
        InfoRow(tr("Dominio"), mdns.domain.ifBlank { tr("Sin dato") }, mono = true)
        if (onChange != null) {
            Spacer(Modifier.size(10.dp))
            ToggleRow(
                title = tr("Anunciar los nombres en la red"),
                subtitle = tr("umdns responde a .local para que los equipos se vean por nombre."),
                checked = mdns.enabled,
                onChange = onChange,
                enabled = !busy,
            )
        }
    }
}

@Composable
private fun UpdateCard(
    update: SelfUpdateDto?,
    busy: Boolean,
    schedule: SelfUpdateScheduleDto?,
    scheduleSaving: Boolean,
    onUpdate: () -> Unit,
    onSchedule: (Boolean?, Int?, Int?, Int?) -> Unit,
) {
    var confirmOpen by remember { mutableStateOf(false) }
    NetGripCard(
        eyebrow = tr("Sistema"),
        title = tr("Actualización"),
        icon = NetGripIcons.CloudOff,
        iconTone = Tone.VIOLET,
    ) {
        if (update == null) {
            Text(
                tr("Sin datos de actualización."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }
        InfoRow(tr("Versión instalada"), update.current.ifBlank { tr("Sin dato") }, mono = true)
        InfoRow(tr("Última publicada"), update.latest.ifBlank { tr("Sin dato") }, mono = true)
        Spacer(Modifier.size(6.dp))
        when {
            update.checkError != null && update.checkError.isNotBlank() ->
                Pill(tr("Error al comprobar"), Tone.WARN)
            update.available -> Pill(tr("Hay una versión nueva"), Tone.WARN)
            else -> Pill(tr("Al día"), Tone.SUCCESS)
        }
        if (update.checkError != null && update.checkError.isNotBlank()) {
            Spacer(Modifier.size(6.dp))
            Text(
                update.checkError,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        update.notes.takeIf { it.isNotBlank() }?.let { notes ->
            Spacer(Modifier.size(6.dp))
            Text(
                notes,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (update.available) {
            Spacer(Modifier.size(10.dp))
            OutlinedButton(
                onClick = { confirmOpen = true },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(NetGripIcons.CloudOff, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("Actualizar NetGrip"))
            }
        }
        schedule?.let { sched ->
            Spacer(Modifier.size(12.dp))
            CardDivider()
            Spacer(Modifier.size(10.dp))
            Text(
                tr("PROGRAMAR"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.netGrip.faint,
            )
            Spacer(Modifier.size(6.dp))
            ToggleRow(
                title = tr("Actualizar el panel solo"),
                subtitle = tr("Busca versiones y aplica la que haya dentro de la franja elegida."),
                checked = sched.config.enabled,
                enabled = !scheduleSaving,
                onChange = { onSchedule(it, null, null, null) },
            )
            if (sched.config.enabled) {
                Spacer(Modifier.size(8.dp))
                SegmentedControl(
                    options = listOf(24 to tr("Cada día"), 168 to tr("Cada semana")),
                    selected = if (sched.config.intervalHours <= 24) 24 else 168,
                    onSelect = { onSchedule(null, it, null, null) },
                )
                Spacer(Modifier.size(8.dp))
                WindowRow(
                    start = sched.config.windowStart,
                    end = sched.config.windowEnd,
                    enabled = !scheduleSaving,
                    onChange = { start -> onSchedule(null, null, start, if (start + 2 <= 24) start + 2 else start + 2 - 24) },
                )
                sched.state.lastResult.takeIf { it.isNotBlank() }?.let { result ->
                    Spacer(Modifier.size(8.dp))
                    Text(
                        tr("Última comprobación: {0}", result) +
                            Formats.clock(sched.state.lastCheck).takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (confirmOpen) {
        AlertDialog(
            onDismissRequest = { confirmOpen = false },
            icon = { IconTile(NetGripIcons.CloudOff, Tone.VIOLET) },
            title = { Text(tr("Actualizar NetGrip a {0}", update?.latest.orEmpty())) },
            text = {
                Text(
                    tr(
                        tr("Se descargará la versión {0} y el panel se reiniciará. El router y su red siguen funcionando; solo el panel deja de responder unos segundos."),
                        update?.latest.orEmpty(),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmOpen = false
                        onUpdate()
                    },
                ) { Text(tr("Actualizar")) }
            },
            dismissButton = { TextButton(onClick = { confirmOpen = false }) { Text(tr("Cancelar")) } },
        )
    }
}

/** Franja horaria de la ventana de actualización (hora local). */
@Composable
private fun WindowRow(start: Int, end: Int, enabled: Boolean, onChange: (Int) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(tr("Franja"), style = MaterialTheme.typography.bodyMedium)
            Text(
                tr("{0} a {1}", "${start.toString().padStart(2, '0')}:00", "${end.toString().padStart(2, '0')}:00"),
                style = MonoStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedButton(
            onClick = { onChange(if (start == 0) 23 else start - 1) },
            enabled = enabled,
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        ) { Text("-") }
        OutlinedButton(
            onClick = { onChange(if (start == 23) 0 else start + 1) },
            enabled = enabled,
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        ) { Text("+") }
    }
}

/**
 * Firmware del router (owut). Solo se ofrece instalar cuando el router dice
 * que hay version nueva y que es seguro; el riesgo se explica antes.
 */
@Composable
private fun FirmwareCard(
    firmware: UpdateCheckDto?,
    busy: Boolean,
    onInstall: () -> Unit,
) {
    var confirmOpen by remember { mutableStateOf(false) }
    var accepted by remember { mutableStateOf(false) }
    val showUpgrade = firmware != null &&
        firmware.available &&
        !firmware.sameVersion &&
        firmware.owutPresent
    val blocked = firmware != null && !firmware.safeToProceed && !firmware.safeWithReinstall

    NetGripCard(
        eyebrow = tr("Sistema"),
        title = tr("Firmware del router"),
        icon = NetGripIcons.Router,
        iconTone = if (showUpgrade) Tone.WARN else Tone.TEAL,
    ) {
        if (firmware == null) {
            Text(
                tr("No se pudo leer el estado del firmware. Puede que este router no tenga owut: en ese caso se actualiza desde la consola del router."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }
        if (!firmware.owutPresent) {
            Text(
                tr("owut no está instalado, así que el router no puede actualizarse desde aquí. Usa la consola del router."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }
        InfoRow(tr("Instalada"), firmware.versionFrom.ifBlank { tr("Sin dato") }, mono = true)
        if (showUpgrade) {
            InfoRow(tr("Disponible"), firmware.versionTo.ifBlank { tr("Sin dato") }, mono = true)
        }
        Spacer(Modifier.size(6.dp))
        when {
            firmware.upgradeStarted -> Pill(tr("Actualización en marcha"), Tone.WARN)
            showUpgrade && blocked -> Pill(tr("Bloqueada por owut"), Tone.DANGER)
            showUpgrade -> Pill(tr("Hay firmware nuevo"), Tone.WARN)
            else -> Pill(tr("Al día"), Tone.SUCCESS)
        }
        if (firmware.warnings.isNotEmpty()) {
            Spacer(Modifier.size(8.dp))
            firmware.warnings.forEach { warning ->
                Text(
                    "· $warning",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (showUpgrade && blocked) {
            Spacer(Modifier.size(8.dp))
            Banner(
                if (firmware.missingPackages.isNotEmpty()) {
                    tr(
                        tr("Faltan paquetes en la versión destino: {0}. owut no lo considera seguro."),
                        firmware.missingPackages.joinToString(", "),
                    )
                } else {
                    tr("owut no considera seguro actualizar este equipo.")
                },
                Tone.DANGER,
            )
        }
        if (showUpgrade) {
            Spacer(Modifier.size(10.dp))
            OutlinedButton(
                onClick = { confirmOpen = true },
                enabled = !busy && !blocked && !firmware.upgradeStarted,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(NetGripIcons.CloudOff, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("Instalar firmware {0}", firmware.versionTo))
            }
        }
    }

    if (confirmOpen && firmware != null) {
        AlertDialog(
            onDismissRequest = { confirmOpen = false },
            icon = { IconTile(NetGripIcons.Warning, Tone.DANGER) },
            title = { Text(tr("Instalar firmware {0}", firmware.versionTo)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        tr("El router descargará el firmware, lo instalará y se reiniciará. Dejará de responder varios minutos y se cortará Internet. Si el firmware no arranca, la recuperación puede exigir acceso físico al equipo."),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Checkbox(checked = accepted, onCheckedChange = { accepted = it })
                        Text(
                            tr("Entiendo que el router se reiniciará y puede tardar varios minutos."),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmOpen = false
                        onInstall()
                    },
                    enabled = accepted,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) { Text(tr("Instalar")) }
            },
            dismissButton = { TextButton(onClick = { confirmOpen = false }) { Text(tr("Cancelar")) } },
        )
    }
}

@Composable
private fun ConnectionCard(baseUrl: String?, onLogout: () -> Unit) {
    // Cerrar sesion revoca el token de este movil en el router: no es un
    // "salir" inocuo, asi que dice lo que hace antes (#168).
    var confirm by remember { mutableStateOf(false) }
    NetGripCard(
        eyebrow = tr("Sesión"),
        title = tr("Conexión"),
        icon = NetGripIcons.Cable,
        iconTone = Tone.NEUTRAL,
    ) {
        InfoRow(tr("Dirección"), baseUrl?.takeIf { it.isNotBlank() } ?: tr("Sin dato"), mono = true)
        Spacer(Modifier.size(8.dp))
        OutlinedButton(
            onClick = { confirm = true },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(NetGripIcons.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(tr("Cerrar sesión"))
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            icon = { IconTile(NetGripIcons.Logout, Tone.WARN) },
            title = { Text(tr("¿Cerrar sesión en este router?")) },
            text = {
                Text(
                    tr("Este móvil deja de estar emparejado con el router. Para volver a entrar te pedirá la contraseña."),
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                Button(onClick = {
                    confirm = false
                    onLogout()
                }) { Text(tr("Cerrar sesión")) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) { Text(tr("Cancelar")) }
            },
        )
    }
}

private fun yesNo(value: Boolean): String = if (value) tr("Sí") else tr("No")

/**
 * Reinicio del router y cambio de la contrasena de administracion. Las dos son
 * acciones que cortan la conexion, asi que piden confirmacion explicita y
 * explican lo que va a pasar.
 */
@Composable
private fun SystemActionsCard(
    state: SettingsState,
    onReboot: () -> Unit,
    onChangePassword: (String, String) -> Unit,
    onClearFeedback: () -> Unit,
) {
    var confirmReboot by remember { mutableStateOf(false) }
    var passwordOpen by remember { mutableStateOf(false) }

    NetGripCard(
        eyebrow = tr("Sistema"),
        title = tr("Reinicio y contraseña"),
        subtitle = tr("Acciones que cortan la sesión"),
        icon = NetGripIcons.Warning,
        iconTone = Tone.DANGER,
    ) {
        if (state.rebooting) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Text(
                    state.updateProgress ?: tr("Reiniciando. La app espera a que el router vuelva."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@NetGripCard
        }

        OutlinedButton(
            onClick = { confirmReboot = true },
            enabled = !state.actionBusy,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(NetGripIcons.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(tr("Reiniciar el router"))
        }
        Spacer(Modifier.size(8.dp))
        OutlinedButton(
            onClick = {
                onClearFeedback()
                passwordOpen = true
            },
            enabled = !state.actionBusy,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(NetGripIcons.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(tr("Cambiar la contraseña"))
        }
        Spacer(Modifier.size(10.dp))
        Text(
            tr("Cambiar la contraseña cierra todas las sesiones del panel, también esta."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val cardError = state.actionError
        if (cardError != null && !passwordOpen) {
            Spacer(Modifier.size(8.dp))
            InlineWarning(cardError)
        }
    }

    if (confirmReboot) {
        AlertDialog(
            onDismissRequest = { confirmReboot = false },
            icon = { IconTile(NetGripIcons.Warning, Tone.DANGER) },
            title = { Text(tr("Reiniciar el router")) },
            text = {
                Text(
                    tr("El router dejará de responder uno o dos minutos y se cortará Internet mientras arranca. La app esperará a que vuelva y, si la sesión no sobrevive, te pedirá entrar de nuevo."),
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmReboot = false
                        onReboot()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) { Text(tr("Reiniciar")) }
            },
            dismissButton = { TextButton(onClick = { confirmReboot = false }) { Text(tr("Cancelar")) } },
        )
    }

    if (passwordOpen) {
        PasswordDialog(
            busy = state.actionBusy,
            error = state.actionError,
            onDismiss = { passwordOpen = false },
            onApply = onChangePassword,
        )
    }
}

@Composable
private fun PasswordDialog(
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onApply: (String, String) -> Unit,
) {
    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var showCurrent by rememberPasswordVisible()
    var showNext by rememberPasswordVisible()
    var showRepeat by rememberPasswordVisible()

    val localError = when {
        next.isNotEmpty() && next.length < 8 -> tr("La nueva contraseña necesita al menos 8 caracteres")
        repeat.isNotEmpty() && next != repeat -> tr("Las dos contraseñas no coinciden")
        else -> null
    }
    val canSave = !busy && current.isNotEmpty() && next.length >= 8 && next == repeat
    val shownError = localError ?: error

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { IconTile(NetGripIcons.Settings, Tone.WARN) },
        title = { Text(tr("Cambiar la contraseña")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    tr("Se cambiará la contraseña de administración del router y se cerrarán todas las sesiones del panel. Tendrás que entrar otra vez con la nueva."),
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = current,
                    onValueChange = { current = it },
                    label = { Text(tr("Contraseña actual")) },
                    singleLine = true,
                    visualTransformation = passwordTransformation(showCurrent),
                    trailingIcon = { PasswordVisibilityToggle(showCurrent, { showCurrent = !showCurrent }) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = next,
                    onValueChange = { next = it },
                    label = { Text(tr("Nueva contraseña")) },
                    singleLine = true,
                    visualTransformation = passwordTransformation(showNext),
                    trailingIcon = { PasswordVisibilityToggle(showNext, { showNext = !showNext }) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = repeat,
                    onValueChange = { repeat = it },
                    label = { Text(tr("Repite la nueva")) },
                    singleLine = true,
                    visualTransformation = passwordTransformation(showRepeat),
                    trailingIcon = { PasswordVisibilityToggle(showRepeat, { showRepeat = !showRepeat }) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    isError = shownError != null,
                    supportingText = shownError?.let { { Text(it) } },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = { onApply(current, next) }, enabled = canSave) {
                if (busy) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text(tr("Cambiar"))
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancelar")) } },
    )
}

/**
 * Avisos por Telegram y ntfy. Los dos validan contra el servicio desde el
 * router: la app solo manda la configuracion y muestra lo que responde.
 */
@Composable
private fun NotificationsCard(
    state: SettingsState,
    onSaveTelegram: (String, String, Boolean) -> Unit,
    onTestTelegram: () -> Unit,
    onSaveNtfy: (String, String, String, Boolean) -> Unit,
    onTestNtfy: () -> Unit,
) {
    var telegramOpen by remember { mutableStateOf(false) }
    var ntfyOpen by remember { mutableStateOf(false) }

    NetGripCard(
        eyebrow = tr("Avisos"),
        title = tr("Notificaciones"),
        subtitle = tr("Telegram y ntfy"),
        icon = NetGripIcons.Bell,
        iconTone = Tone.VIOLET,
    ) {
        val telegram = state.telegram
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(tr("Telegram"), style = MaterialTheme.typography.titleSmall)
                Text(
                    when {
                        telegram == null -> tr("Sin datos")
                        !telegram.enabled -> tr("Desactivado")
                        telegram.chatId.isBlank() -> tr("Sin chat configurado")
                        else -> tr("Chat {0}", telegram.chatId)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Pill(
                if (telegram?.enabled == true) tr("Activo") else tr("Apagado"),
                if (telegram?.enabled == true) Tone.SUCCESS else Tone.NEUTRAL,
            )
        }
        Spacer(Modifier.size(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { telegramOpen = true },
                enabled = !state.notifyBusy,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f),
            ) { Text(tr("Configurar")) }
            OutlinedButton(
                onClick = onTestTelegram,
                enabled = !state.notifyBusy && telegram?.enabled == true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f),
            ) { Text(tr("Enviar prueba")) }
        }

        Spacer(Modifier.size(10.dp))
        CardDivider()
        Spacer(Modifier.size(10.dp))

        val ntfy = state.ntfy
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text("ntfy", style = MaterialTheme.typography.titleSmall)
                Text(
                    when {
                        ntfy == null -> tr("Sin datos")
                        ntfy.topic.isBlank() -> tr("Sin topic configurado")
                        else -> "${ntfy.server.ifBlank { "ntfy.sh" }} · ${ntfy.topic}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Pill(
                if (ntfy?.enabled == true) tr("Activo") else tr("Apagado"),
                if (ntfy?.enabled == true) Tone.SUCCESS else Tone.NEUTRAL,
            )
        }
        Spacer(Modifier.size(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { ntfyOpen = true },
                enabled = !state.notifyBusy,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f),
            ) { Text(tr("Configurar")) }
            OutlinedButton(
                onClick = onTestNtfy,
                enabled = !state.notifyBusy && ntfy?.enabled == true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f),
            ) { Text(tr("Enviar prueba")) }
        }
        Spacer(Modifier.size(10.dp))
        Text(
            tr("Los mensajes los envía el router. Aquí solo se guarda a dónde."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (telegramOpen) {
        TelegramDialog(
            current = state.telegram,
            busy = state.notifyBusy,
            onDismiss = { telegramOpen = false },
            onApply = { token, chat, enabled ->
                telegramOpen = false
                onSaveTelegram(token, chat, enabled)
            },
        )
    }

    if (ntfyOpen) {
        NtfyDialog(
            current = state.ntfy,
            busy = state.notifyBusy,
            onDismiss = { ntfyOpen = false },
            onApply = { server, topic, token, enabled ->
                ntfyOpen = false
                onSaveNtfy(server, topic, token, enabled)
            },
        )
    }
}

@Composable
private fun TelegramDialog(
    current: TelegramDto?,
    busy: Boolean,
    onDismiss: () -> Unit,
    onApply: (String, String, Boolean) -> Unit,
) {
    var token by remember { mutableStateOf("") }
    var chat by remember { mutableStateOf(current?.chatId.orEmpty()) }
    var enabled by remember { mutableStateOf(current?.enabled ?: true) }
    val hasToken = current?.botToken?.isNotBlank() == true
    val canSave = !busy && chat.isNotBlank() && (hasToken || token.isNotBlank())

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { IconTile(NetGripIcons.Bell, Tone.VIOLET) },
        title = { Text(tr("Telegram")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    tr("El router valida el bot y el chat contra Telegram antes de guardarlos. El token se queda en el router y no se puede leer desde aquí."),
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text(tr("Token del bot")) },
                    placeholder = {
                        Text(if (hasToken) current?.botToken.orEmpty() else tr("123456:ABC..."))
                    },
                    singleLine = true,
                    supportingText = {
                        Text(
                            if (hasToken) {
                                tr("Vacío conserva el token guardado.")
                            } else {
                                tr("Lo da BotFather al crear el bot.")
                            },
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = chat,
                    onValueChange = { chat = it },
                    label = { Text(tr("Chat ID")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                ToggleRow(
                    title = tr("Enviar avisos"),
                    subtitle = tr("Apagado se guarda la configuración pero no se envía nada."),
                    checked = enabled,
                    enabled = !busy,
                    onChange = { enabled = it },
                )
            }
        },
        confirmButton = {
            Button(onClick = { onApply(token, chat.trim(), enabled) }, enabled = canSave) {
                Text(tr("Guardar"))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancelar")) } },
    )
}

@Composable
private fun NtfyDialog(
    current: NtfyDto?,
    busy: Boolean,
    onDismiss: () -> Unit,
    onApply: (String, String, String, Boolean) -> Unit,
) {
    var server by remember { mutableStateOf(current?.server.orEmpty()) }
    var topic by remember { mutableStateOf(current?.topic.orEmpty()) }
    var token by remember { mutableStateOf("") }
    var enabled by remember { mutableStateOf(current?.enabled ?: true) }
    val canSave = !busy && topic.isNotBlank()

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { IconTile(NetGripIcons.Bell, Tone.TEAL) },
        title = { Text("ntfy") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    tr("ntfy entrega el aviso en el topic. Si el servidor es privado, añade su token."),
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = server,
                    onValueChange = { server = it },
                    label = { Text(tr("Servidor")) },
                    placeholder = { Text("https://ntfy.sh") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = topic,
                    onValueChange = { topic = it },
                    label = { Text(tr("Topic")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text(tr("Token (opcional)")) },
                    singleLine = true,
                    supportingText = {
                        Text(
                            if (current?.tokenSet == true) {
                                tr("Ya hay un token guardado. Vacío lo conserva.")
                            } else {
                                tr("Solo para servidores que lo pidan.")
                            },
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                ToggleRow(
                    title = tr("Enviar avisos"),
                    subtitle = tr("Apagado se guarda la configuración pero no se envía nada."),
                    checked = enabled,
                    enabled = !busy,
                    onChange = { enabled = it },
                )
            }
        },
        confirmButton = {
            Button(onClick = { onApply(server.trim(), topic.trim(), token.trim(), enabled) }, enabled = canSave) {
                Text(tr("Guardar"))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancelar")) } },
    )
}

/**
 * Este dispositivo tal como lo ve la app: a qué router está conectada, con qué
 * permiso y desde qué dirección. Cambiar la dirección no obliga a crear el
 * dispositivo otra vez: se reconecta en la misma red y el registro viejo se
 * retira.
 */
@Composable
private fun AppDeviceCard(session: SessionViewModel, baseUrl: String?) {
    var editing by remember { mutableStateOf(false) }
    var editingExternal by remember { mutableStateOf(false) }
    var forgetting by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    val device = session.currentDevice
    val role = session.authRole
    val roleLabel = when (role) {
        "owner" -> tr("Propietario")
        "viewer" -> tr("Solo lectura")
        else -> tr("Sin sesión")
    }

    NetGripCard(
        eyebrow = tr("App"),
        title = tr("Este dispositivo"),
        subtitle = device?.label ?: tr("Sin dispositivo activo"),
        icon = NetGripIcons.Router,
        iconTone = if (role == "viewer") Tone.WARN else Tone.ACCENT,
    ) {
        device?.model?.takeIf { it.isNotBlank() }?.let { InfoRow(tr("Modelo"), it) }
        if (device?.displayNameCustom == true && device.identity.isNotBlank()) {
            InfoRow(tr("Hostname"), device.identity, mono = true)
        }
        InfoRow(tr("Dirección"), baseUrl ?: device?.url ?: "-", mono = true)
        InfoRow(
            tr("Fuera de casa"),
            device?.externalUrl?.takeIf { it.isNotBlank() } ?: tr("Sin dirección externa"),
            mono = device?.externalUrl?.isNotBlank() == true,
        )
        if (device != null && SiteRules.cleartextExternalUrl(device) != null) {
            CleartextExternalWarning()
        }
        InfoRow(tr("Permiso"), roleLabel)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(if (role == "viewer") tr("Solo lectura") else tr("Dentro"), if (role == "viewer") Tone.WARN else Tone.SUCCESS, dot = false)
            if (session.currentNetwork != null) Pill(session.currentNetwork!!.name, Tone.NEUTRAL, dot = false)
        }
        Spacer(Modifier.size(10.dp))
        if (device != null && session.canRenameDevice(device.id)) {
            OutlinedButton(
                onClick = { renaming = true },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) { Text(tr("Cambiar nombre")) }
            Spacer(Modifier.size(8.dp))
        }
        OutlinedButton(
            onClick = { editing = true },
            enabled = device != null,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) { Text(tr("Cambiar dirección del router")) }
        Spacer(Modifier.size(8.dp))
        OutlinedButton(
            onClick = { editingExternal = true },
            enabled = device != null,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) { Text(tr("Dirección desde fuera")) }
        Spacer(Modifier.size(8.dp))
        TextButton(
            onClick = { forgetting = true },
            enabled = session.currentNetwork != null && session.forgettingNetworkId == null,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(tr("Olvidar esta red")) }
        if (role == "viewer") {
            Spacer(Modifier.size(8.dp))
            Text(
                tr("Este móvil entró con un token de solo lectura: el router rechaza cualquier cambio."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (editing && device != null) {
        DeviceLoginDialog(
            title = tr("Cambiar dirección"),
            initialUrl = device.url,
            onDismiss = { editing = false },
            onConnected = { editing = false },
            connect = { url, user, pass, host, fingerprint ->
                session.changeDeviceAddress(device.id, url, user, pass, host, fingerprint)
            },
        )
    }
    if (renaming && device != null) {
        DeviceNameDialog(viewModel = session, device = device, onDismiss = { renaming = false })
    }
    if (editingExternal && device != null) {
        ExternalAddressDialog(
            session = session,
            device = device,
            onDismiss = { editingExternal = false },
        )
    }
    val network = session.currentNetwork
    if (forgetting && network != null) {
        ForgetNetworkDialog(
            network = network,
            onDismiss = { forgetting = false },
            onConfirm = {
                forgetting = false
                session.forgetNetwork(network.id)
            },
        )
    }
}

/**
 * Direccion del router desde fuera de la LAN. El router propone sus nombres
 * (el endpoint de WireGuard primero, luego los DDNS) y se puede escribir una
 * IP fija. Se guarda junto al dispositivo, no sustituye a la local: la app
 * prueba la local y cae a esta cuando no responde.
 */
@Composable
private fun ExternalAddressDialog(
    session: SessionViewModel,
    device: SavedDevice,
    onDismiss: () -> Unit,
) {
    var value by remember(device.externalUrl) { mutableStateOf(device.externalUrl) }
    var candidates by remember { mutableStateOf<List<ExternalCandidateDto>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(device.id) {
        candidates = session.externalCandidates()
        loading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Dirección desde fuera")) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    tr("La app usa esta dirección cuando la local no responde. Sin esquema se asume https."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                when {
                    loading -> CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    candidates.isEmpty() -> Text(
                        tr("El router no anuncia ningún nombre externo. Escribe una IP fija o configura antes un DDNS."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    else -> candidates.forEach { candidate ->
                        val candidateUrl = candidate.url.ifBlank { "https://${candidate.host}" }
                        FilterChip(
                            selected = value == candidateUrl,
                            onClick = { value = candidateUrl },
                            label = {
                                Text(
                                    candidate.host + when (candidate.source) {
                                        "wireguard" -> tr(" · WireGuard")
                                        "ddns" -> tr(" · DDNS")
                                        else -> ""
                                    },
                                )
                            },
                        )
                    }
                }
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = true,
                    label = { Text("https://router.example.com") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (TransportRules.isCleartextToRemote(SiteRules.normalizeExternalUrl(value))) {
                    CleartextExternalWarning()
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    session.setDeviceExternalUrl(device.id, value)
                    onDismiss()
                },
            ) { Text(tr("Guardar")) }
        },
        dismissButton = {
            if (device.externalUrl.isNotBlank()) {
                TextButton(
                    onClick = {
                        session.setDeviceExternalUrl(device.id, "")
                        onDismiss()
                    },
                ) { Text(tr("Quitar")) }
            } else {
                TextButton(onClick = onDismiss) { Text(tr("Cancelar")) }
            }
        },
    )
}

/**
 * Avisos por email (#963). La contrasena es de escritura unica: si hay una
 * guardada se dice, y dejarla vacia la conserva.
 */
@Composable
private fun EmailCard(
    state: SettingsState,
    onSave: (EmailSetRequest) -> Unit,
    onTest: () -> Unit,
) {
    val email = state.email
    var enabled by remember(email?.enabled) { mutableStateOf(email?.enabled ?: false) }
    var host by remember(email?.host) { mutableStateOf(email?.host.orEmpty()) }
    var port by remember(email?.port) { mutableStateOf(email?.port?.toString().orEmpty()) }
    var security by remember(email?.security) { mutableStateOf(email?.security.orEmpty().ifBlank { "starttls" }) }
    var user by remember(email?.user) { mutableStateOf(email?.user.orEmpty()) }
    var from by remember(email?.from) { mutableStateOf(email?.from.orEmpty()) }
    var to by remember(email?.to) { mutableStateOf(email?.to.orEmpty()) }
    var password by remember(email?.hasPassword) { mutableStateOf("") }

    NetGripCard(
        eyebrow = tr("Avisos"),
        title = tr("Email"),
        subtitle = when {
            email == null -> tr("Sin datos")
            !email.enabled -> tr("Desactivado")
            email.host.isBlank() -> tr("Sin servidor")
            else -> "${email.host}:${email.port}"
        },
        icon = NetGripIcons.Bell,
        iconTone = Tone.ACCENT,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr("Enviar avisos por email"), style = MaterialTheme.typography.bodyMedium)
                Text(
                    tr("El mismo aviso que va a Telegram y ntfy."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            androidx.compose.material3.Switch(checked = enabled, onCheckedChange = { enabled = it }, enabled = !state.notifyBusy)
        }
        Spacer(Modifier.size(8.dp))
        OutlinedTextField(
            value = host,
            onValueChange = { host = it },
            label = { Text(tr("Servidor SMTP")) },
            singleLine = true,
            enabled = !state.notifyBusy,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.size(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = port,
                onValueChange = { port = it.filter(Char::isDigit) },
                label = { Text(tr("Puerto")) },
                singleLine = true,
                enabled = !state.notifyBusy,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = user,
                onValueChange = { user = it },
                label = { Text(tr("Usuario")) },
                singleLine = true,
                enabled = !state.notifyBusy,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.size(8.dp))
        val options = listOf("starttls" to tr("STARTTLS"), "tls" to tr("TLS"), "none" to tr("Sin cifrar"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (value, label) ->
                FilterChip(
                    selected = security == value,
                    onClick = { security = value },
                    enabled = !state.notifyBusy,
                    label = { Text(label) },
                )
            }
        }
        Spacer(Modifier.size(8.dp))
        OutlinedTextField(
            value = from,
            onValueChange = { from = it },
            label = { Text(tr("Remitente")) },
            singleLine = true,
            enabled = !state.notifyBusy,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.size(8.dp))
        OutlinedTextField(
            value = to,
            onValueChange = { to = it },
            label = { Text(tr("Destinatario")) },
            singleLine = true,
            enabled = !state.notifyBusy,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.size(8.dp))
        var showPassword by rememberPasswordVisible()
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text(tr("Contraseña")) },
            placeholder = {
                Text(if (email?.hasPassword == true) tr("Guardada: vacío la conserva") else "")
            },
            singleLine = true,
            enabled = !state.notifyBusy,
            visualTransformation = passwordTransformation(showPassword),
            trailingIcon = { PasswordVisibilityToggle(showPassword, { showPassword = !showPassword }, enabled = !state.notifyBusy) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.size(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onTest,
                enabled = !state.notifyBusy && email?.host?.isNotBlank() == true && email?.to?.isNotBlank() == true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f),
            ) { Text(tr("Enviar prueba")) }
            Button(
                onClick = {
                    onSave(
                        EmailSetRequest(
                            enabled = enabled,
                            host = host.trim(),
                            port = port.toIntOrNull() ?: 0,
                            security = security,
                            user = user.trim(),
                            from = from.trim(),
                            to = to.trim(),
                            password = password.ifBlank { null },
                        ),
                    )
                    password = ""
                },
                enabled = !state.notifyBusy,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f),
            ) { Text(tr("Guardar")) }
        }
    }
}

/**
 * Como entra la app en el router y el interruptor de la proteccion de los
 * cambios con el bloqueo del movil. Las lecturas no piden nada; los cambios
 * piden la huella, la cara o el PIN del movil si la proteccion esta activa.
 */
@Composable
private fun WriteProtectionCard(session: SessionViewModel) {
    LaunchedEffect(session.api) { session.refreshAccess() }
    val lock = session.lockAvailable
    val protecting = session.protectionWanted && lock
    NetGripCard(
        eyebrow = tr("Seguridad"),
        title = tr("Acceso de este móvil"),
        icon = NetGripIcons.Shield,
        iconTone = if (protecting) Tone.SUCCESS else Tone.WARN,
    ) {
        when (session.access) {
            DeviceAccess.TOKENS_PROTECTED, DeviceAccess.TOKENS -> {
                InfoRow(tr("Lectura"), tr("Lectura sin contraseña"))
                InfoRow(
                    tr("Cambios"),
                    if (session.access == DeviceAccess.TOKENS_PROTECTED) {
                        tr("Cambios protegidos con el bloqueo del móvil")
                    } else {
                        tr("Cambios sin pedir nada")
                    },
                )
            }
            DeviceAccess.COOKIE -> Text(
                tr("Sesión con contraseña: el router la cierra a las 12 horas. Al volver a entrar, la app la cambia por tokens que no caducan si el router los admite."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            DeviceAccess.OWNER_TOKEN -> Text(
                tr("Token de propietario de un enlace. Se pasará al almacén protegido en la próxima conexión."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            DeviceAccess.VIEWER -> InfoRow(tr("Lectura"), tr("Solo lectura"))
            DeviceAccess.NONE -> Unit
        }
        Spacer(Modifier.size(10.dp))
        Text(
            tr("El bloqueo del móvil está en Ajustes de la app."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Proteger los cambios con el bloqueo del movil (#162). Vale para todos los
 * routers guardados: al cambiarlo se mueven los tokens de todos de almacen,
 * asi que vive en los ajustes de la app y no en los de un router.
 */
@Composable
internal fun PhoneLockCard(session: SessionViewModel) {
    LaunchedEffect(Unit) { session.refreshAccess() }
    val lock = session.lockAvailable
    val protecting = session.protectionWanted && lock
    NetGripCard(
        title = tr("Bloqueo del móvil"),
        icon = NetGripIcons.Shield,
        iconTone = if (protecting) Tone.SUCCESS else Tone.WARN,
    ) {
        ToggleRow(
            title = tr("Pedirlo antes de cambiar un router"),
            subtitle = if (lock) {
                tr("Huella, cara o PIN. Vale 5 minutos.")
            } else {
                tr("Este móvil no tiene bloqueo de pantalla. Ponlo en los ajustes del sistema.")
            },
            checked = protecting,
            onChange = session::setWriteProtection,
            enabled = lock,
        )
        if (lock && !session.protectionWanted) {
            Spacer(Modifier.size(8.dp))
            Banner(tr("Protección apagada: cualquiera con el móvil desbloqueado puede cambiar el router."), Tone.WARN)
        }
        session.protectionNotice?.let { notice ->
            Spacer(Modifier.size(8.dp))
            Text(
                notice,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Lleva a los ajustes de la app desde los de un router (#162). */
@Composable
private fun AppSettingsLinkCard(onOpen: () -> Unit) {
    // Una fila pulsable, sin boton que repita el titulo (#166).
    Surface(
        onClick = onOpen,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            IconTile(NetGripIcons.Settings, Tone.VIOLET)
            Text(
                tr("Ajustes de la app"),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Icon(
                NetGripIcons.ChevronRight,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
