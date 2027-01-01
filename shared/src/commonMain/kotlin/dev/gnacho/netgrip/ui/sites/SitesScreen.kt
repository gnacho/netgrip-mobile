package dev.gnacho.netgrip.ui.sites

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.gnacho.netgrip.domain.fleet.FleetPairRules
import dev.gnacho.netgrip.ui.common.pairIssueText
import dev.gnacho.netgrip.domain.sites.DeviceNameRules
import dev.gnacho.netgrip.domain.sites.SavedDevice
import dev.gnacho.netgrip.domain.sites.SavedNetwork
import dev.gnacho.netgrip.presentation.ConnectResult
import dev.gnacho.netgrip.presentation.SessionViewModel
import dev.gnacho.netgrip.ui.common.CertificateDialog
import dev.gnacho.netgrip.ui.common.EmptyStateView
import dev.gnacho.netgrip.ui.common.IconTile
import dev.gnacho.netgrip.ui.common.NetGripIcons
import dev.gnacho.netgrip.ui.common.Pill
import dev.gnacho.netgrip.ui.common.StatusDot
import dev.gnacho.netgrip.ui.common.Tone
import dev.gnacho.netgrip.ui.shell.ForgetNetworkDialog
import dev.gnacho.netgrip.ui.shell.ForgetProgress
import dev.gnacho.netgrip.ui.shell.DeviceLoginDialog
import dev.gnacho.netgrip.ui.shell.NameDialog
import dev.gnacho.netgrip.ui.shell.NewNetworkDialog
import dev.gnacho.netgrip.ui.theme.MonoStyle
import dev.gnacho.netgrip.ui.theme.netGrip
import kotlinx.coroutines.launch
import dev.gnacho.netgrip.i18n.tr

/** Niveles de navegacion: red, sus dispositivos y la configuracion del dispositivo. */
sealed interface SiteLevel {
    data object Networks : SiteLevel
    data class Devices(val networkId: String) : SiteLevel
    data object Device : SiteLevel
    /** Ajustes de la app abiertos desde la lista de redes (#162). */
    data object AppSettings : SiteLevel
}

