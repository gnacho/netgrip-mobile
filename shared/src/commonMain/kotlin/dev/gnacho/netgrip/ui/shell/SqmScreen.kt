package dev.gnacho.netgrip.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.gnacho.netgrip.data.dto.BufferbloatResultDto
import dev.gnacho.netgrip.domain.format.Formats
import dev.gnacho.netgrip.presentation.ShellViewModel
import dev.gnacho.netgrip.ui.common.Banner
import dev.gnacho.netgrip.ui.common.EmptyStateView
import dev.gnacho.netgrip.ui.common.ErrorBox
import dev.gnacho.netgrip.ui.common.IconTile
import dev.gnacho.netgrip.ui.common.InfoRow
import dev.gnacho.netgrip.ui.common.LoadingBox
import dev.gnacho.netgrip.ui.common.NetGripCard
import dev.gnacho.netgrip.ui.common.NetGripIcons
import dev.gnacho.netgrip.ui.common.Pill
import dev.gnacho.netgrip.ui.common.Tone
import dev.gnacho.netgrip.i18n.tr

/**
 * SQM y lag bajo carga. Todo lo que se muestra lo midio el router: la app no
 * recalcula notas ni tasas, y si el router deshace un cambio lo dice con su
 * motivo.
 */
@Composable
fun SqmScreen(viewModel: ShellViewModel) {
    val state by viewModel.sqm.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var confirmApply by remember { mutableStateOf<ApplyRequest?>(null) }
    var enabled by remember(state.probe?.active) { mutableStateOf(state.probe?.active ?: false) }
    var download by remember(state.probe?.download) { mutableStateOf(state.probe?.download.orEmpty()) }
    var upload by remember(state.probe?.upload) { mutableStateOf(state.probe?.upload.orEmpty()) }
    var profile by remember(state.probe?.profile) { mutableStateOf(state.probe?.profile.orEmpty()) }

    LaunchedEffect(Unit) { viewModel.ensureSqm() }
    val feedback = state.actionError ?: state.actionMessage
    LaunchedEffect(feedback) {
        if (feedback != null) {
            snackbarHostState.showSnackbar(feedback)
            viewModel.clearSqmFeedback()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when {
            state.loading && !state.loaded -> LoadingBox()
            state.error != null && state.probe == null -> ErrorBox(state.error!!) { viewModel.loadSqm() }
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    SqmStatusCard(
                        installed = state.probe?.installed == true,
                        active = state.probe?.active == true,
                        running = state.probe?.running == true,
                        iface = state.probe?.iface.orEmpty(),
                        download = state.probe?.download.orEmpty(),
                        upload = state.probe?.upload.orEmpty(),
                        qdisc = state.probe?.qdisc.orEmpty(),
                        script = state.probe?.script.orEmpty(),
                        hasWan = state.probe?.hasWan != false,
                    )
                }
                if (state.probe?.installed == true) {
                    item {
                        SqmFormCard(
                            enabled = enabled,
                            download = download,
                            upload = upload,
                            profile = profile,
                            busy = state.applying,
                            onEnabled = { enabled = it },
                            onDownload = { download = it },
                            onUpload = { upload = it },
                            onProfile = { profile = it },
                            onApply = {
                                confirmApply = ApplyRequest(enabled, download, upload, profile)
                            },
                        )
                    }
                }
                item {
                    BufferbloatCard(
                        testing = state.testing,
                        result = state.lastResult ?: state.history.firstOrNull(),
                        onRun = viewModel::runBufferbloatTest,
                    )
                }
                if (state.history.size > 1) {
                    item {
                        Text(
                            tr("Mediciones anteriores"),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    items(state.history.drop(1).take(10)) { entry ->
                        BufferbloatRow(entry)
                    }
                }
                if (state.probe?.installed != true && state.probe != null) {
                    item {
                        EmptyStateView(
                            title = tr("SQM no está instalado"),
                            body = tr(
                                "Instala sqm-scripts en el router (paquetes) y vuelve a entrar aquí para repartir el ancho de banda y quitar el lag bajo carga.",
                            ),
                            icon = NetGripIcons.ChartColumn,
                        )
                    }
                }
            }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
        )
    }

    confirmApply?.let { request ->
        AlertDialog(
            onDismissRequest = { confirmApply = null },
            icon = { IconTile(NetGripIcons.ChartColumn, Tone.ACCENT) },
            title = { Text(if (request.enabled) tr("Activar SQM") else tr("Desactivar SQM")) },
            text = {
                Text(
                    if (request.enabled) {
                        tr(
                            tr("El router aplicará SQM con {0} kbit/s de bajada y {1} kbit/s de subida. Si el cambio te deja sin conexión, el panel lo deshace solo en dos minutos."),
                            request.download.ifBlank { tr("sin tasa") },
                            request.upload.ifBlank { tr("sin tasa") },
                        )
                    } else {
                        tr("El router dejará de repartir el ancho de banda. El lag bajo carga puede volver.")
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val r = request
                        confirmApply = null
                        viewModel.applySqm(r.enabled, r.download, r.upload, r.profile)
                    },
                    shape = RoundedCornerShape(12.dp),
                ) { Text(if (request.enabled) tr("Aplicar") else tr("Desactivar")) }
            },
            dismissButton = { TextButton(onClick = { confirmApply = null }) { Text(tr("Cancelar")) } },
        )
    }
}

private data class ApplyRequest(
    val enabled: Boolean,
    val download: String,
    val upload: String,
    val profile: String,
)

@Composable
private fun SqmStatusCard(
    installed: Boolean,
    active: Boolean,
    running: Boolean,
    iface: String,
    download: String,
    upload: String,
    qdisc: String,
    script: String,
    hasWan: Boolean,
) {
    NetGripCard(
        eyebrow = tr("Tráfico"),
        title = tr("Reparto del ancho de banda"),
        subtitle = when {
            !installed -> tr("sqm-scripts no está instalado")
            active && running -> tr("Activo en {0}", iface)
            active -> tr("Configurado, pero no está corriendo")
            else -> tr("Desactivado")
        },
        icon = NetGripIcons.ChartColumn,
        iconTone = if (active && running) Tone.SUCCESS else Tone.NEUTRAL,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(if (installed) tr("Instalado") else tr("Sin instalar"), if (installed) Tone.SUCCESS else Tone.NEUTRAL, dot = false)
            Pill(if (active) tr("Activo") else tr("Inactivo"), if (active) Tone.SUCCESS else Tone.WARN, dot = false)
            if (!hasWan) Pill(tr("Sin WAN"), Tone.WARN, dot = false)
        }
        Spacer(Modifier.size(10.dp))
        if (download.isNotBlank()) InfoRow(tr("Bajada"), "$download kbit/s")
        if (upload.isNotBlank()) InfoRow(tr("Subida"), "$upload kbit/s")
        if (qdisc.isNotBlank()) InfoRow(tr("Cola"), qdisc)
        if (script.isNotBlank()) InfoRow(tr("Script"), script)
    }
}

