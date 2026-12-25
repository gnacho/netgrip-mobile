package dev.gnacho.netgrip.ui.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.gnacho.netgrip.presentation.SessionViewModel
import dev.gnacho.netgrip.presentation.UiState
import dev.gnacho.netgrip.i18n.tr

/**
 * Emparejamiento con un enlace `netgrip://pair?...`. El enlace lo imprime el
 * router (`netgrip pair --url ...`) y trae la URL y un token con su rol: no
 * hay contrasena que escribir ni que guardar. Se puede pegar a mano o llegar
 * aqui desde el propio enlace.
 */
@Composable
fun PairSheet(
    viewModel: SessionViewModel,
    onDismiss: () -> Unit,
    initialLink: String = "",
    intoNewNetwork: Boolean = false,
    onPaired: () -> Unit = {},
) {
    var link by remember { mutableStateOf(initialLink) }
    val busy = viewModel.uiState is UiState.Loading
    // Con sesion abierta la hoja no desaparece sola al emparejar (la de
    // acceso si, porque se va la pantalla entera): se cierra cuando sube el
    // contador de emparejamientos, no con cualquier paso por Ready.
    val pairedAtOpen = remember { viewModel.pairCount }
    LaunchedEffect(viewModel.pairCount) {
        if (viewModel.pairCount != pairedAtOpen) onPaired()
    }
    val error = when (val state = viewModel.uiState) {
        is UiState.Error -> state.message
        UiState.RouterUnreachable -> tr("Router inalcanzable. Comprueba que el móvil está en su red o en su tailnet.")
        is UiState.RateLimited -> tr("Demasiados intentos. Reintenta en {0} s.", state.retryAfterSeconds ?: "?")
        else -> null
    }

    LaunchedEffect(initialLink) {
        if (initialLink.isNotBlank() && link.isBlank()) link = initialLink
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(tr("Enlace de emparejamiento")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    tr("En el router, ejecuta netgrip pair --url con la dirección que usa el móvil. ") +
                        tr("Escanea el QR o pega el enlace que imprime. El enlace es un secreto y no se vuelve a mostrar."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // Escanear o pegar no empareja todavia: viewModel.pair ensena
                // antes la direccion para confirmarla, igual que un enlace que
                // llega de otra app.
                QrScanButton(
                    onScanned = { scanned ->
                        link = scanned
                        if (!busy) viewModel.pair(scanned, intoNewNetwork)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = link,
                    onValueChange = { link = it },
                    enabled = !busy,
                    singleLine = false,
                    maxLines = 4,
                    label = { Text("netgrip://pair?...") },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (busy) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                }
                if (error != null) {
                    Text(
                        error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { viewModel.pair(link, intoNewNetwork) },
                enabled = !busy && link.isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.padding(top = 4.dp),
            ) { Text(tr("Emparejar")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text(tr("Cancelar")) }
        },
    )
}