/** Primer nivel: todas las redes guardadas. */
@Composable
fun NetworksListScreen(
    viewModel: SessionViewModel,
    onOpen: (SavedNetwork) -> Unit,
    onOpenAppSettings: () -> Unit = {},
) {
    val sites = viewModel.sites
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<SavedNetwork?>(null) }
    var deleting by remember { mutableStateOf<SavedNetwork?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        SiteHeader(
            title = tr("Redes"),
            subtitle = if (sites.networks.isEmpty()) {
                tr("Aún no hay redes guardadas")
            } else {
                val networks = sites.networks.size
                val devices = sites.networks.sumOf { it.devices.size }
                when {
                    networks == 1 && devices == 1 -> tr("1 red · 1 dispositivo")
                    networks == 1 -> tr("1 red · {0} dispositivos", devices)
                    devices == 1 -> tr("{0} redes · 1 dispositivo", networks)
                    else -> tr("{0} redes · {1} dispositivos", networks, devices)
                }
            },
            onBack = null,
        ) {
            IconButton(onClick = onOpenAppSettings) {
                Icon(
                    NetGripIcons.Settings,
                    contentDescription = tr("Ajustes de la app"),
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            IconButton(onClick = { creating = true }) {
                Icon(
                    NetGripIcons.Plus,
                    contentDescription = tr("Nueva red"),
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        ForgetProgress(viewModel)

        if (sites.networks.isEmpty()) {
            EmptyStateView(
                title = tr("Sin redes"),
                body = tr("Crea una red y añade sus routers."),
                icon = NetGripIcons.Network,
                actionLabel = tr("Nueva red"),
                onAction = { creating = true },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(sites.networks, key = { it.id }) { network ->
                    NetworkCard(
                        network = network,
                        selected = network.id == sites.currentNetworkId,
                        onOpen = { onOpen(network) },
                        onRename = { renaming = network },
                        onDelete = { deleting = network },
                    )
                }
            }
        }
    }

    if (creating) {
        NewNetworkDialog(viewModel = viewModel, onDismiss = { creating = false })
    }
    renaming?.let { network ->
        NetworkEditDialog(
            network = network,
            onDismiss = { renaming = null },
            onConfirm = { name, note ->
                viewModel.updateNetwork(network.id, name, note)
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

/** Segundo nivel: los dispositivos de la red elegida. */
@Composable
fun DevicesListScreen(
    viewModel: SessionViewModel,
    network: SavedNetwork?,
    onBack: () -> Unit,
    onOpened: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val current = viewModel.currentDevice
    var adding by remember { mutableStateOf(false) }
    var connecting by remember { mutableStateOf<SavedDevice?>(null) }
    var renaming by remember { mutableStateOf<SavedDevice?>(null) }
    var busyId by remember { mutableStateOf<String?>(null) }
    var certificate by remember { mutableStateOf<CertificatePrompt?>(null) }
    val message = viewModel.siteMessage
    val canImport = viewModel.loggedIn && network != null && viewModel.currentNetwork?.id == network.id
    val pairIssues = viewModel.pairIssues

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        SiteHeader(
            title = network?.name ?: tr("Dispositivos"),
            subtitle = when {
                network == null -> tr("La red ya no existe")
                network.devices.isEmpty() -> tr("Sin dispositivos")
                network.devices.size == 1 -> tr("1 dispositivo")
                else -> tr("{0} dispositivos", network.devices.size)
            },
            onBack = onBack,
        ) {
            if (network != null) {
                IconButton(onClick = { viewModel.clearSiteMessage(); adding = true }) {
                    Icon(
                        NetGripIcons.Plus,
                        contentDescription = tr("Añadir dispositivo"),
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (network == null || network.devices.isEmpty()) {
            Column(Modifier.fillMaxSize()) {
                EmptyStateView(
                    title = tr("Esta red no tiene dispositivos"),
                    body = tr("Añade la dirección del router y sus credenciales."),
                    icon = NetGripIcons.Router,
                    actionLabel = if (network != null) tr("Añadir dispositivo") else null,
                    onAction = { if (network != null) adding = true },
                    modifier = Modifier.weight(1f),
                )
                if (canImport) {
                    OutlinedButton(
                        onClick = { viewModel.importFleet() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(NetGripIcons.Layers, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Importar de la flota"))
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(network.devices, key = { it.id }) { device ->
                    DeviceCard(
                        device = device,
                        selected = device.id == current?.id,
                        manager = device.id == network.fleetManagerId,
                        busy = busyId == device.id,
                        issue = pairIssues[device.id],
                        onOpen = {
                            if (device.id == current?.id && viewModel.loggedIn) {
                                onOpened()
                            } else {
                                busyId = device.id
                                scope.launch {
                                    val result = viewModel.switchToDevice(device.id)
                                    busyId = null
                                    when (result) {
                                        ConnectResult.Ok -> onOpened()
                                        is ConnectResult.Certificate ->
                                            certificate = CertificatePrompt(device, result.host, result.fingerprint, result.previousFingerprint)
                                        is ConnectResult.Failure -> connecting = device
                                        // El aviso de HTTP sin identificar y el del permiso de red local
                                        // los pinta SessionDialogs.
                                        ConnectResult.Unverified -> Unit
                                        ConnectResult.LocalNetworkDenied -> Unit
                                        // Sin conexion: el aviso queda en siteMessage y tocarlo otra vez reintenta.
                                        is ConnectResult.Offline -> Unit
                                    }
                                }
                            }
                        },
                        onRename = if (viewModel.canRenameDevice(device.id)) {
                            { renaming = device }
                        } else {
                            null
                        },
                    )
                }
                item {
                    Spacer(Modifier.height(4.dp))
                    if (message != null) {
                        Text(
                            message,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    OutlinedButton(
                        onClick = { viewModel.clearSiteMessage(); adding = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(NetGripIcons.Plus, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Añadir dispositivo"))
                    }
                    if (canImport) {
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
                onOpened()
            },
            connect = { url, user, pass, host, fingerprint ->
                viewModel.connectDevice(url, user, pass, host, fingerprint, networkId = network?.id)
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
                onOpened()
            },
            connect = { url, user, pass, host, fingerprint ->
                viewModel.connectDevice(url, user, pass, host, fingerprint, networkId = network?.id)
            },
        )
    }
    renaming?.let { device ->
        DeviceNameDialog(viewModel = viewModel, device = device, onDismiss = { renaming = null })
    }
    certificate?.let { prompt ->
        CertificateDialog(
            host = prompt.host,
            fingerprint = prompt.fingerprint,
            previousFingerprint = prompt.previousFingerprint,
            onDismiss = { certificate = null },
            onConfirm = {
                certificate = null
                busyId = prompt.device.id
                scope.launch {
                    val result = viewModel.switchToDevice(prompt.device.id, prompt.host, prompt.fingerprint)
                    busyId = null
                    when (result) {
                        ConnectResult.Ok -> onOpened()
                        is ConnectResult.Certificate ->
                            certificate = CertificatePrompt(prompt.device, result.host, result.fingerprint, result.previousFingerprint)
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

private data class CertificatePrompt(
    val device: SavedDevice,
    val host: String,
    val fingerprint: String,
    val previousFingerprint: String? = null,
)

@Composable
internal fun SiteHeader(
    title: String,
    subtitle: String?,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(
                    NetGripIcons.ChevronLeft,
                    contentDescription = tr("Volver"),
                    modifier = Modifier.size(22.dp),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        } else {
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        actions()
    }
}

@Composable
private fun NetworkCard(
    network: SavedNetwork,
    selected: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconTile(
                NetGripIcons.Network,
                if (selected) Tone.ACCENT else Tone.NEUTRAL,
                size = 40,
            )
            Spacer(Modifier.width(12.dp))
            // La pill va bajo el nombre: en la fila, junto a los dos botones,
            // dejaba al nombre sin sitio en pantallas estrechas.
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    network.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (network.devices.size == 1) tr("1 dispositivo") else tr("{0} dispositivos", network.devices.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (network.note.isNotBlank()) {
                    Text(
                        network.note,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (selected) {
                    Spacer(Modifier.height(2.dp))
                    Pill(tr("Actual"), Tone.SUCCESS)
                }
            }
            IconButton(onClick = onRename) {
                Icon(
                    NetGripIcons.Pencil,
                    contentDescription = tr("Renombrar red"),
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    NetGripIcons.Trash,
                    contentDescription = tr("Olvidar esta red"),
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun DeviceCard(
    device: SavedDevice,
    selected: Boolean,
    manager: Boolean,
    busy: Boolean,
    issue: FleetPairRules.Issue?,
    onOpen: () -> Unit,
    onRename: (() -> Unit)?,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconTile(NetGripIcons.Router, if (selected) Tone.ACCENT else Tone.TEAL, size = 40)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        device.label,
                        modifier = Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (manager) {
                        Pill(tr("Maestro"), Tone.ACCENT, dot = false)
                    }
                    device.role.takeIf { it.isNotBlank() }?.let { role ->
                        Pill(role.uppercase(), Tone.NEUTRAL, dot = false)
                    }
                }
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
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (issue != null) {
                    Spacer(Modifier.height(2.dp))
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
                        )
                    }
                }
            }
            when {
                busy -> CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                selected -> StatusDot(Tone.SUCCESS)
            }
            if (onRename != null) {
                IconButton(onClick = onRename) {
                    Icon(
                        NetGripIcons.Pencil,
                        contentDescription = tr("Cambiar nombre"),
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * Nombre y nota de acceso de una red. La nota dice como se llega a ella (LAN,
 * FRP, Tailscale...) para no tener que recordarlo; no cambia la conexion.
 */
@Composable
private fun NetworkEditDialog(
    network: SavedNetwork,
    onDismiss: () -> Unit,
    onConfirm: (name: String, note: String) -> Unit,
) {
    var name by remember { mutableStateOf(network.name) }
    var note by remember { mutableStateOf(network.note) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Editar red")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    singleLine = true,
                    label = { Text(tr("Nombre")) },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(80) },
                    singleLine = true,
                    label = { Text(tr("Cómo se conecta")) },
                    placeholder = { Text(tr("LAN, FRP, Tailscale...")) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    tr("Es una nota para ti: no cambia cómo conecta la app."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(name, note) }, enabled = name.isNotBlank()) { Text(tr("Guardar")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancelar")) } },
    )
}
