package dev.gnacho.netgrip.ui.sites

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.gnacho.netgrip.domain.sites.DeviceNameRules
import dev.gnacho.netgrip.domain.sites.SavedDevice
import dev.gnacho.netgrip.i18n.tr
import dev.gnacho.netgrip.presentation.RenameResult
import dev.gnacho.netgrip.presentation.SessionViewModel
import kotlinx.coroutines.launch

/**
 * Cambia el nombre visible del router abierto. El nombre se guarda en el
 * router (lo ven el panel, la flota y otros moviles); la app no guarda nada
 * si el router no lo confirma. El hostname del sistema no cambia.
 */
@Composable
fun DeviceNameDialog(
    viewModel: SessionViewModel,
    device: SavedDevice,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(if (device.displayNameCustom) device.name else "") }
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    val hostname = device.identity.ifBlank { if (device.displayNameCustom) "" else device.name }
    val invalid = DeviceNameRules.error(name)

    fun submit(value: String) {
        busy = true
        failure = null
        scope.launch {
            val result = viewModel.renameDevice(device.id, value)
            busy = false
            when (result) {
                RenameResult.Ok -> onDismiss()
                // Cancelar el bloqueo no es un error: el dialogo sigue abierto.
                RenameResult.Cancelled -> Unit
                RenameResult.Unsupported -> failure = unsupportedRenameMessage()
                is RenameResult.Failed -> failure = result.message
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(tr("Cambiar nombre")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(DeviceNameRules.MAX_CHARS * 2) },
                    singleLine = true,
                    enabled = !busy,
                    isError = invalid != null,
                    label = { Text(tr("Nombre del dispositivo")) },
                    placeholder = hostname.takeIf { it.isNotBlank() }?.let { { Text(it) } },
                    supportingText = {
                        Text(invalid ?: "${DeviceNameRules.length(name)}/${DeviceNameRules.MAX_CHARS}")
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    tr("Se guarda en el router: lo verán el panel, la flota y otros móviles. El hostname no cambia."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (device.displayNameCustom) {
                    TextButton(onClick = { submit("") }, enabled = !busy) {
                        Text(
                            if (hostname.isNotBlank()) {
                                tr("Restablecer al hostname ({0})", hostname)
                            } else {
                                tr("Restablecer al hostname")
                            },
                        )
                    }
                }
                failure?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { submit(name) },
                enabled = !busy && invalid == null && name.isNotBlank() && name.trim() != device.name.takeIf { device.displayNameCustom },
            ) { Text(tr("Guardar")) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(tr("Cancelar")) } },
    )
}

/** Router sin POST /api/system/display-name. */
fun unsupportedRenameMessage(): String =
    tr("Este router necesita una versión más nueva de NetGrip para guardar el nombre. No se ha cambiado nada.")
