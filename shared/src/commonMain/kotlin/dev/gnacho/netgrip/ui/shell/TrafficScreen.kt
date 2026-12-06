package dev.gnacho.netgrip.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.gnacho.netgrip.data.dto.ClientDto
import dev.gnacho.netgrip.data.dto.DpiAppDto
import dev.gnacho.netgrip.data.dto.DpiProtocolDto
import dev.gnacho.netgrip.domain.format.Formats
import dev.gnacho.netgrip.domain.traffic.TrafficPoint
import dev.gnacho.netgrip.domain.traffic.TrafficRow
import dev.gnacho.netgrip.domain.traffic.TrafficRules
import dev.gnacho.netgrip.presentation.ShellViewModel
import dev.gnacho.netgrip.presentation.TrafficState
import dev.gnacho.netgrip.ui.common.Banner
import dev.gnacho.netgrip.ui.common.CardDivider
import dev.gnacho.netgrip.ui.common.EmptyStateView
import dev.gnacho.netgrip.ui.common.ErrorBox
import dev.gnacho.netgrip.ui.common.LoadingBox
import dev.gnacho.netgrip.ui.common.NetGripCard
import dev.gnacho.netgrip.ui.common.NetGripIcons
import dev.gnacho.netgrip.ui.common.PercentBar
import dev.gnacho.netgrip.ui.common.Pill
import dev.gnacho.netgrip.ui.common.Tone
import dev.gnacho.netgrip.ui.theme.MonoStyle
import dev.gnacho.netgrip.i18n.tr

/**
 * Trafico: quien y que consume la conexion, segun la contabilidad del router.
 *
 * Los bytes de esta pantalla los conto nlbwmon (por dispositivo y protocolo) o
 * netifyd (por aplicacion). La app no calcula tasas a partir de ellos ni
 * rellena huecos: si el router no mide algo, se dice.
 */
@Composable
fun TrafficScreen(viewModel: ShellViewModel) {
    val state by viewModel.traffic.collectAsState()
    val policies by viewModel.policies.collectAsState()
    var policyDevice by remember { mutableStateOf<ClientDto?>(null) }
    LaunchedEffect(Unit) {
        viewModel.ensureTraffic()
        viewModel.ensurePolicies()
    }

    when {
        state.loading && !state.loaded -> LoadingBox(tr("Leyendo la contabilidad del router"))
        state.error != null && state.devices.isEmpty() && state.apps.isEmpty() && state.dpi == null ->
            ErrorBox(state.error!!) { viewModel.loadTraffic() }
        else -> {
            val devices = TrafficRules.deviceRows(state.devices, state.names)
            val apps = TrafficRules.appRows(state.apps)
            val protocols = TrafficRules.protocolRows(state.dpi?.protocols)
            val dpiApps = TrafficRules.dpiAppRows(state.dpiApps)
            val points = TrafficRules.points(state.timeline?.buckets.orEmpty())
            val deviceTotal = devices.sumOf { it.total }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item { AccountingCard(state, devices.size, apps.size) }
                item { DevicesCard(devices, deviceTotal, state.names.isNotEmpty()) }
                itemsIndexed(devices) { index, row ->
                    DeviceRowCard(
                        row = row,
                        share = Formats.percent(row.total, deviceTotal),
                        last = index == devices.lastIndex,
                    )
                }
                item { ProtocolsCard(apps) }
                item {
                    PoliciesCard(state.clients, state.names, policies) { client ->
                        viewModel.clearPolicyFeedback()
                        policyDevice = client
                    }
                }
                item { DpiCard(state, protocols, dpiApps) }
                item { TimelineCard(points, state.timeline?.totals?.total ?: 0) }
                state.error?.let { message -> item { Banner(message, Tone.WARN) } }
            }
        }
    }

    policyDevice?.let { device ->
        PolicySheet(
            device = device,
            viewModel = viewModel,
            state = policies,
            onDismiss = {
                policyDevice = null
                viewModel.clearPolicyFeedback()
            },
        )
    }
}

