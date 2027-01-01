package dev.gnacho.netgrip.ui.shell

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.gnacho.netgrip.domain.fleet.FleetPairRules
import dev.gnacho.netgrip.domain.sites.DeviceNameRules
import dev.gnacho.netgrip.domain.sites.SavedDevice
import dev.gnacho.netgrip.domain.sites.SavedNetwork
import dev.gnacho.netgrip.domain.sites.SiteRules
import dev.gnacho.netgrip.presentation.ConnectResult
import dev.gnacho.netgrip.presentation.SessionViewModel
import dev.gnacho.netgrip.presentation.localNetworkPermissionMessage
import dev.gnacho.netgrip.ui.common.Banner
import dev.gnacho.netgrip.ui.common.CertificateChangeDetails
import dev.gnacho.netgrip.ui.common.CertificateDialog
import dev.gnacho.netgrip.ui.common.EmptyStateView
import dev.gnacho.netgrip.ui.common.IconTile
import dev.gnacho.netgrip.ui.common.NetGripIcons
import dev.gnacho.netgrip.ui.common.Pill
import dev.gnacho.netgrip.ui.common.PillRow
import dev.gnacho.netgrip.ui.common.pairIssueText
import dev.gnacho.netgrip.ui.common.Tone
import dev.gnacho.netgrip.ui.common.PasswordVisibilityToggle
import dev.gnacho.netgrip.ui.common.passwordTransformation
import dev.gnacho.netgrip.ui.common.rememberPasswordVisible
import dev.gnacho.netgrip.ui.theme.MonoStyle
import dev.gnacho.netgrip.ui.theme.netGrip
import kotlinx.coroutines.launch
import dev.gnacho.netgrip.i18n.tr

/** Dos pastillas en la cabecera: red actual y dispositivo actual. */
@Composable
fun SiteChips(
    network: SavedNetwork?,
    device: SavedDevice?,
    onNetworkClick: () -> Unit,
    onDeviceClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SiteChip(
            icon = NetGripIcons.Network,
            label = network?.name ?: tr("Sin red"),
            onClick = onNetworkClick,
            description = tr("Cambiar de red"),
            modifier = Modifier.weight(1f),
        )
        SiteChip(
            icon = NetGripIcons.Router,
            label = device?.label ?: tr("Sin dispositivo"),
            onClick = onDeviceClick,
            description = tr("Cambiar de dispositivo"),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SiteChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Icon(
                NetGripIcons.ChevronDown,
                contentDescription = description,
                modifier = Modifier.size(14.dp),
                tint = MaterialTheme.netGrip.faint,
            )
        }
    }
}

/** Hoja con todas las redes guardadas. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkSheet(viewModel: SessionViewModel, onDismiss: () -> Unit) {
    val sites = viewModel.sites
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<SavedNetwork?>(null) }
    var deleting by remember { mutableStateOf<SavedNetwork?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(tr("Redes"), style = MaterialTheme.typography.headlineSmall)
            Text(
                tr("Cada red agrupa sus routers. Puedes tener tantas como quieras."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ForgetProgress(viewModel)
            if (sites.networks.isEmpty()) {
                EmptyStateView(
                    title = tr("Todavía no hay redes"),
                    body = tr("Crea una red y añade tus routers."),
                    icon = NetGripIcons.Network,
                )
            } else {
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    sites.networks.forEach { network ->
                        NetworkRow(
                            network = network,
                            selected = network.id == sites.currentNetworkId,
                            onSelect = {
                                viewModel.selectNetwork(network.id)
                                onDismiss()
                            },
                            onRename = { renaming = network },
                            onDelete = { deleting = network },
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = { creating = true },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(NetGripIcons.Plus, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("Nueva red"))
            }
        }
    }

    if (creating) {
        NewNetworkDialog(viewModel = viewModel, onDismiss = { creating = false })
    }
    renaming?.let { network ->
        NameDialog(
            title = tr("Renombrar red"),
            initial = network.name,
            confirmLabel = tr("Guardar"),
            onDismiss = { renaming = null },
            onConfirm = { name ->
                viewModel.renameNetwork(network.id, name)
                renaming = null
            },
        )
    }
    deleting?.let { network ->
        ForgetNetworkDialog(
            network = network,
            onDismiss = { deleting = null },
            onConfirm = {
                viewModel.forgetNetwork(network.id)
                deleting = null
            },
        )
    }
}

/**
 * Olvidar una red en este movil, con doble confirmacion: primero se explica
 * lo que pasa y despues hay que escribir el nombre de la red (como al tomar
 * la gestion de la flota). Una flota se olvida entera, nunca router a router.
 */
