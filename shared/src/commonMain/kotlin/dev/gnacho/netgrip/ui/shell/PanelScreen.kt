package dev.gnacho.netgrip.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.gnacho.netgrip.domain.sites.DeviceNameRules
import dev.gnacho.netgrip.data.dto.BoardDto
import dev.gnacho.netgrip.data.dto.ClientDto
import dev.gnacho.netgrip.data.dto.EthPortDto
import dev.gnacho.netgrip.data.dto.ModeDto
import dev.gnacho.netgrip.data.dto.SystemDto
import dev.gnacho.netgrip.data.dto.WanDto
import dev.gnacho.netgrip.domain.format.Formats
import dev.gnacho.netgrip.domain.history.TrafficRange
import dev.gnacho.netgrip.domain.history.TrafficSeries
import dev.gnacho.netgrip.domain.panel.HealthLevel
import dev.gnacho.netgrip.domain.panel.HealthReason
import dev.gnacho.netgrip.domain.panel.HealthScore
import dev.gnacho.netgrip.domain.panel.HealthScoreCalculator
import dev.gnacho.netgrip.domain.panel.HealthTone
import dev.gnacho.netgrip.domain.ports.PortsInsight
import dev.gnacho.netgrip.presentation.ShellViewModel
import dev.gnacho.netgrip.ui.common.Badge
import dev.gnacho.netgrip.ui.common.BadgeTone
import dev.gnacho.netgrip.ui.common.CardDivider
import dev.gnacho.netgrip.ui.common.EmptyStateView
import dev.gnacho.netgrip.ui.common.ErrorBox
import dev.gnacho.netgrip.ui.common.GaugeRing
import dev.gnacho.netgrip.ui.common.InfoRow
import dev.gnacho.netgrip.ui.common.InlineWarning
import dev.gnacho.netgrip.ui.common.LoadingBox
import dev.gnacho.netgrip.ui.common.MeterBar
import dev.gnacho.netgrip.ui.common.NetGripCard
import dev.gnacho.netgrip.ui.common.NetGripIcons
import dev.gnacho.netgrip.ui.common.Pill
import dev.gnacho.netgrip.ui.common.PillRow
import dev.gnacho.netgrip.ui.common.SegmentedControl
import dev.gnacho.netgrip.ui.common.Tone
import dev.gnacho.netgrip.ui.common.content
import dev.gnacho.netgrip.ui.common.TrafficChart
import dev.gnacho.netgrip.ui.theme.MonoStyle
import dev.gnacho.netgrip.ui.theme.netGrip
import dev.gnacho.netgrip.i18n.tr

@Composable
fun PanelScreen(viewModel: ShellViewModel) {
    val state by viewModel.panel.collectAsState()
    LaunchedEffect(Unit) { viewModel.ensurePanel() }

    val health = remember(state.system, state.wan, state.mode) {
        HealthScoreCalculator.compute(state.system, state.wan, state.mode)
    }
    val samples = remember(state.history) { TrafficSeries.fromHistory(state.history) }
    var range by remember { mutableStateOf(TrafficRange.SIX_HOURS) }

    when {
        state.loading && !state.loaded -> LoadingBox()
        state.error != null && state.board == null && state.system == null && state.wan == null ->
            ErrorBox(state.error!!) { viewModel.loadPanel() }
        else -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            state.error?.let { message -> item { InlineWarning(message) } }
            item { HealthCard(health) }
            item { TrafficCard(samples, range) { range = it } }
            item { EquipmentCard(state.board) }
            item { InternetCard(state.wan, state.mode) }
            item { ResourcesCard(state.system) }
            item { ChassisCard(state.ports) }
            item { ClientsSummaryCard(state.clients) }
        }
    }
}

