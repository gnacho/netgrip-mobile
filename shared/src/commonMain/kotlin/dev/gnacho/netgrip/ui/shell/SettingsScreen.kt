package dev.gnacho.netgrip.ui.shell

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import dev.gnacho.netgrip.data.dto.AccessDto
import dev.gnacho.netgrip.data.dto.EmailSetRequest
import dev.gnacho.netgrip.data.dto.ExternalCandidateDto
import dev.gnacho.netgrip.data.dto.BoardDto
import dev.gnacho.netgrip.data.dto.MdnsDto
import dev.gnacho.netgrip.data.dto.ModeDto
import dev.gnacho.netgrip.data.dto.SelfUpdateDto
import dev.gnacho.netgrip.data.dto.NtfyDto
import dev.gnacho.netgrip.data.dto.SelfUpdateScheduleDto
import dev.gnacho.netgrip.data.dto.TelegramDto
import dev.gnacho.netgrip.domain.format.Formats
import dev.gnacho.netgrip.domain.sites.SavedDevice
import dev.gnacho.netgrip.data.dto.UpdateCheckDto
import dev.gnacho.netgrip.presentation.ConnectResult
import dev.gnacho.netgrip.presentation.SessionViewModel
import dev.gnacho.netgrip.presentation.SettingsState
import dev.gnacho.netgrip.presentation.ShellViewModel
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
import dev.gnacho.netgrip.ui.theme.MonoStyle
import dev.gnacho.netgrip.ui.theme.MonoStyle
import dev.gnacho.netgrip.ui.theme.ThemeMode
import dev.gnacho.netgrip.ui.theme.netGrip