@Composable
fun ForgetNetworkDialog(
    network: SavedNetwork,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    var step by remember(network.id) { mutableStateOf(1) }
    var typed by remember(network.id) { mutableStateOf("") }
    if (step == 1) {
        val count = network.devices.size
        ConfirmDialog(
            title = tr("¿Olvidar {0}?", network.name),
            body = buildString {
                append(
                    if (count == 1) {
                        tr("Se quitarán de este móvil la red y su router.")
                    } else {
                        tr("Se quitarán de este móvil la red y sus {0} routers a la vez.", count)
                    },
                )
                append("\n\n")
                append(tr("En cada router se revocarán los accesos de este móvil. Si alguno no responde, se olvida igual y se avisa."))
                append("\n\n")
                append(tr("La flota de los routers no cambia: siguen gestionándose entre ellos."))
            },
            confirmLabel = tr("Continuar"),
            onDismiss = onDismiss,
            onConfirm = { step = 2 },
        )
        return
    }
    val matches = SiteRules.forgetConfirmMatches(typed, network.name)
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { IconTile(NetGripIcons.Warning, Tone.DANGER) },
        title = { Text(tr("Olvidar esta red")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    tr("Escribe {0} para confirmar. No se puede deshacer: para volver a usarla habrá que añadir los routers con su contraseña.", network.name),
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    singleLine = true,
                    label = { Text(tr("Nombre de la red")) },
                    isError = typed.isNotBlank() && !matches,
                    supportingText = if (typed.isNotBlank() && !matches) {
                        { Text(tr("Escribe el nombre de {0} para confirmar.", network.name)) }
                    } else {
                        null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                enabled = matches,
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) { Text(tr("Olvidar esta red")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancelar")) } },
    )
}

/**
 * Estado de olvidar una red: mientras se revocan los permisos en sus routers
 * y, al acabar, el aviso con lo que no se pudo revocar.
 */
@Composable
fun ForgetProgress(viewModel: SessionViewModel) {
    val forgetting = viewModel.forgettingNetworkId?.let { viewModel.sites.network(it) }
    val notice = viewModel.forgetNotice
    when {
        forgetting != null -> Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Text(
                tr("Olvidando {0}: revocando los permisos de este móvil en sus routers...", forgetting.name),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // Con routers sin revocar el aviso es un dialogo (SessionDialogs):
        // tiene que verse aunque se haya olvidado desde Ajustes.
        notice != null && notice.failed == 0 -> Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Banner(
                text = notice.text,
                tone = Tone.SUCCESS,
                icon = NetGripIcons.Check,
                actionLabel = tr("Cerrar"),
                onAction = viewModel::clearForgetNotice,
            )
        }
    }
}


@Composable
private fun NetworkRow(
    network: SavedNetwork,
    selected: Boolean,
    onSelect: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                NetGripIcons.Network,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    network.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (network.devices.size == 1) tr("1 dispositivo") else tr("{0} dispositivos", network.devices.size),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (selected) {
                Icon(NetGripIcons.Check, contentDescription = tr("Red actual"), modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
            }
            IconButton(onClick = onRename) {
                Icon(NetGripIcons.Pencil, contentDescription = tr("Renombrar red"), modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onDelete) {
                Icon(NetGripIcons.Trash, contentDescription = tr("Olvidar esta red"), modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/** Hoja con los dispositivos de la red actual. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceSheet(viewModel: SessionViewModel, onDismiss: () -> Unit) {
    val network = viewModel.currentNetwork
    val current = viewModel.currentDevice
    val scope = rememberCoroutineScope()
    var adding by remember { mutableStateOf(false) }
    var connecting by remember { mutableStateOf<SavedDevice?>(null) }
    var certificate by remember { mutableStateOf<DeviceCertificatePrompt?>(null) }
    val message = viewModel.siteMessage

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(tr("Dispositivos"), style = MaterialTheme.typography.headlineSmall)
            Text(
                network?.name ?: tr("Sin red"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (network == null || network.devices.isEmpty()) {
                EmptyStateView(
                    title = tr("Esta red no tiene dispositivos"),
                    body = tr("Añade la dirección del router y sus credenciales."),
                    icon = NetGripIcons.Router,
                )
            } else {
                Column(
                    modifier = Modifier
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    network.devices.forEach { device ->
                        DeviceRow(
                            device = device,
                            selected = device.id == current?.id,
                            manager = device.id == network.fleetManagerId,
                            issue = viewModel.pairIssues[device.id],
                            onSelect = {
                                scope.launch {
                                    when (val result = viewModel.switchToDevice(device.id)) {
                                        ConnectResult.Ok -> onDismiss()
                                        is ConnectResult.Certificate ->
                                            certificate = DeviceCertificatePrompt(device, result.host, result.fingerprint, result.previousFingerprint)
                                        is ConnectResult.Failure -> connecting = device
                                        // El aviso de HTTP sin identificar y el del permiso de red local
                                        // los pinta SessionDialogs.
                                        ConnectResult.Unverified -> Unit
                                        ConnectResult.LocalNetworkDenied -> Unit
                                        // Sin conexion: el aviso queda en siteMessage y tocarlo otra vez reintenta.
                                        is ConnectResult.Offline -> Unit
                                    }
                                }
                            },
                        )
                    }
                }
            }
            if (message != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = { viewModel.clearSiteMessage(); adding = true },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(NetGripIcons.Plus, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("Añadir dispositivo"))
            }
            OutlinedButton(
                onClick = { viewModel.importFleet() },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(NetGripIcons.Layers, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("Importar de la flota"))
            }
        }
    }

    if (adding) {
        DeviceLoginDialog(
            title = tr("Añadir dispositivo"),
            initialUrl = "",
            onDismiss = { adding = false },
            onConnected = {
                adding = false
                onDismiss()
            },
            connect = { url, user, pass, host, fingerprint ->
                viewModel.connectDevice(url, user, pass, host, fingerprint)
            },
        )
    }
    connecting?.let { device ->
        DeviceLoginDialog(
            title = tr("Conectar con {0}", device.label),
            initialUrl = device.url,
            onDismiss = { connecting = null },
            onConnected = {
                connecting = null
                onDismiss()
            },
            connect = { url, user, pass, host, fingerprint ->
                viewModel.connectDevice(url, user, pass, host, fingerprint)
            },
        )
    }
    certificate?.let { prompt ->
        CertificateDialog(
            host = prompt.host,
            fingerprint = prompt.fingerprint,
            previousFingerprint = prompt.previousFingerprint,
            onDismiss = { certificate = null },
            onConfirm = {
                certificate = null
                scope.launch {
                    when (val result = viewModel.switchToDevice(prompt.device.id, prompt.host, prompt.fingerprint)) {
                        ConnectResult.Ok -> onDismiss()
                        is ConnectResult.Certificate ->
                            certificate = DeviceCertificatePrompt(prompt.device, result.host, result.fingerprint, result.previousFingerprint)
                        is ConnectResult.Failure -> connecting = prompt.device
                        // El aviso de HTTP sin identificar y el del permiso de red local
                        // los pinta SessionDialogs.
                        ConnectResult.Unverified -> Unit
                        ConnectResult.LocalNetworkDenied -> Unit
                        // Sin conexion: el aviso queda en siteMessage y tocarlo otra vez reintenta.
                        is ConnectResult.Offline -> Unit
                    }
                }
            },
        )
    }
}

private data class DeviceCertificatePrompt(
    val device: SavedDevice,
    val host: String,
    val fingerprint: String,
    val previousFingerprint: String? = null,
)

@Composable
private fun DeviceRow(
    device: SavedDevice,
    selected: Boolean,
    manager: Boolean,
    issue: FleetPairRules.Issue?,
    onSelect: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect),
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            IconTile(NetGripIcons.Router, if (selected) Tone.ACCENT else Tone.NEUTRAL, size = 34)
            Column(Modifier.weight(1f)) {
                Text(
                    device.label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                DeviceNameRules.listLines(device).model?.let { model ->
                    Text(
                        model,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    device.url,
                    style = MonoStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (issue != null) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            NetGripIcons.Warning,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp).padding(top = 2.dp),
                            tint = MaterialTheme.colorScheme.error,
                        )
                        Text(
                            pairIssueText(issue),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                // Las pills van bajo el texto: a la derecha dejaban al nombre
                // y al modelo sin sitio.
                if (manager || device.role.isNotBlank() || selected) {
                    Spacer(Modifier.height(4.dp))
                    PillRow {
                        if (manager) {
                            Pill(tr("Maestro"), Tone.ACCENT, dot = false)
                        }
                        device.role.takeIf { it.isNotBlank() }?.let { role ->
                            Pill(role.uppercase(), if (selected) Tone.ACCENT else Tone.NEUTRAL, dot = false)
                        }
                        if (selected) {
                            Pill(tr("Conectado"), Tone.SUCCESS)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Alta o conexion de un router sin salir de la app: direccion, usuario y
 * contrasena, con la confirmacion de huella cuando el certificado es nuevo.
 */
@Composable
fun DeviceLoginDialog(
    title: String,
    initialUrl: String,
    onDismiss: () -> Unit,
    onConnected: () -> Unit,
    connect: suspend (url: String, user: String, pass: String, host: String?, fingerprint: String?) -> ConnectResult,
) {
    var url by remember { mutableStateOf(initialUrl) }
    var user by remember { mutableStateOf("root") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var certificate by remember { mutableStateOf<ConnectResult.Certificate?>(null) }
    val scope = rememberCoroutineScope()

    fun submit(host: String? = null, fingerprint: String? = null) {
        if (busy) return
        error = null
        busy = true
        scope.launch {
            when (val result = connect(url, user, password, host, fingerprint)) {
                ConnectResult.Ok -> {
                    busy = false
                    onConnected()
                }
                is ConnectResult.Certificate -> {
                    busy = false
                    certificate = result
                }
                is ConnectResult.Failure -> {
                    busy = false
                    error = result.message
                }
                is ConnectResult.Offline -> {
                    busy = false
                    error = result.message
                }
                ConnectResult.Unverified -> busy = false
                ConnectResult.LocalNetworkDenied -> {
                    busy = false
                    error = localNetworkPermissionMessage()
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (certificate == null) {
                    Text(
                        tr("La contraseña no se guarda. NetGrip crea en el router un acceso de lectura y otro para cambios, y los guarda cifrados en el móvil."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(tr("Dirección")) },
                        placeholder = { Text("192.168.1.3:8080") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    )
                    OutlinedTextField(
                        value = user,
                        onValueChange = { user = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(tr("Usuario")) },
                    )
                    var showPassword by rememberPasswordVisible()
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(tr("Contraseña")) },
                        visualTransformation = passwordTransformation(showPassword),
                        trailingIcon = { PasswordVisibilityToggle(showPassword, { showPassword = !showPassword }) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                } else if (certificate?.previousFingerprint != null) {
                    val cert = certificate!!
                    CertificateChangeDetails(cert.host, cert.previousFingerprint!!, cert.fingerprint)
                } else {
                    val cert = certificate
                    Text(
                        tr("El certificado de {0} no está verificado. Comprueba que la huella coincide con la del router antes de confiar.", cert?.host),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            cert?.fingerprint.orEmpty(),
                            modifier = Modifier.padding(10.dp),
                            style = MonoStyle,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                error?.let { message ->
                    Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            if (certificate == null) {
                Button(onClick = { submit() }, enabled = !busy) {
                    if (busy) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(if (busy) tr("Conectando") else tr("Entrar"))
                }
            } else {
                Button(
                    onClick = { submit(certificate?.host, certificate?.fingerprint) },
                    enabled = !busy,
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) { Text(if (certificate?.previousFingerprint != null) tr("Confiar en el nuevo") else tr("Confiar y entrar")) }
            }
        },
        dismissButton = {
            TextButton(onClick = { if (certificate != null) certificate = null else onDismiss() }) {
                Text(if (certificate != null) tr("Volver") else tr("Cancelar"))
            }
        },
    )
}

@Composable
fun NameDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it.take(40) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(tr("Nombre")) },
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(value) }, enabled = value.isNotBlank()) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancelar")) } },
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { IconTile(NetGripIcons.Warning, Tone.DANGER) },
        title = { Text(title) },
        text = { Text(body, style = MaterialTheme.typography.bodySmall) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancelar")) } },
    )
}
