package dev.gnacho.netgrip.ui.common

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
    previousFingerprint: String? = null,
) {
    if (previousFingerprint != null) {
        CertificateChangedDialog(host, previousFingerprint, fingerprint, onConfirm, onDismiss)
        return
    }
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

/**
 * El host ya tenia una huella guardada y presenta otra: renovacion del
 * certificado o un ataque. Nunca se acepta solo; al confiar, la huella nueva
 * sustituye a la guardada.
 */
@Composable
fun CertificateChangedDialog(
    host: String,
    previousFingerprint: String,
    fingerprint: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("El certificado ha cambiado")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                CertificateChangeDetails(host, previousFingerprint, fingerprint)
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
            ) { Text(tr("Confiar en el nuevo")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Cancelar")) }
        },
    )
}

/** Host, huella guardada, huella nueva y el aviso de seguridad. */
@Composable
fun CertificateChangeDetails(
    host: String,
    previousFingerprint: String,
    fingerprint: String,
) {
    Column {
        Text(tr("El router {0} presenta un certificado distinto del que guardaste.", host))
        Spacer(Modifier.height(12.dp))
        Text(tr("Huella guardada (SHA-256):"), fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(
            formatSha256Fingerprint(previousFingerprint),
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))
        Text(tr("Huella nueva (SHA-256):"), fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text(
            formatSha256Fingerprint(fingerprint),
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            tr("Puede ser una renovación normal del certificado o un ataque. Confía solo si el panel del router muestra esta misma huella nueva."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}
