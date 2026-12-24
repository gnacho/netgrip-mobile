package dev.gnacho.netgrip.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.gnacho.netgrip.data.dto.DiscoveredPeerDto
import dev.gnacho.netgrip.data.dto.FleetNodeDto
import dev.gnacho.netgrip.data.dto.FleetRefDto
import dev.gnacho.netgrip.domain.fleet.FleetManagerRules
import dev.gnacho.netgrip.domain.fleet.FleetRules
import dev.gnacho.netgrip.domain.sites.SavedNetwork
import dev.gnacho.netgrip.domain.sites.SiteRules
import dev.gnacho.netgrip.presentation.FleetState
import dev.gnacho.netgrip.presentation.FleetTaskStatus
import dev.gnacho.netgrip.data.dto.FleetWifiDriftDto
import dev.gnacho.netgrip.domain.fleet.WifiDriftRules
import dev.gnacho.netgrip.domain.fleet.WifiDriftRules.Verdict
import dev.gnacho.netgrip.presentation.DeviceAccess
import dev.gnacho.netgrip.presentation.LeaveFleet
import dev.gnacho.netgrip.presentation.ManagerChange
import dev.gnacho.netgrip.presentation.MemberTakeover
import dev.gnacho.netgrip.presentation.SessionViewModel
import dev.gnacho.netgrip.presentation.ShellViewModel
import dev.gnacho.netgrip.ui.common.Banner
import dev.gnacho.netgrip.ui.common.EmptyStateView
import dev.gnacho.netgrip.ui.common.ErrorBox
import dev.gnacho.netgrip.ui.common.LoadingBox
import dev.gnacho.netgrip.ui.common.InfoRow
import dev.gnacho.netgrip.ui.common.IconTile
import dev.gnacho.netgrip.ui.common.NetGripCard
import dev.gnacho.netgrip.ui.common.NetGripIcons
import dev.gnacho.netgrip.ui.common.AdaptiveRow
import dev.gnacho.netgrip.ui.common.Pill
import dev.gnacho.netgrip.ui.common.PillRow
import dev.gnacho.netgrip.ui.common.Tone
import dev.gnacho.netgrip.ui.common.PasswordVisibilityToggle
import dev.gnacho.netgrip.ui.common.passwordTransformation
import dev.gnacho.netgrip.ui.common.rememberPasswordVisible
import dev.gnacho.netgrip.ui.theme.MonoStyle
import dev.gnacho.netgrip.i18n.tr

/**
 * Flota: los routers que el panel gestiona juntos.
 *
 * El panel es quien entra en cada router (tiene sus contrasenas); la app pide
 * comprobaciones y pinta lo que responde. `GET /api/fleet` devuelve el ultimo
 * estado conocido y `POST /api/fleet/check` uno fresco, misma forma.
 */