@Composable
fun SettingsScreen(
    viewModel: ShellViewModel,
    session: SessionViewModel,
    baseUrl: String?,
    onLogout: () -> Unit,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onThemeModeChange: (ThemeMode) -> Unit = {},
) {
    val state by viewModel.settings.collectAsState()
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
                    text = "Las acciones de clientes se hacen desde la app. El resto de ajustes, desde el panel web de NetGrip.",
                    tone = Tone.ACCENT,
                    icon = NetGripIcons.Info,
                )
            }
            state.error?.let { message -> item { InlineWarning(message) } }
            item { AppearanceCard(themeMode, onThemeModeChange) }
            item { DeviceCard(state.board) }
            item { AppDeviceCard(session, baseUrl) }
            item { ModeCard(state.mode) }
            item { AccessCard(state.access) }
            item { MdnsCard(state.mdns) }
            state.rebooting.takeIf { it }?.let { _ ->
                item {
                    Banner(
                        "El router se está reiniciando. La app espera a que vuelva; no hace falta reintentar.",
                        Tone.WARN,
                        icon = NetGripIcons.Refresh,
                    )
                }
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
private fun AppearanceCard(themeMode: ThemeMode, onChange: (ThemeMode) -> Unit) {
    NetGripCard(
        eyebrow = "Esta app",
        title = "Apariencia",
        subtitle = "Tema claro, oscuro o el del sistema",
        icon = NetGripIcons.Sun,
        iconTone = Tone.VIOLET,
    ) {
        SegmentedControl(
            options = listOf(
                ThemeMode.SYSTEM to "Auto",
                ThemeMode.LIGHT to "Claro",
                ThemeMode.DARK to "Oscuro",
            ),
            selected = themeMode,
            onSelect = onChange,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun DeviceCard(board: BoardDto?) {
    NetGripCard(
        eyebrow = "Equipo",
        title = board?.hostname?.takeIf { it.isNotBlank() } ?: "Router",
        subtitle = board?.model?.takeIf { it.isNotBlank() },
        icon = NetGripIcons.Router,
        iconTone = Tone.TEAL,
    ) {
        val release = board?.release
        InfoRow(
            "Firmware",
            listOfNotNull(release?.distribution, release?.version)
                .filter { it.isNotBlank() }
                .joinToString(" ")
                .ifBlank { "Sin dato" },
        )
        release?.revision?.takeIf { it.isNotBlank() }?.let { InfoRow("Revisión", it, mono = true) }
        InfoRow("Kernel", board?.kernel?.takeIf { it.isNotBlank() } ?: "Sin dato", mono = true)
    }
}

@Composable
private fun ModeCard(mode: ModeDto?) {
    NetGripCard(
        eyebrow = "Función",
        title = "Modo de trabajo",
        icon = NetGripIcons.Settings,
        iconTone = Tone.ACCENT,
    ) {
        if (mode == null) {
            Text(
                "Sin datos del modo.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(mode.effectiveRole.uppercase(), Tone.ACCENT, dot = false)
            Pill(if (mode.hasWifi) "Con WiFi" else "Sin WiFi", if (mode.hasWifi) Tone.SUCCESS else Tone.NEUTRAL, dot = false)
        }
        Spacer(Modifier.size(8.dp))
        InfoRow("Modo", mode.mode.ifBlank { "Sin dato" })
        InfoRow("Puertos", mode.portCount.toString())
        mode.dnsmasqOn?.let { InfoRow("DNS local (dnsmasq)", yesNo(it)) }
        mode.firewallOn?.let { InfoRow("Cortafuegos", yesNo(it)) }
    }
}

@Composable
private fun AccessCard(access: AccessDto?) {
    NetGripCard(
        eyebrow = "Administración",
        title = "Acceso",
        icon = NetGripIcons.Settings,
        iconTone = Tone.WARN,
    ) {
        if (access == null) {
            Text(
                "Sin datos de acceso.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }
        InfoRow("Panel, puerto HTTP", access.panel.httpPort.toString(), mono = true)
        InfoRow("Panel, HTTPS", yesNo(access.panel.httpsEnabled))
        InfoRow("Panel, forzar HTTPS", yesNo(access.panel.forceHttps))
        InfoRow("Duración de sesión", access.panel.sessionTtl.ifBlank { "Sin dato" })
        InfoRow("Panel web", if (access.web.enabled) "Activo" else "Apagado")
        if (access.web.enabled) {
            InfoRow("Panel web, puertos", "${access.web.httpPort} / ${access.web.httpsPort}", mono = true)
            InfoRow("Panel web, forzar HTTPS", yesNo(access.web.forceHttps))
        }
        InfoRow("SSH", if (access.ssh.enabled) "Activo, puerto ${access.ssh.port}" else "Apagado")
    }
}

@Composable
private fun MdnsCard(mdns: MdnsDto?) {
    NetGripCard(
        eyebrow = "Descubrimiento",
        title = "mDNS",
        icon = NetGripIcons.Search,
        iconTone = Tone.TEAL,
    ) {
        if (mdns == null) {
            Text(
                "Sin datos de mDNS.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }
        if (!mdns.installed) {
            Text(
                "umdns no está instalado en este equipo.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(if (mdns.enabled) "Activado" else "Desactivado", if (mdns.enabled) Tone.SUCCESS else Tone.NEUTRAL)
            Pill(if (mdns.running) "En marcha" else "Parado", if (mdns.running) Tone.SUCCESS else Tone.WARN)
        }
        Spacer(Modifier.size(8.dp))
        InfoRow("Dominio", mdns.domain.ifBlank { "Sin dato" }, mono = true)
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
        eyebrow = "Sistema",
        title = "Actualización",
        icon = NetGripIcons.CloudOff,
        iconTone = Tone.VIOLET,
    ) {
        if (update == null) {
            Text(
                "Sin datos de actualización.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }
        InfoRow("Versión instalada", update.current.ifBlank { "Sin dato" }, mono = true)
        InfoRow("Última publicada", update.latest.ifBlank { "Sin dato" }, mono = true)
        Spacer(Modifier.size(6.dp))
        when {
            update.checkError != null && update.checkError.isNotBlank() ->
                Pill("Error al comprobar", Tone.WARN)
            update.available -> Pill("Hay una versión nueva", Tone.WARN)
            else -> Pill("Al día", Tone.SUCCESS)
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
                Text("Actualizar NetGrip")
            }
        }
        schedule?.let { sched ->
            Spacer(Modifier.size(12.dp))
            CardDivider()
            Spacer(Modifier.size(10.dp))
            Text(
                "PROGRAMAR",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.netGrip.faint,
            )
            Spacer(Modifier.size(6.dp))
            ToggleRow(
                title = "Actualizar el panel solo",
                subtitle = "Busca versiones y aplica la que haya dentro de la franja elegida.",
                checked = sched.config.enabled,
                enabled = !scheduleSaving,
                onChange = { onSchedule(it, null, null, null) },
            )
            if (sched.config.enabled) {
                Spacer(Modifier.size(8.dp))
                SegmentedControl(
                    options = listOf(24 to "Cada día", 168 to "Cada semana"),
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
                        "Última comprobación: $result" +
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
            title = { Text("Actualizar NetGrip a ${update?.latest.orEmpty()}") },
            text = {
                Text(
                    "Se descargará la versión ${update?.latest.orEmpty()} y el panel se reiniciará. " +
                        "El router y su red siguen funcionando; solo el panel deja de responder unos segundos.",
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmOpen = false
                        onUpdate()
                    },
                ) { Text("Actualizar") }
            },
            dismissButton = { TextButton(onClick = { confirmOpen = false }) { Text("Cancelar") } },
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
            Text("Franja", style = MaterialTheme.typography.bodyMedium)
            Text(
                "${start.toString().padStart(2, '0')}:00 a ${end.toString().padStart(2, '0')}:00",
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
        eyebrow = "Sistema",
        title = "Firmware del router",
        icon = NetGripIcons.Router,
        iconTone = if (showUpgrade) Tone.WARN else Tone.TEAL,
    ) {
        if (firmware == null) {
            Text(
                "No se pudo leer el estado del firmware. Puede que este router no tenga owut: en ese caso se actualiza desde la consola del router.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }
        if (!firmware.owutPresent) {
            Text(
                "owut no está instalado, así que el router no puede actualizarse desde aquí. Usa la consola del router.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }
        InfoRow("Instalada", firmware.versionFrom.ifBlank { "Sin dato" }, mono = true)
        if (showUpgrade) {
            InfoRow("Disponible", firmware.versionTo.ifBlank { "Sin dato" }, mono = true)
        }
        Spacer(Modifier.size(6.dp))
        when {
            firmware.upgradeStarted -> Pill("Actualización en marcha", Tone.WARN)
            showUpgrade && blocked -> Pill("Bloqueada por owut", Tone.DANGER)
            showUpgrade -> Pill("Hay firmware nuevo", Tone.WARN)
            else -> Pill("Al día", Tone.SUCCESS)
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
                    "Faltan paquetes en la versión destino: ${firmware.missingPackages.joinToString(", ")}. " +
                        "owut no lo considera seguro."
                } else {
                    "owut no considera seguro actualizar este equipo."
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
                Text("Instalar firmware ${firmware.versionTo}")
            }
        }
    }

    if (confirmOpen && firmware != null) {
        AlertDialog(
            onDismissRequest = { confirmOpen = false },
            icon = { IconTile(NetGripIcons.Warning, Tone.DANGER) },
            title = { Text("Instalar firmware ${firmware.versionTo}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "El router descargará el firmware, lo instalará y se reiniciará. " +
                            "Dejará de responder varios minutos y se cortará Internet. " +
                            "Si el firmware no arranca, la recuperación puede exigir acceso físico al equipo.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Checkbox(checked = accepted, onCheckedChange = { accepted = it })
                        Text(
                            "Entiendo que el router se reiniciará y puede tardar varios minutos.",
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
                ) { Text("Instalar") }
            },
            dismissButton = { TextButton(onClick = { confirmOpen = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun ConnectionCard(baseUrl: String?, onLogout: () -> Unit) {
    NetGripCard(
        eyebrow = "Sesión",
        title = "Conexión",
        icon = NetGripIcons.Cable,
        iconTone = Tone.NEUTRAL,
    ) {
        InfoRow("Dirección", baseUrl?.takeIf { it.isNotBlank() } ?: "Sin dato", mono = true)
        Spacer(Modifier.size(8.dp))
        OutlinedButton(
            onClick = onLogout,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) {
            Icon(NetGripIcons.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text("Cerrar sesión")
        }
    }
}

private fun yesNo(value: Boolean): String = if (value) "Sí" else "No"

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
        eyebrow = "Sistema",
        title = "Reinicio y contraseña",
        subtitle = "Acciones que cortan la sesión",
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
                    "Reiniciando. La app espera a que el router vuelva.",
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
            Text("Reiniciar el router")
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
            Text("Cambiar la contraseña")
        }
        Spacer(Modifier.size(10.dp))
        Text(
            "Cambiar la contraseña cierra todas las sesiones del panel, también esta.",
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
            title = { Text("Reiniciar el router") },
            text = {
                Text(
                    "El router dejará de responder uno o dos minutos y se cortará Internet " +
                        "mientras arranca. La app esperará a que vuelva y, si la sesión no " +
                        "sobrevive, te pedirá entrar de nuevo.",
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
                ) { Text("Reiniciar") }
            },
            dismissButton = { TextButton(onClick = { confirmReboot = false }) { Text("Cancelar") } },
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
    var show by remember { mutableStateOf(false) }

    val localError = when {
        next.isNotEmpty() && next.length < 8 -> "La nueva contraseña necesita al menos 8 caracteres"
        repeat.isNotEmpty() && next != repeat -> "Las dos contraseñas no coinciden"
        else -> null
    }
    val canSave = !busy && current.isNotEmpty() && next.length >= 8 && next == repeat
    val shownError = localError ?: error

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { IconTile(NetGripIcons.Settings, Tone.WARN) },
        title = { Text("Cambiar la contraseña") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Se cambiará la contraseña de administración del router y se cerrarán todas " +
                        "las sesiones del panel. Tendrás que entrar otra vez con la nueva.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = current,
                    onValueChange = { current = it },
                    label = { Text("Contraseña actual") },
                    singleLine = true,
                    visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = next,
                    onValueChange = { next = it },
                    label = { Text("Nueva contraseña") },
                    singleLine = true,
                    visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = repeat,
                    onValueChange = { repeat = it },
                    label = { Text("Repite la nueva") },
                    singleLine = true,
                    visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    isError = shownError != null,
                    supportingText = shownError?.let { { Text(it) } },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = { show = !show }) {
                    Text(if (show) "Ocultar las contraseñas" else "Mostrar las contraseñas")
                }
            }
        },
        confirmButton = {
            Button(onClick = { onApply(current, next) }, enabled = canSave) {
                if (busy) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text("Cambiar")
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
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
        eyebrow = "Avisos",
        title = "Notificaciones",
        subtitle = "Telegram y ntfy",
        icon = NetGripIcons.Bell,
        iconTone = Tone.VIOLET,
    ) {
        val telegram = state.telegram
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Telegram", style = MaterialTheme.typography.titleSmall)
                Text(
                    when {
                        telegram == null -> "Sin datos"
                        !telegram.enabled -> "Desactivado"
                        telegram.chatId.isBlank() -> "Sin chat configurado"
                        else -> "Chat ${telegram.chatId}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Pill(
                if (telegram?.enabled == true) "Activo" else "Apagado",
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
            ) { Text("Configurar") }
            OutlinedButton(
                onClick = onTestTelegram,
                enabled = !state.notifyBusy && telegram?.enabled == true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f),
            ) { Text("Enviar prueba") }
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
                        ntfy == null -> "Sin datos"
                        ntfy.topic.isBlank() -> "Sin topic configurado"
                        else -> "${ntfy.server.ifBlank { "ntfy.sh" }} · ${ntfy.topic}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Pill(
                if (ntfy?.enabled == true) "Activo" else "Apagado",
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
            ) { Text("Configurar") }
            OutlinedButton(
                onClick = onTestNtfy,
                enabled = !state.notifyBusy && ntfy?.enabled == true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f),
            ) { Text("Enviar prueba") }
        }
        Spacer(Modifier.size(10.dp))
        Text(
            "Los mensajes los envía el router. Aquí solo se guarda a dónde.",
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
        title = { Text("Telegram") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "El router valida el bot y el chat contra Telegram antes de guardarlos. " +
                        "El token se queda en el router y no se puede leer desde aquí.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text("Token del bot") },
                    placeholder = {
                        Text(if (hasToken) current?.botToken.orEmpty() else "123456:ABC...")
                    },
                    singleLine = true,
                    supportingText = {
                        Text(
                            if (hasToken) {
                                "Vacío conserva el token guardado."
                            } else {
                                "Lo da BotFather al crear el bot."
                            },
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = chat,
                    onValueChange = { chat = it },
                    label = { Text("Chat ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                ToggleRow(
                    title = "Enviar avisos",
                    subtitle = "Apagado se guarda la configuración pero no se envía nada.",
                    checked = enabled,
                    enabled = !busy,
                    onChange = { enabled = it },
                )
            }
        },
        confirmButton = {
            Button(onClick = { onApply(token, chat.trim(), enabled) }, enabled = canSave) {
                Text("Guardar")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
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
                    "ntfy entrega el aviso en el topic. Si el servidor es privado, añade su token.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = server,
                    onValueChange = { server = it },
                    label = { Text("Servidor") },
                    placeholder = { Text("https://ntfy.sh") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = topic,
                    onValueChange = { topic = it },
                    label = { Text("Topic") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text("Token (opcional)") },
                    singleLine = true,
                    supportingText = {
                        Text(
                            if (current?.tokenSet == true) {
                                "Ya hay un token guardado. Vacío lo conserva."
                            } else {
                                "Solo para servidores que lo pidan."
                            },
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                ToggleRow(
                    title = "Enviar avisos",
                    subtitle = "Apagado se guarda la configuración pero no se envía nada.",
                    checked = enabled,
                    enabled = !busy,
                    onChange = { enabled = it },
                )
            }
        },
        confirmButton = {
            Button(onClick = { onApply(server.trim(), topic.trim(), token.trim(), enabled) }, enabled = canSave) {
                Text("Guardar")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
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
    val device = session.currentDevice
    val role = session.authRole
    val roleLabel = when (role) {
        "owner" -> "Propietario"
        "viewer" -> "Solo lectura"
        else -> "Sin sesión"
    }

    NetGripCard(
        eyebrow = "App",
        title = "Este dispositivo",
        subtitle = device?.label ?: "Sin dispositivo activo",
        icon = NetGripIcons.Router,
        iconTone = if (role == "viewer") Tone.WARN else Tone.ACCENT,
    ) {
        InfoRow("Dirección", baseUrl ?: device?.url ?: "-", mono = true)
        InfoRow(
            "Fuera de casa",
            device?.externalUrl?.takeIf { it.isNotBlank() } ?: "Sin dirección externa",
            mono = device?.externalUrl?.isNotBlank() == true,
        )
        InfoRow("Permiso", roleLabel)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(if (role == "viewer") "Solo lectura" else "Dentro", if (role == "viewer") Tone.WARN else Tone.SUCCESS, dot = false)
            if (session.currentNetwork != null) Pill(session.currentNetwork!!.name, Tone.NEUTRAL, dot = false)
        }
        Spacer(Modifier.size(10.dp))
        OutlinedButton(
            onClick = { editing = true },
            enabled = device != null,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) { Text("Cambiar dirección del router") }
        Spacer(Modifier.size(8.dp))
        OutlinedButton(
            onClick = { editingExternal = true },
            enabled = device != null,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) { Text("Dirección desde fuera") }
        Spacer(Modifier.size(8.dp))
        TextButton(
            onClick = { forgetting = true },
            enabled = device != null,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Olvidar este dispositivo") }
        if (role == "viewer") {
            Spacer(Modifier.size(8.dp))
            Text(
                "Este móvil entró con un token de solo lectura: el router rechaza cualquier cambio.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (editing && device != null) {
        DeviceLoginDialog(
            title = "Cambiar dirección",
            initialUrl = device.url,
            onDismiss = { editing = false },
            onConnected = { editing = false },
            connect = { url, user, pass, host, fingerprint ->
                session.changeDeviceAddress(device.id, url, user, pass, host, fingerprint)
            },
        )
    }
    if (editingExternal && device != null) {
        ExternalAddressDialog(
            session = session,
            device = device,
            onDismiss = { editingExternal = false },
        )
    }
    if (forgetting && device != null) {
        ConfirmDialog(
            title = "Olvidar ${device.label}",
            body = "Se quita de la app con su sesión guardada. El router no cambia y la contraseña sigue igual.",
            confirmLabel = "Olvidar",
            onDismiss = { forgetting = false },
            onConfirm = {
                forgetting = false
                session.removeDevice(device.id)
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
        title = { Text("Dirección desde fuera") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "La app usa esta dirección cuando la local no responde. Sin esquema se asume https.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                when {
                    loading -> CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    candidates.isEmpty() -> Text(
                        "El router no anuncia ningún nombre externo. Escribe una IP fija o configura antes un DDNS.",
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
                                        "wireguard" -> " · WireGuard"
                                        "ddns" -> " · DDNS"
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
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    session.setDeviceExternalUrl(device.id, value)
                    onDismiss()
                },
            ) { Text("Guardar") }
        },
        dismissButton = {
            if (device.externalUrl.isNotBlank()) {
                TextButton(
                    onClick = {
                        session.setDeviceExternalUrl(device.id, "")
                        onDismiss()
                    },
                ) { Text("Quitar") }
            } else {
                TextButton(onClick = onDismiss) { Text("Cancelar") }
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
        eyebrow = "Avisos",
        title = "Email",
        subtitle = when {
            email == null -> "Sin datos"
            !email.enabled -> "Desactivado"
            email.host.isBlank() -> "Sin servidor"
            else -> "${email.host}:${email.port}"
        },
        icon = NetGripIcons.Bell,
        iconTone = Tone.ACCENT,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Enviar avisos por email", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "El mismo aviso que va a Telegram y ntfy.",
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
            label = { Text("Servidor SMTP") },
            singleLine = true,
            enabled = !state.notifyBusy,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.size(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = port,
                onValueChange = { port = it.filter(Char::isDigit) },
                label = { Text("Puerto") },
                singleLine = true,
                enabled = !state.notifyBusy,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = user,
                onValueChange = { user = it },
                label = { Text("Usuario") },
                singleLine = true,
                enabled = !state.notifyBusy,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.size(8.dp))
        val options = listOf("starttls" to "STARTTLS", "tls" to "TLS", "none" to "Sin cifrar")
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
            label = { Text("Remitente") },
            singleLine = true,
            enabled = !state.notifyBusy,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.size(8.dp))
        OutlinedTextField(
            value = to,
            onValueChange = { to = it },
            label = { Text("Destinatario") },
            singleLine = true,
            enabled = !state.notifyBusy,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.size(8.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("Contraseña") },
            placeholder = {
                Text(if (email?.hasPassword == true) "Guardada: vacío la conserva" else "")
            },
            singleLine = true,
            enabled = !state.notifyBusy,
            visualTransformation = PasswordVisualTransformation(),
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
            ) { Text("Enviar prueba") }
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
            ) { Text("Guardar") }
        }
    }
}