@Composable
private fun SqmFormCard(
    enabled: Boolean,
    download: String,
    upload: String,
    profile: String,
    busy: Boolean,
    onEnabled: (Boolean) -> Unit,
    onDownload: (String) -> Unit,
    onUpload: (String) -> Unit,
    onProfile: (String) -> Unit,
    onApply: () -> Unit,
) {
    NetGripCard(eyebrow = tr("Ajustes"), title = tr("Tasas de SQM"), icon = NetGripIcons.Settings) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(tr("Activar SQM"), style = MaterialTheme.typography.bodyMedium)
                Text(
                    tr("Recorta la línea a la velocidad real para que la cola no se llene."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = enabled, onCheckedChange = onEnabled, enabled = !busy)
        }
        Spacer(Modifier.size(10.dp))
        OutlinedTextField(
            value = download,
            onValueChange = onDownload,
            label = { Text(tr("Bajada (kbit/s)")) },
            singleLine = true,
            enabled = !busy,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.size(8.dp))
        OutlinedTextField(
            value = upload,
            onValueChange = onUpload,
            label = { Text(tr("Subida (kbit/s)")) },
            singleLine = true,
            enabled = !busy,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.size(8.dp))
        OutlinedTextField(
            value = profile,
            onValueChange = onProfile,
            label = { Text(tr("Perfil (opcional)")) },
            singleLine = true,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.size(12.dp))
        Button(
            onClick = onApply,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) {
            if (busy) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            } else {
                Text(tr("Aplicar"))
            }
        }
    }
}

@Composable
private fun BufferbloatCard(
    testing: Boolean,
    result: BufferbloatResultDto?,
    onRun: () -> Unit,
) {
    NetGripCard(
        eyebrow = tr("Lag bajo carga"),
        title = tr("Bufferbloat"),
        subtitle = tr("El router llena la línea y mide cuánto sube la latencia."),
        icon = NetGripIcons.Clock,
        iconTone = Tone.VIOLET,
    ) {
        if (result != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                GradeBadge(result.grade)
                Column {
                    InfoRow(tr("En reposo"), "${Formats.decimal(result.baselineMs, 1)} ms")
                    InfoRow(tr("Con carga"), "${Formats.decimal(result.loadedMs, 1)} ms")
                    InfoRow(tr("Añadido"), "${Formats.decimal(result.deltaMs, 1)} ms")
                }
            }
            if (result.timestamp.isNotBlank()) {
                Spacer(Modifier.size(6.dp))
                Text(
                    result.timestamp,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.size(10.dp))
        }
        OutlinedButton(
            onClick = onRun,
            enabled = !testing,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) {
            if (testing) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(tr("Midiendo (unos 30 s)"))
            } else {
                Icon(NetGripIcons.Clock, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (result == null) tr("Medir ahora") else tr("Volver a medir"))
            }
        }
        if (result != null && result.grade.startsWith("C")) {
            Spacer(Modifier.size(10.dp))
            Banner(
                tr("Con nota {0} la cola se llena: activa SQM a la velocidad real de tu línea.", result.grade),
                Tone.WARN,
            )
        }
    }
}

@Composable
private fun GradeBadge(grade: String) {
    val tone = when {
        grade.startsWith("A") -> Tone.SUCCESS
        grade.startsWith("B") -> Tone.TEAL
        grade.startsWith("C") -> Tone.WARN
        else -> Tone.DANGER
    }
    Pill(grade.ifBlank { "-" }, tone, dot = false)
}

@Composable
private fun BufferbloatRow(entry: BufferbloatResultDto) {
    NetGripCard(
        modifier = Modifier.fillMaxWidth(),
        title = entry.timestamp.ifBlank { tr("Medición") },
        subtitle = tr("{0} ms en reposo, {1} ms con carga", Formats.decimal(entry.baselineMs, 1), Formats.decimal(entry.loadedMs, 1)),
        icon = NetGripIcons.Clock,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(tr("Nota {0}", entry.grade.ifBlank { "-" }), Tone.NEUTRAL, dot = false)
            Pill("+${Formats.decimal(entry.deltaMs, 1)} ms", Tone.NEUTRAL, dot = false)
        }
    }
}