@Composable
fun FleetScreen(
    viewModel: ShellViewModel,
    networks: List<SavedNetwork> = emptyList(),
    currentNetworkId: String? = null,
    onAdoptDevice: (url: String, name: String, networkId: String?) -> Unit = { _, _, _ -> },
    /** Sesion de la app: elegir o cambiar el maestro abre otros routers. */
    session: SessionViewModel? = null,
) {
    val state by viewModel.fleet.collectAsState()
    LaunchedEffect(Unit) { viewModel.ensureFleet() }

    when {
        state.loading && !state.loaded -> LoadingBox(tr("Leyendo la flota del panel"))
        state.error != null && state.nodes.isEmpty() && state.discovered.isEmpty() ->
            ErrorBox(state.error!!) { viewModel.loadFleet() }
        else -> {
            val summary = FleetRules.summary(state.nodes)
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Avisos arriba: el resultado de una accion no puede nacer
                // fuera de la pantalla.
                state.actionError?.let { message -> item { Banner(message, Tone.DANGER) } }
                state.actionMessage?.let { message -> item { Banner(message, Tone.SUCCESS) } }
                session?.managerNotice?.let { message -> item { Banner(message, Tone.SUCCESS) } }
                item {
                    SummaryCard(state, summary, viewModel)
                }
                // Un panel sin maestro elegible (404) o una sesion de solo
                // lectura no ven nada de esto.
                if (session != null && state.supportsManager && session.access != DeviceAccess.VIEWER) {
                    item { ManagerCard(state, session, viewModel) }
                }
                item { WifiDriftCard(state.wifiDrift) }
                if (state.rebootRows.isNotEmpty()) {
                    item {
                        RebootRowsCard(state.rebootRows)
                    }
                }
                if (state.batch.tasks.isNotEmpty()) {
                    item {
                        BatchCard(state, viewModel)
                    }
                }
                if (state.nodes.isEmpty()) {
                    item {
                        NetGripCard(
                            eyebrow = tr("Sin routers"),
                            title = tr("La flota está vacía"),
                            icon = NetGripIcons.Router,
                        ) {
                            EmptyStateView(
                                title = tr("Ningún router añadido"),
                                body = tr(
                                    "La flota se llena desde el panel o adoptando un router que se anuncie en la LAN (abajo). La app no inventa la lista.",
                                ),
                                icon = NetGripIcons.Router,
                            )
                        }
                    }
                }
                items(state.nodes, key = { it.id }) { node ->
                    NodeCard(node, state, viewModel, session)
                }
                item {
                    DiscoveryCard(state, viewModel, networks, currentNetworkId, onAdoptDevice)
                }
                item {
                    Text(
                        tr("Las versiones y el alcance los comprueba el panel contra cada router. ") +
                            tr("La app no puede sondearlos: no tiene sus credenciales."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(
    state: FleetState,
    summary: dev.gnacho.netgrip.domain.fleet.FleetSummary,
    viewModel: ShellViewModel,
) {
    var confirmUpdate by remember { mutableStateOf(false) }
    var confirmReboot by remember { mutableStateOf(false) }
    val candidates = FleetRules.updateCandidates(state.nodes)
    NetGripCard(
        eyebrow = tr("Flota"),
        title = tr("Routers gestionados juntos"),
        subtitle = when {
            summary.total == 0 -> tr("Sin routers")
            summary.unchecked > 0 -> tr("{0} sin comprobar", summary.unchecked)
            summary.failing > 0 -> tr("{0} sin responder", summary.failing)
            summary.updates > 0 -> tr("{0} con actualización", summary.updates)
            else -> tr("{0} de {1} responden", summary.reachable, summary.total)
        },
        icon = NetGripIcons.Router,
        iconTone = when {
            summary.total == 0 -> Tone.NEUTRAL
            summary.failing > 0 -> Tone.WARN
            summary.updates > 0 -> Tone.ACCENT
            else -> Tone.SUCCESS
        },
    ) {
        state.managerRef?.let { manager ->
            PillRow {
                Pill(tr("Maestro: {0}", FleetManagerRules.label(manager)), Tone.ACCENT)
            }
            Spacer(Modifier.height(8.dp))
        }
        OutlinedButton(
            onClick = viewModel::checkAllFleet,
            enabled = !state.checkingAll && state.checkingId == null && !state.batch.running,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) {
            if (state.checkingAll && !state.batch.running) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(tr("Comprobando la flota"))
            } else {
                Icon(NetGripIcons.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("Comprobar toda la flota"))
            }
        }
        Spacer(Modifier.height(8.dp))
        if (!state.canManage) {
            // Un miembro ve la flota pero no la cambia: el panel responderia 403.
            Text(
                FleetRules.readOnlyNote(state.managerLabel),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }
        if (state.batch.running) {
            OutlinedButton(
                onClick = viewModel::cancelFleetUpdate,
                enabled = !state.batch.cancelled,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(NetGripIcons.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (state.batch.cancelled) tr("Deteniendo") else tr("Detener el lote"))
            }
            Spacer(Modifier.height(6.dp))
            Text(
                tr("Se actualizan de uno en uno. Detener para antes de la siguiente comprobación; ") +
                    tr("lo ya lanzado no se revierte."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Button(
                onClick = { confirmUpdate = true },
                enabled = candidates.isNotEmpty() && !state.checkingAll && state.checkingId == null,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(
                    when {
                        candidates.isEmpty() -> tr("Todo al día")
                        candidates.size == 1 -> tr("Actualizar 1 router")
                        else -> tr("Actualizar {0} routers", candidates.size)
                    },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = { confirmReboot = true },
            enabled = summary.total > 0 && !state.rebooting && !state.checkingAll && !state.batch.running,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) {
            if (state.rebooting) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(tr("Reiniciando la flota"))
            } else {
                Icon(NetGripIcons.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("Reiniciar la flota"))
            }
        }
    }
    if (confirmReboot) {
        AlertDialog(
            onDismissRequest = { confirmReboot = false },
            icon = { IconTile(NetGripIcons.Warning, Tone.DANGER) },
            title = { Text(tr("Reiniciar {0} routers", summary.total)) },
            text = {
                Text(
                    tr("Se reinician uno a uno, en orden. Cada router corta su red un momento. ") +
                        tr("El que se corta al reiniciar queda como \"sin confirmar\", no como fallo; ") +
                        tr("los que no tengan contraseña guardada se omiten con su motivo."),
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmReboot = false
                        viewModel.rebootFleet()
                    },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) { Text(tr("Reiniciar")) }
            },
            dismissButton = { TextButton(onClick = { confirmReboot = false }) { Text(tr("Cancelar")) } },
        )
    }
    if (confirmUpdate) {
        AlertDialog(
            onDismissRequest = { confirmUpdate = false },
            title = { Text(tr("Actualizar la flota")) },
            text = {
                Text(
                    tr(
                        tr("Se actualizará el panel de {0} router(s), uno detrás de otro. Cada uno se reinicia: el panel no responde mientras se actualiza y no se da por actualizado hasta que una comprobación vea la versión nueva. Los que no respondan o ya estén al día se omiten con su motivo."),
                        candidates.size,
                    ),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmUpdate = false
                        viewModel.startFleetUpdate()
                    },
                ) { Text(tr("Actualizar")) }
            },
            dismissButton = {
                TextButton(onClick = { confirmUpdate = false }) { Text(tr("Cancelar")) }
            },
        )
    }
}

/**
 * Quien gestiona la flota y como cambiarlo. Cada cambio pasa por dos
 * confirmaciones: el router nuevo y el maestro que deja de serlo.
 */
@Composable
private fun ManagerCard(state: FleetState, session: SessionViewModel, viewModel: ShellViewModel) {
    var picking by remember { mutableStateOf(false) }
    val manager = state.managerRef
    val owners = session.ownerFleetNodes
    // Solo routers en los que la app puede escribir, o conseguirlo.
    val candidates = state.managerCandidates.filter { it.id in owners }
    val managerWritable = manager != null && manager.id in owners
    val superseded = state.supersededBy
    val canChange = manager != null && superseded == null && state.managerReachable && managerWritable && candidates.isNotEmpty()
    val canClaim = manager == null && candidates.isNotEmpty()
    // Con el maestro caido, otro router puede tomar la gestion a la fuerza.
    val canTakeOver = manager != null && superseded == null && !state.managerReachable && candidates.isNotEmpty()
    var takingOver by remember { mutableStateOf(false) }
    NetGripCard(
        eyebrow = tr("Maestro"),
        title = when {
            superseded != null -> tr("Esta flota la gestiona ahora {0}", FleetManagerRules.label(superseded))
            manager != null -> FleetManagerRules.label(manager)
            else -> tr("La flota no tiene maestro")
        },
        subtitle = when {
            superseded != null -> tr("Este router dejó de ser el maestro: aquí solo se lee.")
            manager == null -> tr("Elige el router que gestiona la flota.")
            manager.id == state.self?.id -> tr("Este router gestiona la flota.")
            else -> tr("Gestiona la flota: actualizaciones, reinicios y altas.")
        },
        icon = NetGripIcons.Router,
        iconTone = if (manager == null || superseded != null) Tone.WARN else Tone.ACCENT,
    ) {
        val reason = when {
            superseded != null -> tr("Pásalo a miembro para que siga a {0}.", FleetManagerRules.label(superseded))
            candidates.isEmpty() -> tr("Ningún otro router de la flota responde con permiso de cambios en la app.")
            manager != null && !state.managerReachable -> tr("El maestro actual no responde. Otro router puede tomar la gestión.")
            manager != null && !managerWritable -> tr("La app no tiene permiso de cambios en el maestro actual.")
            manager != null -> tr("Se confirma dos veces: en el router nuevo y en el maestro actual.")
            else -> tr("Se confirma dos veces en el router elegido.")
        }
        AdaptiveRow(
            trailing = {
                if (superseded != null) {
                    OutlinedButton(
                        onClick = session::beginLeaveFleet,
                        enabled = session.leaveFleet == null,
                        shape = RoundedCornerShape(12.dp),
                    ) { Text(tr("Pasar a miembro")) }
                } else if (canTakeOver) {
                    OutlinedButton(
                        onClick = {
                            takingOver = true
                            picking = true
                        },
                        enabled = session.managerChange == null,
                        shape = RoundedCornerShape(12.dp),
                    ) { Text(tr("Tomar la gestión (el maestro no responde)")) }
                } else if (manager != null) {
                    OutlinedButton(
                        onClick = { picking = true },
                        enabled = canChange && session.managerChange == null,
                        shape = RoundedCornerShape(12.dp),
                    ) { Text(tr("Cambiar maestro")) }
                } else {
                    Button(
                        onClick = { picking = true },
                        enabled = canClaim && session.managerChange == null,
                        shape = RoundedCornerShape(12.dp),
                    ) { Text(tr("Hacer maestro")) }
                }
            },
        ) {
            reason?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (picking) {
        AlertDialog(
            onDismissRequest = { picking = false },
            title = {
                Text(
                    when {
                        takingOver -> tr("¿Qué router toma la gestión?")
                        manager != null -> tr("Nuevo maestro")
                        else -> tr("Hacer maestro")
                    },
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    candidates.forEach { candidate ->
                        TextButton(
                            onClick = {
                                picking = false
                                if (takingOver && manager != null) {
                                    session.beginManagerChange(candidate, manager, ManagerChange.Mode.TAKEOVER)
                                } else {
                                    session.beginManagerChange(candidate, manager)
                                }
                                takingOver = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                FleetManagerRules.label(candidate) +
                                    if (candidate.id == state.self?.id) tr(" (este router)") else "",
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = {
                    picking = false
                    takingOver = false
                }) { Text(tr("Cancelar")) }
            },
        )
    }
    session.leaveFleet?.let { leave ->
        LeaveFleetDialog(
            leave = leave,
            successor = superseded?.let { FleetManagerRules.label(it) }.orEmpty(),
            onConfirm = { session.confirmLeaveFleet { viewModel.loadFleet() } },
            onCancel = session::cancelLeaveFleet,
        )
    }
    session.managerChange?.let { change ->
        ManagerChangeDialog(
            change = change,
            onConfirmTarget = { confirm -> session.confirmManagerTarget(confirm) { viewModel.loadFleet() } },
            onConfirmSource = { password -> session.confirmManagerSource(password) { viewModel.loadFleet() } },
            onCancel = session::cancelManagerChange,
        )
    }
}

/** Las dos confirmaciones del cambio de maestro, con lo que falle en cada una. */
@Composable
private fun ManagerChangeDialog(
    change: ManagerChange,
    onConfirmTarget: (confirm: String) -> Unit,
    onConfirmSource: (selfPassword: String) -> Unit,
    onCancel: () -> Unit,
) {
    if (change.mode == ManagerChange.Mode.TAKEOVER) {
        TakeoverDialog(change, onConfirmTarget, onCancel)
        return
    }
    val target = FleetManagerRules.label(change.target)
    val from = change.from?.let { FleetManagerRules.label(it) }
    var password by remember(change.code) { mutableStateOf("") }
    var showPassword by rememberPasswordVisible()
    val first = change.step == ManagerChange.Step.TARGET
    AlertDialog(
        onDismissRequest = { if (!change.busy) onCancel() },
        icon = { IconTile(NetGripIcons.Router, if (first) Tone.ACCENT else Tone.WARN) },
        title = {
            Text(
                when {
                    first -> tr("¿Hacer de {0} el maestro?", target)
                    from != null -> tr("Y {0} dejará de ser el maestro", from)
                    else -> tr("Confirmar: {0} será el maestro", target)
                },
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    when {
                        first && from != null -> tr("{0} pedirá la flota con un código de un solo uso. Después, {1} tiene que entregarla.", target, from)
                        first -> tr("{0} pedirá un código de un solo uso para gestionar la flota.", target)
                        from != null -> tr("{0} entrega la flota a {1}: sus routers y las contraseñas que guarda. Desde ahora las actualizaciones, reinicios y altas se hacen desde {1}.", from, target)
                        else -> tr("Desde ahora {0} gestiona la flota: actualizaciones, reinicios y altas.", target)
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                if (!first && from != null) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(tr("Incluir la contraseña de {0}", from)) },
                        supportingText = { Text(tr("Opcional: así {0} también podrá gestionar {1}.", target, from)) },
                        singleLine = true,
                        enabled = !change.busy,
                        visualTransformation = passwordTransformation(showPassword),
                        trailingIcon = { PasswordVisibilityToggle(showPassword, { showPassword = !showPassword }) },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                change.error?.let { error ->
                    Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (first) onConfirmTarget("") else onConfirmSource(password) },
                enabled = !change.busy,
            ) {
                if (change.busy) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text(
                        when {
                            first -> tr("Continuar")
                            from != null -> tr("Traspasar")
                            else -> tr("Hacer maestro")
                        },
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel, enabled = !change.busy) { Text(tr("Cancelar")) }
        },
    )
}

/**
 * Tomar la gestion con el maestro caido: aviso fuerte y el nombre del
 * maestro viejo escrito a mano. El boton no se activa hasta que coincide.
 */
@Composable
private fun TakeoverDialog(
    change: ManagerChange,
    onConfirm: (confirm: String) -> Unit,
    onCancel: () -> Unit,
) {
    val from = change.from ?: return
    val target = FleetManagerRules.label(change.target)
    val old = FleetManagerRules.label(from)
    var typed by remember(change.target.id) { mutableStateOf("") }
    val matches = FleetManagerRules.confirmMatches(typed, from)
    AlertDialog(
        onDismissRequest = { if (!change.busy) onCancel() },
        icon = { IconTile(NetGripIcons.Router, Tone.DANGER) },
        title = { Text(tr("¿Tomar la gestión desde {0}?", target)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    tr("Úsalo solo si {0} se ha perdido o no va a volver. {1} pasa a gestionar la flota sin que {0} la entregue: las contraseñas que guardaba se quedan en él.", old, target),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    tr("Cada router seguirá a {0} cuando des su contraseña. Si {1} vuelve, se queda en solo lectura hasta pasarlo a miembro.", target, old),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    label = { Text(tr("Escribe {0} para confirmar", old)) },
                    singleLine = true,
                    enabled = !change.busy,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                change.error?.let { error ->
                    Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(typed) },
                enabled = matches && !change.busy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) {
                if (change.busy) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text(tr("Tomar la gestión"))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel, enabled = !change.busy) { Text(tr("Cancelar")) }
        },
    )
}

/** Confirmacion de "Pasar a miembro" en un maestro sustituido. */
@Composable
private fun LeaveFleetDialog(leave: LeaveFleet, successor: String, onConfirm: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = { if (!leave.busy) onCancel() },
        icon = { IconTile(NetGripIcons.Router, Tone.WARN) },
        title = { Text(tr("¿Pasar a miembro?")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    tr("Este router deja de ser el maestro y sigue a {0}, que hará sus actualizaciones y reinicios.", successor),
                    style = MaterialTheme.typography.bodySmall,
                )
                leave.error?.let { error ->
                    Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(onClick = onConfirm, enabled = !leave.busy) {
                if (leave.busy) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text(tr("Pasar a miembro"))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel, enabled = !leave.busy) { Text(tr("Cancelar")) }
        },
    )
}

/**
 * Dar a un miembro la contrasena root (o el permiso guardado en la app) para
 * que siga al maestro nuevo tras tomar la gestion.
 */
@Composable
private fun MemberTakeoverDialog(
    takeover: MemberTakeover,
    onConfirm: (password: String?) -> Unit,
    onCancel: () -> Unit,
) {
    val member = FleetManagerRules.label(takeover.member)
    val manager = FleetManagerRules.label(takeover.manager)
    var password by remember(takeover.member.id) { mutableStateOf("") }
    var showPassword by rememberPasswordVisible()
    AlertDialog(
        onDismissRequest = { if (!takeover.busy) onCancel() },
        icon = { IconTile(NetGripIcons.Router, Tone.WARN) },
        title = { Text(tr("Contraseña de {0}", member)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    tr("{0} la usa una vez para que {1} lo siga. No se guarda en la app.", manager, member),
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(tr("Contraseña root de {0}", member)) },
                    singleLine = true,
                    enabled = !takeover.busy,
                    visualTransformation = passwordTransformation(showPassword),
                    trailingIcon = { PasswordVisibilityToggle(showPassword, { showPassword = !showPassword }) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (takeover.savedToken) {
                    TextButton(onClick = { onConfirm(null) }, enabled = !takeover.busy) {
                        Text(tr("Usar el permiso de cambios que guarda la app"))
                    }
                }
                takeover.error?.let { error ->
                    Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(password) }, enabled = password.isNotEmpty() && !takeover.busy) {
                if (takeover.busy) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text(tr("Enviar"))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel, enabled = !takeover.busy) { Text(tr("Cancelar")) }
        },
    )
}

@Composable
private fun BatchCard(state: FleetState, viewModel: ShellViewModel) {
    val tasks = state.batch.tasks
    val done = tasks.count { it.status != FleetTaskStatus.PENDING && it.status != FleetTaskStatus.RUNNING }
    NetGripCard(
        eyebrow = tr("Lote"),
        title = tr("Resultado por router"),
        subtitle = if (state.batch.running) {
            tr("{0} de {1} procesados", done, tasks.size)
        } else {
            tr("{0} routers", tasks.size)
        },
        icon = NetGripIcons.Zap,
        iconTone = when {
            state.batch.running -> Tone.ACCENT
            tasks.any { it.status == FleetTaskStatus.FAILED } -> Tone.DANGER
            tasks.any { it.status == FleetTaskStatus.UNCONFIRMED } -> Tone.WARN
            else -> Tone.SUCCESS
        },
        trailing = if (state.batch.running) null else {
            {
                TextButton(onClick = viewModel::clearFleetBatch) { Text(tr("Cerrar")) }
            }
        },
    ) {
        tasks.forEach { task ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        task.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (task.detail.isNotBlank()) {
                        Text(
                            task.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Pill(taskLabel(task.status), taskTone(task.status))
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

private fun taskLabel(status: FleetTaskStatus): String = when (status) {
    FleetTaskStatus.PENDING -> tr("En cola")
    FleetTaskStatus.RUNNING -> tr("Actualizando")
    FleetTaskStatus.UPDATED -> tr("Actualizado")
    FleetTaskStatus.UNCONFIRMED -> tr("Sin confirmar")
    FleetTaskStatus.FAILED -> tr("Error")
    FleetTaskStatus.SKIPPED -> tr("Omitido")
    FleetTaskStatus.CANCELLED -> tr("No ejecutado")
}

private fun taskTone(status: FleetTaskStatus): Tone = when (status) {
    FleetTaskStatus.UPDATED -> Tone.SUCCESS
    FleetTaskStatus.RUNNING, FleetTaskStatus.PENDING -> Tone.ACCENT
    FleetTaskStatus.UNCONFIRMED, FleetTaskStatus.SKIPPED -> Tone.WARN
    FleetTaskStatus.FAILED -> Tone.DANGER
    FleetTaskStatus.CANCELLED -> Tone.NEUTRAL
}

@Composable
private fun NodeCard(node: FleetNodeDto, state: FleetState, viewModel: ShellViewModel, session: SessionViewModel?) {
    NetGripCard(
        eyebrow = if (node.name.isNotBlank()) node.name else tr("Router"),
        title = node.address.ifBlank { node.id },
        subtitle = when {
            !node.reachable && node.error.isNullOrBlank() -> tr("Sin comprobar")
            !node.reachable -> tr("No responde")
            node.currentVersion.isNotBlank() -> tr("Versión {0}", node.currentVersion)
            else -> tr("Responde")
        },
        icon = NetGripIcons.Router,
        iconTone = when {
            !node.reachable && node.error.isNullOrBlank() -> Tone.NEUTRAL
            !node.reachable -> Tone.DANGER
            node.updateAvailable -> Tone.ACCENT
            else -> Tone.SUCCESS
        },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PillRow(Modifier.weight(1f)) {
                when {
                    !node.reachable && node.error.isNullOrBlank() -> Pill(tr("Sin datos"), Tone.NEUTRAL)
                    !node.reachable -> Pill(tr("No responde"), Tone.DANGER)
                    else -> Pill(tr("Responde"), Tone.SUCCESS)
                }
                if (node.manager || (node.id.isNotBlank() && node.id == state.managerId)) {
                    Pill(tr("Maestro"), Tone.ACCENT, dot = false)
                }
                if (node.updateAvailable) {
                    Pill(tr("Actualización a {0}", node.latestVersion), Tone.ACCENT)
                }
                if (node.needsPassword) {
                    Pill(tr("Necesita su contraseña"), Tone.WARN)
                }
            }
            TextButton(
                onClick = { viewModel.checkFleetNode(node.id) },
                enabled = !state.checkingAll && state.checkingId == null && !state.batch.running,
            ) {
                if (state.checkingId == node.id) {
                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                } else {
                    Text(tr("Comprobar"))
                }
            }
        }
        node.error?.takeIf { it.isNotBlank() }?.let { error ->
            Spacer(Modifier.height(4.dp))
            Text(
                error,
                style = MonoStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val manager = state.managerRef
        if (node.needsPassword && session != null && manager != null && session.access != DeviceAccess.VIEWER) {
            Spacer(Modifier.height(4.dp))
            AdaptiveRow(
                trailing = {
                    OutlinedButton(
                        onClick = { session.beginMemberTakeover(FleetRefDto(node.id, node.name, node.address), manager) },
                        enabled = session.memberTakeover == null,
                        shape = RoundedCornerShape(12.dp),
                    ) { Text(tr("Dar contraseña")) }
                },
            ) {
                Text(
                    tr("Sigue al maestro anterior hasta que des su contraseña."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            session.memberTakeover?.takeIf { it.member.id == node.id }?.let { takeover ->
                MemberTakeoverDialog(
                    takeover = takeover,
                    onConfirm = { password -> session.confirmMemberTakeover(password) { viewModel.loadFleet() } },
                    onCancel = session::cancelMemberTakeover,
                )
            }
        }
    }
}

@Composable
private fun DiscoveryCard(
    state: FleetState,
    viewModel: ShellViewModel,
    networks: List<SavedNetwork>,
    currentNetworkId: String?,
    onAdoptDevice: (url: String, name: String, networkId: String?) -> Unit,
) {
    var adopting by remember { mutableStateOf<DiscoveredPeerDto?>(null) }
    NetGripCard(
        eyebrow = tr("Descubrimiento"),
        title = tr("Routers que se anuncian en la LAN"),
        subtitle = when {
            !state.discoveryEnabled -> tr("Apagado en este equipo")
            state.discovered.isEmpty() -> tr("Encendido, nadie nuevo")
            else -> tr("{0} sin añadir", state.discovered.size)
        },
        icon = NetGripIcons.Network,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                tr("Escuchar anuncios de la flota"),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Switch(
                checked = state.discoveryEnabled,
                onCheckedChange = viewModel::setFleetDiscovery,
            )
        }
        if (state.discovered.isEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(
                if (state.discoveryEnabled) {
                    tr("Ningún router nuevo se ha anunciado todavía.")
                } else {
                    tr("Enciende el descubrimiento para ver routers con el descubrimiento activo.")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        state.discovered.forEach { peer ->
            Spacer(Modifier.height(10.dp))
            // La version va bajo la direccion y "Adoptar" baja de linea si no
            // cabe: en una sola fila la IP con el puerto se partia en dos.
            AdaptiveRow(
                trailing = {
                    if (state.canManage) {
                        TextButton(
                            onClick = { adopting = peer },
                            enabled = state.adopting == null,
                        ) {
                            if (state.adopting == peer.id) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            } else {
                                Text(tr("Adoptar"))
                            }
                        }
                    }
                },
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        peer.name.ifBlank { peer.id },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        listOfNotNull(
                            peer.address.ifBlank { null },
                            peer.port.takeIf { it > 0 }?.toString(),
                        ).joinToString(":"),
                        style = MonoStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (peer.version.isNotBlank()) {
                        Pill(peer.version, Tone.NEUTRAL)
                    }
                }
            }
        }
    }
    adopting?.takeIf { state.canManage }?.let { peer ->
        AdoptDialog(
            peer = peer,
            networks = networks,
            currentNetworkId = currentNetworkId,
            busy = state.adopting != null,
            onAdopt = { name, password, networkId ->
                viewModel.adoptFleetPeer(peer, name, password) { request ->
                    onAdoptDevice(SiteRules.urlFromFleetAddress(request.address), name, networkId)
                }
                adopting = null
            },
            onDismiss = { adopting = null },
        )
    }
}

@Composable
private fun AdoptDialog(
    peer: DiscoveredPeerDto,
    networks: List<SavedNetwork>,
    currentNetworkId: String?,
    busy: Boolean,
    onAdopt: (name: String, password: String, networkId: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(peer.id) { mutableStateOf(peer.name.ifBlank { peer.id }) }
    var password by remember(peer.id) { mutableStateOf("") }
    var networkId by remember(peer.id, currentNetworkId) {
        mutableStateOf(currentNetworkId ?: networks.firstOrNull()?.id)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Añadir a la flota")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    tr(
                        tr("El panel entrará en {0} con esta contraseña antes de añadirlo. Si no entra, no se guarda nada."),
                        FleetRules.hostPort(peer.address, peer.port),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(tr("Nombre")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                var showPassword by rememberPasswordVisible()
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(tr("Contraseña del router")) },
                    singleLine = true,
                    visualTransformation = passwordTransformation(showPassword),
                    trailingIcon = { PasswordVisibilityToggle(showPassword, { showPassword = !showPassword }) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (networks.isEmpty()) {
                    Text(
                        tr("No hay redes en la app: se creará una con este router."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        tr("Añadirlo también a esta red"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        networks.forEach { network ->
                            FilterChip(
                                selected = network.id == networkId,
                                onClick = { networkId = network.id },
                                label = { Text(network.name) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onAdopt(name, password, networkId) },
                enabled = !busy && name.isNotBlank() && password.isNotBlank(),
            ) {
                Text(tr("Adoptar"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Cancelar")) }
        },
    )
}

/** Resultado por nodo del ultimo reinicio de flota (#961). */
@Composable
private fun RebootRowsCard(rows: List<dev.gnacho.netgrip.data.dto.FleetActionRowDto>) {
    NetGripCard(
        eyebrow = tr("Reinicio"),
        title = tr("Resultado por router"),
        subtitle = tr("Lo que respondió cada nodo, en orden"),
        icon = NetGripIcons.Refresh,
    ) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        row.name.ifBlank { row.id },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    row.error?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                val tone = when (row.state) {
                    "applied" -> Tone.SUCCESS
                    "rolled_back", "unconfirmed" -> Tone.WARN
                    "failed" -> Tone.DANGER
                    else -> Tone.NEUTRAL
                }
                val label = when (row.state) {
                    "applied" -> tr("Reiniciado")
                    "rolled_back" -> tr("Deshecho")
                    "unconfirmed" -> tr("Sin confirmar")
                    "failed" -> tr("Falló")
                    "skipped" -> tr("Omitido")
                    else -> row.state
                }
                Pill(label, tone, dot = false)
            }
        }
    }
}

/**
 * Si todos los nodos sirven el mismo WiFi. El veredicto lo calcula el panel
 * entrando en cada router: la app no sondea nada, solo cuenta lo que trae. Con
 * un unico nodo no hay nada que comparar y la tarjeta no se dibuja.
 */
@Composable
private fun WifiDriftCard(drift: FleetWifiDriftDto?) {
    if (!WifiDriftRules.showsCard(drift)) return
    val verdict = WifiDriftRules.verdict(drift)
    val tone = when (verdict) {
        Verdict.EQUAL -> Tone.SUCCESS
        Verdict.SSID_MISMATCH -> Tone.DANGER
        Verdict.KEY_MISMATCH -> Tone.DANGER
        Verdict.INCOMPLETE -> Tone.WARN
    }

    NetGripCard(
        eyebrow = tr("Roaming"),
        title = tr("WiFi de la flota"),
        subtitle = when (verdict) {
            Verdict.EQUAL -> tr("Todos los nodos sirven el mismo WiFi")
            Verdict.SSID_MISMATCH -> tr("Un nodo sirve redes distintas")
            Verdict.KEY_MISMATCH -> tr("Mismas redes, con alguna contraseña distinta")
            Verdict.INCOMPLETE -> tr("Falta algún nodo por contestar")
        },
        icon = NetGripIcons.Wifi,
        iconTone = tone,
    ) {
        WifiDriftRules.members(drift).forEach { member ->
            val ssids = WifiDriftRules.ssids(member)
            InfoRow(
                if (member.local) tr("{0} (este router)", member.name.ifBlank { member.id }) else member.name.ifBlank { member.id },
                when {
                    !member.reachable -> member.error.ifBlank { tr("Sin respuesta") }
                    ssids.isEmpty() -> tr("Sin WiFi")
                    else -> ssids.joinToString(", ")
                },
                valueColor = if (member.reachable) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.error
                },
            )
        }
        Spacer(Modifier.size(10.dp))
        Text(
            when (verdict) {
                Verdict.SSID_MISMATCH -> tr("El móvil no salta entre puntos que anuncian redes distintas: iguala los SSID desde el panel.")
                Verdict.KEY_MISMATCH -> tr("Los SSID coinciden pero la contraseña no: el móvil fallará al cambiar de punto.")
                Verdict.INCOMPLETE -> tr("Con un nodo sin contestar, que el resto coincida no prueba que la flota esté igual.")
                Verdict.EQUAL -> tr("SSID, cifrado y contraseñas coinciden en todos los nodos.")
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (WifiDriftRules.keysUnknown(drift)) {
            Spacer(Modifier.size(6.dp))
            Text(
                tr("Las contraseñas no se pudieron comparar: algún nodo no dio su huella."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
