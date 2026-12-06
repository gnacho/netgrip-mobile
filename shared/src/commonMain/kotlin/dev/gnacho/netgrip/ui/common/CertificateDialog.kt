package dev.gnacho.netgrip.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.gnacho.netgrip.core.network.formatSha256Fingerprint
import dev.gnacho.netgrip.i18n.tr

/**
 * Confirmacion de un certificado que la app no reconoce. Se pide una vez por
 * host: al confirmar se guarda la huella y el router entra con su token de
 * flota, sin contrasena.
 */
@Composable
fun CertificateDialog(
    host: String,
    fingerprint: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Confirmar certificado desconocido")) },
        text = {
            Column {
                Text(tr("El router {0} usa un certificado que este dispositivo no reconoce.", host))
                Spacer(Modifier.height(12.dp))
                Text(tr("Huella SHA-256:"), fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    formatSha256Fingerprint(fingerprint),
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    tr("Confirma solo si has verificado esta huella por otra vía. NetGrip guardará la huella para este host y rechazará cualquier cambio."),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            Button(onClick = onConfirm) { Text(tr("Confirmar y entrar")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Cancelar")) }
        },
    )
}