@Composable
private fun AccountingCard(state: TrafficState, devices: Int, apps: Int) {
    val probe = state.nlbwmon
    val (subtitle, tone) = when {
        probe == null -> tr("Sin leer") to Tone.NEUTRAL
        !probe.installed -> tr("No está instalado en este equipo") to Tone.NEUTRAL
        !probe.running -> tr("Instalado pero parado") to Tone.WARN
        else -> tr("{0} dispositivos y {1} protocolos contados", devices, apps) to Tone.SUCCESS
    }
    NetGripCard(
        eyebrow = tr("Contabilidad"),
        title = tr("Lo cuenta el router"),
        subtitle = subtitle,
        icon = NetGripIcons.ChartColumn,
        iconTone = tone,
    ) {
        if (probe == null) {
            Text(
                tr("Sin datos todavía."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }
        if (!probe.installed) {
            Text(
                tr("El desglose por dispositivo y por protocolo sale de nlbwmon, que este ") +
                    tr("router no tiene instalado, así que no hay nada que enseñar. Las cifras ") +
                    tr("no se estiman en el teléfono."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }
        if (!probe.running) {
            Banner(
                tr("nlbwmon está instalado pero parado: no está contando tráfico nuevo."),
                Tone.WARN,
            )
            Spacer(Modifier.height(8.dp))
        }
        Text(
            listOfNotNull(
                tr("histórico {0} d", probe.preallocDays).takeIf { probe.preallocDays > 0 },
                tr("guarda cada {0} s", probe.commitInterval).takeIf { probe.commitInterval > 0 },
                tr("{0} ficheros", probe.generations).takeIf { probe.generations > 0 },
            ).ifEmpty { listOf(tr("sin ajustes que mostrar")) }.joinToString(" · "),
            style = MonoStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DevicesCard(devices: List<TrafficRow>, total: Long, namesResolved: Boolean) {
    NetGripCard(
        eyebrow = tr("Por dispositivo"),
        title = tr("Quién ha movido más"),
        subtitle = when {
            devices.isEmpty() -> tr("Sin tráfico contado")
            else -> tr("{0} en total", Formats.bytes(total))
        },
        icon = NetGripIcons.Users,
    ) {
        if (devices.isEmpty()) {
            EmptyStateView(
                title = tr("Sin datos por dispositivo"),
                body = tr("nlbwmon solo cuenta mientras está funcionando, y los contadores WiFi ") +
                    tr("del punto de acceso solo ven las estaciones asociadas a él. En cuanto ") +
                    tr("pase tráfico aparecerá aquí."),
                icon = NetGripIcons.ChartColumn,
            )
        } else {
            Text(
                tr("Bytes contados por nlbwmon. La descarga y la subida son desde el punto de vista del dispositivo."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!namesResolved) {
                Spacer(Modifier.height(4.dp))
                Text(
                    tr("No se pudieron leer los nombres de los equipos: se muestran por IP o MAC."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun DeviceRowCard(row: TrafficRow, share: Int, last: Boolean) {
    NetGripCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    row.label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (row.detail.isNotBlank()) {
                    Text(
                        row.detail,
                        style = MonoStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Pill(text = "$share %", tone = Tone.NEUTRAL)
        }
        Spacer(Modifier.height(8.dp))
        PercentBar(fraction = share / 100f)
        Spacer(Modifier.height(6.dp))
        Text(
            listOfNotNull(
                "↓ ${Formats.bytes(row.down)}",
                "↑ ${Formats.bytes(row.up)}",
                tr("{0} conexiones", row.connections).takeIf { row.connections > 0 },
            ).joinToString("  "),
            style = MonoStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!last) Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun ProtocolsCard(apps: List<TrafficRow>) {
    NetGripCard(
        eyebrow = tr("Por protocolo"),
        title = tr("Qué tipo de tráfico"),
        subtitle = if (apps.isEmpty()) tr("Sin protocolos contados") else tr("{0} protocolos", apps.size),
        icon = NetGripIcons.Layers,
    ) {
        if (apps.isEmpty()) {
            Text(
                tr(
                    "nlbwmon nombra el protocolo con su base de datos (HTTPS, QUIC, DNS...). Todavía no hay filas.",
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            val total = apps.sumOf { it.total }
            apps.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        row.label,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        Formats.bytes(row.total),
                        style = MonoStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "${Formats.percent(row.total, total)} %",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(6.dp))
                PercentBar(fraction = Formats.percent(row.total, total) / 100f)
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun DpiCard(state: TrafficState, protocols: List<DpiProtocolDto>, apps: List<DpiAppDto>) {
    val dpi = state.dpi
    NetGripCard(
        eyebrow = tr("Aplicaciones"),
        title = tr("Qué apps usan la conexión"),
        subtitle = when {
            dpi == null -> tr("Sin leer")
            !dpi.applicable -> tr("netifyd no está activo")
            apps.isEmpty() -> tr("Sin aplicaciones identificadas")
            else -> tr("{0} aplicaciones · {1}", apps.size, Formats.bytes(dpi.totalBytes))
        },
        icon = NetGripIcons.DeviceAppliance,
    ) {
        if (dpi == null) {
            Text(
                tr("Sin datos todavía."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }
        if (!dpi.applicable) {
            Text(
                tr("Este equipo no tiene netifyd en marcha, así que no hay DPI que leer. ") +
                    tr("nlbwmon sí puede seguir contando por protocolo."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }
        if (protocols.isEmpty() && apps.isEmpty()) {
            Text(
                tr("netifyd está activo pero no ha identificado flujos: puede que no haya ") +
                    tr("tráfico reenviado o que el panel no pueda leer las conexiones."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }
        apps.forEach { app ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        app.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        TrafficRules.category(app.category),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        Formats.bytes(app.bytes),
                        style = MonoStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        tr("{0} flujos", app.flows),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        if (apps.isNotEmpty() && protocols.isNotEmpty()) {
            CardDivider()
            Spacer(Modifier.height(8.dp))
        }
        if (protocols.isNotEmpty()) {
            Text(
                tr("Protocolos vistos por nDPI"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            protocols.take(8).forEach { protocol ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        protocol.name,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        Formats.bytes(protocol.bytes),
                        style = MonoStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

@Composable
private fun TimelineCard(points: List<TrafficPoint>, total: Long) {
    NetGripCard(
        eyebrow = tr("Últimas 24 horas"),
        title = tr("Cómo se reparte"),
        subtitle = if (points.isEmpty()) tr("Sin cubos todavía") else tr("{0} contados", Formats.bytes(total)),
        icon = NetGripIcons.Clock,
    ) {
        if (points.isEmpty()) {
            Text(
                tr("netifyd agrega el tráfico en cubos de 5 minutos y los guarda en memoria: ") +
                    tr("tras reiniciar el panel empieza de cero."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@NetGripCard
        }
        val visible = points.takeLast(24)
        val max = visible.maxOf { it.bytes }.coerceAtLeast(1)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(90.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            visible.forEach { point ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(fraction = (point.bytes.toFloat() / max).coerceIn(0.02f, 1f))
                        .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                visible.first().label,
                style = MonoStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                tr("cada 5 minutos"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                visible.last().label,
                style = MonoStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            tr("Bytes por cubo, tal como los mide el router. No se convierten en tasas."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