@Composable
private fun HealthCard(health: HealthScore) {
    val tone = when (health.tone) {
        HealthTone.OK -> Tone.SUCCESS
        HealthTone.WARN -> Tone.WARN
        HealthTone.DANGER -> Tone.DANGER
    }
    NetGripCard(
        eyebrow = tr("Estado general"),
        title = healthLabel(health.level),
        subtitle = tr("Estimación con WAN, memoria, flash y carga"),
        icon = NetGripIcons.Activity,
        iconTone = tone,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GaugeRing(
                fraction = health.score / 100f,
                color = tone.content(),
                size = 104.dp,
                strokeWidth = 9.dp,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        health.score.toString(),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        tr("de 100"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.netGrip.faint,
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                if (health.reasons.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill(tr("Sin avisos"), Tone.SUCCESS)
                    }
                    Text(
                        tr("Todo funciona como debe."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    health.reasons.take(3).forEach { reason ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                            Pill(tr("Aviso"), Tone.WARN, dot = false)
                            Text(
                                reasonText(reason),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (health.reasons.size > 3) {
                        Text(
                            tr("y {0} más", health.reasons.size - 3),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.netGrip.faint,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TrafficCard(
    samples: List<dev.gnacho.netgrip.domain.history.TrafficSample>,
    range: TrafficRange,
    onRangeChange: (TrafficRange) -> Unit,
) {
    val window = remember(samples, range) { TrafficSeries.window(samples, range) }
    NetGripCard(
        eyebrow = tr("Tráfico del puente LAN"),
        title = tr("Tráfico de la red"),
        icon = NetGripIcons.Activity,
        iconTone = Tone.ACCENT,
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            SegmentedControl(
                options = TrafficRange.entries.map { it to it.label },
                selected = range,
                onSelect = onRangeChange,
            )
        }
        Spacer(Modifier.size(10.dp))
        if (window.size < 2) {
            EmptyStateView(
                title = tr("Sin histórico todavía"),
                body = tr("El router guarda una muestra cada 5 minutos. La gráfica aparece en cuanto haya dos."),
                icon = NetGripIcons.Activity,
            )
        } else {
            TrafficChart(
                rx = window.map { it.rxRate },
                tx = window.map { it.txRate },
                times = window.map { it.timestamp },
                rxLabel = tr("Entrada"),
                txLabel = tr("Salida"),
            )
            Spacer(Modifier.size(10.dp))
            CardDivider()
            Spacer(Modifier.size(10.dp))
            // Las cifras saltan de linea si no caben juntas; en una Row sin
            // pesos se pisaban unas a otras en pantallas estrechas.
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = SpreadWithMinGap,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TrafficMetric(tr("Entrada"), Formats.bytes(TrafficSeries.transferred(window, rx = true)), MaterialTheme.netGrip.chartRx)
                TrafficMetric(tr("Salida"), Formats.bytes(TrafficSeries.transferred(window, rx = false)), MaterialTheme.netGrip.chartTx)
                TrafficMetric(tr("Pico"), Formats.rate(TrafficSeries.peakBytesPerSecond(window)), MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

/**
 * Reparte como SpaceBetween, pero declara 16 dp de hueco minimo: FlowRow lo usa
 * para decidir cuando saltar de linea, asi las cifras nunca quedan pegadas.
 */
private val SpreadWithMinGap = object : Arrangement.Horizontal {
    override val spacing = 16.dp

    override fun Density.arrange(
        totalSize: Int,
        sizes: IntArray,
        layoutDirection: LayoutDirection,
        outPositions: IntArray,
    ) {
        with(Arrangement.SpaceBetween) { arrange(totalSize, sizes, layoutDirection, outPositions) }
    }
}

@Composable
private fun TrafficMetric(label: String, value: String, color: Color) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.netGrip.faint)
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = color,
            maxLines = 1,
        )
    }
}

@Composable
private fun EquipmentCard(board: BoardDto?) {
    NetGripCard(
        eyebrow = tr("Equipo"),
        title = DeviceNameRules.effectiveName(board) ?: tr("Router"),
        subtitle = board?.model?.takeIf { it.isNotBlank() },
        icon = NetGripIcons.Router,
        iconTone = Tone.TEAL,
    ) {
        // Con nombre visible propio el hostname ya no sale en el titulo.
        val hostname = board?.hostname?.trim().orEmpty()
        if (board?.displayNameCustom == true && hostname.isNotBlank()) {
            InfoRow(tr("Hostname"), hostname, mono = true)
        }
        InfoRow(tr("Firmware"), firmwareLabel(board))
        InfoRow(tr("Kernel"), board?.kernel?.takeIf { it.isNotBlank() } ?: tr("Sin dato"), mono = true)
    }
}

private fun firmwareLabel(board: BoardDto?): String {
    val release = board?.release ?: return tr("Sin dato")
    val name = listOfNotNull(release.distribution, release.version).filter { it.isNotBlank() }.joinToString(" ")
    return name.ifBlank { tr("Sin dato") }
}

@Composable
private fun InternetCard(wan: WanDto?, mode: ModeDto?) {
    NetGripCard(
        eyebrow = tr("Conexión"),
        title = tr("Internet"),
        icon = NetGripIcons.Cable,
        iconTone = Tone.ACCENT,
    ) {
        val isAp = mode?.effectiveRole == "ap"
        when {
            isAp -> Text(
                tr("Este equipo trabaja como punto de acceso. La salida a Internet la da el router principal."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            wan == null -> Text(
                tr("Sin datos de la WAN."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            !wan.present -> Text(
                tr("No hay una WAN configurada en este equipo."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> {
                PillRow {
                    Pill(if (wan.up) tr("Conectada") else tr("Caída"), if (wan.up) Tone.SUCCESS else Tone.DANGER)
                    if (wan.uptime > 0) Pill(tr("Activa {0}", Formats.uptime(wan.uptime)), Tone.NEUTRAL, dot = false)
                }
                Spacer(Modifier.size(8.dp))
                InfoRow(tr("Dirección IP"), wan.ipv4.joinToString(", ").ifBlank { tr("Sin dirección") }, mono = true)
                InfoRow(tr("Puerta de enlace"), wan.gateway?.takeIf { it.isNotBlank() } ?: tr("Sin dato"), mono = true)
                InfoRow(tr("DNS"), wan.dns.joinToString(", ").ifBlank { tr("Sin dato") }, mono = true)
            }
        }
    }
}

@Composable
private fun ResourcesCard(system: SystemDto?) {
    NetGripCard(
        eyebrow = tr("Sistema"),
        title = tr("Recursos"),
        icon = NetGripIcons.DeviceOther,
        iconTone = Tone.VIOLET,
    ) {
        if (system == null) {
            Text(
                tr("Sin datos del sistema."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }
        val load = Formats.load(system.load)
        InfoRow(tr("Carga 1/5/15"), load.ifBlank { tr("Sin dato") }, mono = true)
        if (system.memory.total > 0) {
            val usedPct = Formats.percent(system.memory.total - system.memory.available, system.memory.total)
            val tone = when {
                usedPct >= 90 -> BadgeTone.DANGER
                usedPct >= 75 -> BadgeTone.WARN
                else -> BadgeTone.OK
            }
            InfoRow(
                tr("Memoria"),
                tr("{0} de {1} ({2} %)", Formats.bytes(system.memory.total - system.memory.available), Formats.bytes(system.memory.total), usedPct).replace(" %", "\u00A0%"),
            )
            Spacer(Modifier.size(4.dp))
            MeterBar(usedPct / 100f, when (tone) {
                BadgeTone.DANGER -> MaterialTheme.colorScheme.error
                BadgeTone.WARN -> MaterialTheme.netGrip.warn
                else -> MaterialTheme.netGrip.success
            })
            Spacer(Modifier.size(8.dp))
        }
        if (system.root.total > 0) {
            val freePct = Formats.percent(system.root.free, system.root.total)
            val tone = when {
                freePct <= 10 -> BadgeTone.DANGER
                freePct <= 20 -> BadgeTone.WARN
                else -> BadgeTone.OK
            }
            InfoRow(
                tr("Flash"),
                tr("Libre {0} de {1} ({2} %)", Formats.kib(system.root.free), Formats.kib(system.root.total), freePct).replace(" %", "\u00A0%"),
            )
            Spacer(Modifier.size(4.dp))
            MeterBar(1f - freePct / 100f, when (tone) {
                BadgeTone.DANGER -> MaterialTheme.colorScheme.error
                BadgeTone.WARN -> MaterialTheme.netGrip.warn
                else -> MaterialTheme.netGrip.success
            })
            Spacer(Modifier.size(8.dp))
        }
        InfoRow(tr("Encendido"), Formats.uptime(system.uptime))
    }
}

@Composable
private fun ChassisCard(ports: List<EthPortDto>) {
    NetGripCard(
        eyebrow = tr("Ethernet"),
        title = tr("Chasis"),
        subtitle = if (ports.isEmpty()) null else tr("{0} de {1} puertos activos", PortsInsight.activeCount(ports), ports.size),
        icon = NetGripIcons.Ports,
        iconTone = Tone.TEAL,
    ) {
        if (ports.isEmpty()) {
            Text(
                tr("Sin datos de puertos Ethernet."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }
        ports.forEach { port ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    port.name,
                    modifier = Modifier.width(46.dp),
                    style = MonoStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // El rotulo WAN acompana al estado y salta de linea con el, asi
                // el estado no se parte letra a letra junto a las dos pills.
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        when {
                            !port.up -> tr("Sin enlace")
                            PortsInsight.isDegradedLink(port) -> tr("Enlace por debajo de 1 Gb/s")
                            else -> tr("Conectado")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (port.wan) Badge(tr("WAN"), BadgeTone.NEUTRAL)
                }
                Badge(
                    if (port.up) Formats.speed(port.speedMbps) else tr("Sin enlace"),
                    if (port.up) (if (PortsInsight.isDegradedLink(port)) BadgeTone.WARN else BadgeTone.OK) else BadgeTone.NEUTRAL,
                )
            }
        }
    }
}

@Composable
private fun ClientsSummaryCard(clients: List<ClientDto>) {
    val band24 = clients.count { it.type == "wifi24" }
    val band5 = clients.count { it.type == "wifi5" }
    val cable = clients.count { it.type == "cable" }
    NetGripCard(
        eyebrow = tr("Dispositivos"),
        title = tr("Clientes conectados"),
        subtitle = if (clients.isEmpty()) null else tr("{0} en total", clients.size),
        icon = NetGripIcons.Clients,
        iconTone = Tone.SUCCESS,
    ) {
        if (clients.isEmpty()) {
            Text(
                tr("No hay clientes conectados."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }
        PillRow {
            Pill(tr("{0} en 2,4 GHz", band24), Tone.SUCCESS)
            Pill(tr("{0} en 5 GHz", band5), Tone.ACCENT)
            Pill(tr("{0} por cable", cable), Tone.NEUTRAL)
        }
        clients.firstOrNull { it.self }?.let { own ->
            Spacer(Modifier.size(8.dp))
            Text(
                tr("Este móvil: {0}", own.ip ?: own.mac),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun healthLabel(level: HealthLevel): String = when (level) {
    HealthLevel.EXCELLENT -> tr("Excelente")
    HealthLevel.GOOD -> tr("Buena")
    HealthLevel.ATTENTION -> tr("Atención")
    HealthLevel.CRITICAL -> tr("Crítica")
}

private fun reasonText(reason: HealthReason): String = when (reason) {
    HealthReason.NoInternet -> tr("Sin Internet en la WAN.")
    is HealthReason.Memory -> tr("Memoria usada al {0} %.", reason.usedPct)
    is HealthReason.Flash -> tr("Queda un {0} % de flash libre.", reason.freePct)
    HealthReason.Load -> tr("Carga del sistema alta.")
    HealthReason.WifiOff -> tr("Todas las radios WiFi están apagadas.")
}
