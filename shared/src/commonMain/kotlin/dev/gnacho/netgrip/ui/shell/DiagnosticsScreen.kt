package dev.gnacho.netgrip.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import dev.gnacho.netgrip.data.dto.LedDto
import dev.gnacho.netgrip.data.dto.ThermalProbeDto
import dev.gnacho.netgrip.data.dto.LogEntryDto
import dev.gnacho.netgrip.presentation.DiagnosticsState
import dev.gnacho.netgrip.presentation.ShellViewModel
import dev.gnacho.netgrip.domain.settings.PreferenceRules
import dev.gnacho.netgrip.domain.thermal.ThermalRules
import dev.gnacho.netgrip.ui.common.Banner
import dev.gnacho.netgrip.ui.common.CardDivider
import dev.gnacho.netgrip.ui.common.EmptyStateView
import dev.gnacho.netgrip.ui.common.ErrorBox
import dev.gnacho.netgrip.ui.common.InfoRow
import dev.gnacho.netgrip.ui.common.InlineWarning
import dev.gnacho.netgrip.ui.common.LoadingBox
import dev.gnacho.netgrip.ui.common.NetGripCard
import dev.gnacho.netgrip.ui.common.NetGripIcons
import dev.gnacho.netgrip.ui.common.Pill
import dev.gnacho.netgrip.ui.common.SegmentedControl
import dev.gnacho.netgrip.ui.common.ToggleRow
import dev.gnacho.netgrip.ui.common.Tone
import dev.gnacho.netgrip.ui.theme.MonoStyle
import dev.gnacho.netgrip.ui.theme.netGrip
import dev.gnacho.netgrip.i18n.tr
import kotlin.math.roundToInt

/**
 * Diagnostico: el registro del sistema y los LEDs del router, las dos lecturas
 * que sirve el panel (`/api/logs` y `/api/leds`). Nada de esta pantalla escribe
 * en el equipo.
 */
