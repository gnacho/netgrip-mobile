package dev.gnacho.netgrip.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.gnacho.netgrip.i18n.tr
import dev.gnacho.netgrip.presentation.ConfirmOrigin
import dev.gnacho.netgrip.presentation.PendingConfirm
import dev.gnacho.netgrip.ui.common.NetGripCard
import dev.gnacho.netgrip.ui.common.NetGripIcons
import dev.gnacho.netgrip.ui.common.Tone

/**
 * Los cambios estan puestos pero el router los deshara si no se confirman.
 * El router solo abre una ventana a la vez, asi que esta tarjeta sirve a
 * cualquier pantalla que la arme y solo cambia el aviso segun de donde venga.
 */
@Composable
internal fun PendingConfirmCard(
    pending: PendingConfirm,
    onKeep: () -> Unit,
    onRevert: () -> Unit,
) {
    NetGripCard(
        eyebrow = tr("Sin confirmar"),
        title = tr("Los cambios se deshacen en {0} s", pending.secondsLeft),
        subtitle = when (pending.origin) {
            ConfirmOrigin.WIFI ->
                tr("Si el móvil sigue conectado por esta WiFi, confirma para conservarlos.")

            ConfirmOrigin.CHANGES ->
                tr("Si el router sigue respondiendo, confirma para que el cambio deshecho no vuelva.")

            ConfirmOrigin.REMOTE ->
                tr("Si la app sigue llegando al router, confirma para conservar el permiso.")
        },
        icon = NetGripIcons.Clock,
        iconTone = Tone.WARN,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onKeep,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f),
            ) { Text(tr("Mantener")) }
            OutlinedButton(
                onClick = onRevert,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f),
            ) { Text(tr("Deshacer")) }
        }
    }
}
