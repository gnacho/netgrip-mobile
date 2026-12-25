package dev.gnacho.netgrip.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.gnacho.netgrip.i18n.tr
import dev.gnacho.netgrip.presentation.SessionViewModel
import dev.gnacho.netgrip.ui.login.PairSheet

/**
 * "Nueva red": una red vacia con nombre, o una red nueva a partir del enlace
 * de emparejamiento de su router (`netgrip pair`). Sin la segunda via, el
 * escaner del QR solo existia antes de guardar la primera red (#137).
 */
@Composable
fun NewNetworkDialog(
    viewModel: SessionViewModel,
    onDismiss: () -> Unit,
) {
    var pairing by remember { mutableStateOf(false) }
    if (pairing) {
        PairSheet(
            viewModel = viewModel,
            intoNewNetwork = true,
            onDismiss = {
                viewModel.dismissLinkPairing()
                onDismiss()
            },
            onPaired = onDismiss,
        )
        return
    }

    var value by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Nueva red")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it.take(40) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(tr("Nombre")) },
                )
                Text(
                    tr("O añade la red con el enlace o el QR que imprime netgrip pair en su router."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = {
                        // Un error viejo de otro intento no debe salir en la hoja.
                        viewModel.dismissLinkPairing()
                        pairing = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) { Text(tr("Usar un enlace de emparejamiento")) }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    viewModel.addNetwork(value)
                    onDismiss()
                },
                enabled = value.isNotBlank(),
            ) { Text(tr("Crear")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancelar")) } },
    )
}