@Composable
fun DiagnosticsScreen(viewModel: ShellViewModel) {
    val state by viewModel.diagnostics.collectAsState()
    LaunchedEffect(Unit) { viewModel.ensureDiagnostics() }

    when {
        state.loading && !state.loaded -> LoadingBox()
        state.error != null && state.logs.isEmpty() && state.leds.isEmpty() ->
            ErrorBox(state.error!!) { viewModel.loadDiagnostics() }
        else -> {
            var filter by remember(state.filter) { mutableStateOf(state.filter) }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    ToolsCards(viewModel, state)
                }
                item { ThermalCard(state.thermal) }
                item {
                    NetGripCard(
                        eyebrow = tr("Registro"),
                        title = tr("Lo último del sistema"),
                        subtitle = if (state.logTotal > 0) {
                            tr("{0} de {1} líneas", state.logs.size, state.logTotal)
                        } else {
                            tr("Sin líneas")
                        },
                        icon = NetGripIcons.Diagnostics,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = filter,
                                onValueChange = { filter = it },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                label = { Text(tr("Filtrar por texto")) },
                            )
                            IconButton(onClick = { viewModel.loadDiagnostics(filter) }) {
                                Icon(NetGripIcons.Refresh, contentDescription = tr("Buscar"))
                            }
                        }
                        if (state.logs.isEmpty()) {
                            Text(
                                tr("No hay líneas que coincidan."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 12.dp),
                            )
                        }
                    }
                }
                items(state.logs) { entry -> LogRow(entry) }
                item {
                    NetGripCard(
                        eyebrow = tr("Luces"),
                        title = tr("LEDs del equipo"),
                        subtitle = if (state.ledsApplicable) {
                            tr("{0} configurados", state.leds.size)
                        } else {
                            tr("Este equipo no expone LEDs")
                        },
                        icon = NetGripIcons.Wifi,
                    ) {
                        if (state.leds.isEmpty()) {
                            Text(
                                if (state.ledsApplicable) tr("Sin LEDs configurados.") else tr("No aplica en este equipo."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (state.ledsApplicable && state.leds.isNotEmpty()) {
                            // El estado sale del brillo que leyo el router: si
                            // ninguno es legible no se afirma que esten
                            // apagadas, se deja el interruptor en apagado.
                            val allOff = PreferenceRules.ledsAllOff(state.leds)
                            ToggleRow(
                                title = tr("Luces apagadas"),
                                subtitle = if (allOff == null) {
                                    tr("El router no informa del brillo de estas luces.")
                                } else {
                                    tr("Apaga todas las luces del equipo sin tocar sus triggers.")
                                },
                                checked = allOff == true,
                                onChange = { off -> viewModel.setLedsOff(off) },
                                enabled = !state.ledsBusy,
                            )
                            state.ledsError?.let {
                                Spacer(Modifier.size(8.dp))
                                InlineWarning(it)
                            }
                            state.ledsMessage?.let {
                                Spacer(Modifier.size(8.dp))
                                Text(
                                    it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                items(state.leds) { led -> LedRow(led) }
            }
        }
    }
}

@Composable
private fun LogRow(entry: LogEntryDto) {
    NetGripCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Pill(
                text = entry.level.ifBlank { "log" },
                tone = when (entry.level.lowercase()) {
                    "err", "crit", "alert", "emerg" -> Tone.DANGER
                    "warn", "warning" -> Tone.WARN
                    else -> Tone.NEUTRAL
                },
            )
            Text(
                text = entry.tag.ifBlank { "—" },
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = entry.ts,
                style = MonoStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            text = entry.message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun LedRow(led: LedDto) {
    NetGripCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = led.name.ifBlank { led.section },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            led.on?.let { on ->
                Pill(text = if (on) tr("Encendido") else tr("Apagado"), tone = if (on) Tone.SUCCESS else Tone.NEUTRAL)
            }
        }
        Text(
            text = listOfNotNull(
                led.trigger?.takeIf { it.isNotBlank() }?.let { tr("trigger {0}", it) },
                led.dev?.takeIf { it.isNotBlank() }?.let { tr("dev {0}", it) },
                led.sysfs.takeIf { it.isNotBlank() },
            ).joinToString(" · "),
            style = MonoStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/**
 * Comprobacion del router y pruebas puntuales. Nada de esto escribe en el
 * equipo: solo lanza lo que el router ya sabe medir y muestra su respuesta.
 */
@Composable
private fun ToolsCards(viewModel: ShellViewModel, state: DiagnosticsState) {
    var test by remember { mutableStateOf("ping") }
    var host by remember { mutableStateOf("1.1.1.1") }
    var query by remember { mutableStateOf("example.org") }
    var resolver by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("443") }

    NetGripCard(
        eyebrow = tr("Comprobación"),
        title = tr("Estado del router"),
        subtitle = state.selfTest?.let { if (it.allOk) tr("Todo responde") else tr("Hay algo que revisar") }
            ?: tr("Sin comprobar"),
        icon = NetGripIcons.CircleCheck,
        iconTone = when {
            state.selfTest == null -> Tone.NEUTRAL
            state.selfTest.allOk -> Tone.SUCCESS
            else -> Tone.WARN
        },
    ) {
        state.selfTest?.let { selfTest ->
            selfTest.checks.forEach { check ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Pill(
                        when {
                            check.ok -> tr("Correcto")
                            check.info -> tr("Sin confirmar")
                            else -> tr("Falla")
                        },
                        when {
                            check.ok -> Tone.SUCCESS
                            check.info -> Tone.WARN
                            else -> Tone.DANGER
                        },
                    )
                    Column(Modifier.weight(1f)) {
                        Text(check.key, style = MaterialTheme.typography.titleSmall)
                        if (check.detail.isNotBlank()) {
                            Text(
                                check.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Spacer(Modifier.size(4.dp))
            }
            val tools = selfTest.tools
            Text(
                tr("Herramientas: ") + listOfNotNull(
                    "ping".takeIf { tools.ping },
                    "traceroute".takeIf { tools.traceroute },
                    "nslookup".takeIf { tools.nslookup },
                    "dig".takeIf { tools.dig },
                ).ifEmpty { listOf(tr("ninguna")) }.joinToString(", "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.size(8.dp))
        OutlinedButton(
            onClick = viewModel::loadSelfTest,
            enabled = !state.selfTestBusy,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) {
            if (state.selfTestBusy) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            } else {
                Icon(NetGripIcons.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("Comprobar ahora"))
            }
        }
    }

    Spacer(Modifier.size(12.dp))

    NetGripCard(
        eyebrow = tr("Prueba puntual"),
        title = tr("Ping, ruta, DNS o puerto"),
        subtitle = tr("Lo ejecuta el router y devuelve su medición"),
        icon = NetGripIcons.Activity,
        iconTone = Tone.ACCENT,
    ) {
        SegmentedControl(
            options = listOf(
                "ping" to tr("Ping"),
                "traceroute" to tr("Ruta"),
                "dns" to tr("DNS"),
                "tcp" to tr("Puerto"),
            ),
            selected = test,
            onSelect = { test = it },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.size(8.dp))
        when (test) {
            "ping", "traceroute" -> OutlinedTextField(
                value = host,
                onValueChange = { host = it },
                label = { Text(tr("Host o IP")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            "dns" -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(tr("Nombre a resolver")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = resolver,
                    onValueChange = { resolver = it },
                    label = { Text(tr("Resolver (opcional)")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            else -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text(tr("Host o IP")) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = port,
                    onValueChange = { port = it.filter { ch -> ch.isDigit() }.take(5) },
                    label = { Text(tr("Puerto")) },
                    singleLine = true,
                    modifier = Modifier.weight(0.6f),
                )
            }
        }
        Spacer(Modifier.size(10.dp))
        Button(
            onClick = {
                when (test) {
                    "ping" -> viewModel.runDiagnostic("ping", host = host.trim(), count = 4)
                    "traceroute" -> viewModel.runDiagnostic("traceroute", host = host.trim())
                    "dns" -> viewModel.runDiagnostic(
                        "dns",
                        query = query.trim(),
                        resolver = resolver.trim(),
                    )
                    else -> viewModel.runDiagnostic(
                        "tcp",
                        host = host.trim(),
                        port = port.toIntOrNull() ?: 0,
                    )
                }
            },
            enabled = state.toolRunning == null && host.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
        ) {
            if (state.toolRunning != null) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(tr("Ejecutando"))
            } else {
                Text(tr("Ejecutar"))
            }
        }
        state.toolError?.let { error ->
            Spacer(Modifier.size(8.dp))
            Banner(error, Tone.DANGER)
        }
        if (state.toolResult.isNotEmpty()) {
            Spacer(Modifier.size(10.dp))
            CardDivider()
            Spacer(Modifier.size(8.dp))
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    state.toolResult.forEach { line ->
                        Text(
                            line,
                            style = MonoStyle,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            Spacer(Modifier.size(8.dp))
            TextButton(onClick = viewModel::clearToolResult) { Text(tr("Limpiar")) }
        }
    }
}

/**
 * Temperaturas y ventilador del router. Es una lectura: la curva del
 * ventilador se toca en el panel web, que es donde se ve el efecto. Un equipo
 * sin sondas no dibuja nada, que es el caso de casi cualquier router de
 * sobremesa.
 */
@Composable
private fun ThermalCard(probe: ThermalProbeDto?) {
    if (!ThermalRules.hasData(probe)) return
    val readings = ThermalRules.readings(probe)
    val hottest = readings.firstOrNull()
    val fan = ThermalRules.fan(probe)
    val cooling = ThermalRules.activeCooling(probe)
    val hot = hottest != null && ThermalRules.isHot(hottest)

    NetGripCard(
        eyebrow = tr("Temperatura"),
        title = tr("Sondas del equipo"),
        subtitle = hottest?.let { tr("Más caliente: {0}", celsius(it.tempC)) },
        icon = NetGripIcons.Cpu,
        iconTone = if (hot) Tone.DANGER else Tone.NEUTRAL,
    ) {
        readings.forEach { reading ->
            InfoRow(
                reading.name,
                if (reading.critC > 0.0) {
                    tr("{0} · límite {1}", celsius(reading.tempC), celsius(reading.critC))
                } else {
                    celsius(reading.tempC)
                },
                valueColor = if (ThermalRules.isHot(reading)) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                mono = true,
            )
        }
        if (fan != null) {
            Spacer(Modifier.size(10.dp))
            CardDivider()
            Spacer(Modifier.size(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                fan.rpm?.let { Pill(tr("{0} rpm", it), Tone.NEUTRAL) }
                ThermalRules.fanPercent(fan)?.let { Pill(tr("{0} % de giro", it), Tone.NEUTRAL) }
            }
            if (fan.enableDoc.isNotBlank()) {
                Spacer(Modifier.size(6.dp))
                Text(
                    tr("Control del ventilador: {0}", fan.enableDoc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (cooling.isNotEmpty()) {
            Spacer(Modifier.size(10.dp))
            cooling.forEach { device ->
                InfoRow(device.name, tr("escalón {0} de {1}", device.state, device.maxState), mono = true)
            }
            Text(
                tr("El kernel está frenando el equipo para bajar la temperatura."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Grados enteros: la decima de un sensor de router no dice nada. */
private fun celsius(value: Double): String = tr("{0} °C", value.roundToInt())
