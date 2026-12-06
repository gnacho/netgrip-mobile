package dev.gnacho.netgrip.ui.login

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
import dev.gnacho.netgrip.domain.sites.PairTarget
import dev.gnacho.netgrip.domain.sites.TransportRules
import dev.gnacho.netgrip.presentation.SessionViewModel
import dev.gnacho.netgrip.presentation.UiState
import dev.gnacho.netgrip.i18n.tr

/**
 * Dialogos del acceso que pueden aparecer con cualquier pantalla delante:
 * un enlace de emparejamiento llega por intent estando en la lista de redes
 * o dentro de un router, y el certificado a confirmar o el error llegan
 * despues. Viven en App, no en AccessScreen, para que no se pierdan.
 */
@Composable
fun SessionDialogs(viewModel: SessionViewModel) {
    viewModel.pairPrompt?.let { target ->
        PairLinkPromptDialog(
            target = target,
            replacesSession = viewModel.loggedIn,
            busy = viewModel.uiState is UiState.Loading,
            onAccept = viewModel::acceptPairPrompt,
            onDecline = viewModel::declinePairPrompt,
        )
    }
    CertificateConfirmationDialog(
        state = viewModel.uiState,
        onConfirm = viewModel::confirmCertificate,
        onCancel = viewModel::cancelCertificateConfirmation,
    )
    if (viewModel.linkPairing) {
        linkPairErrorMessage(viewModel.uiState)?.let { message ->
            AlertDialog(
                onDismissRequest = viewModel::dismissLinkPairing,
                title = { Text(tr("No se pudo emparejar")) },
                text = { Text(message) },
                confirmButton = {
                    TextButton(onClick = viewModel::dismissLinkPairing) { Text(tr("Cerrar")) }
                },
            )
        }
    }
}

private fun linkPairErrorMessage(state: UiState): String? = when (state) {
    UiState.RouterUnreachable -> tr("Router inalcanzable. Comprueba que el móvil está en la red del router o en su tailnet.")
    is UiState.RateLimited -> tr("Demasiados intentos. Reintenta en {0} s.", state.retryAfterSeconds ?: "?")
    is UiState.Error -> state.message
    else -> null
}

/**
 * Confirmacion de un enlace `netgrip://pair` que no ha pegado el usuario.
 * Ensena a donde se va a conectar la app antes de hacerlo.
 */
@Composable
private fun PairLinkPromptDialog(
    target: PairTarget,
    replacesSession: Boolean,
    busy: Boolean,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    val address = target.url.removePrefix("https://").removePrefix("http://")
    AlertDialog(
        onDismissRequest = onDecline,
        title = { Text(tr("¿Emparejar con este router?")) },
        text = {
            Column {
                if (target.name.isNotBlank()) {
                    Text(tr("Nombre que trae el enlace:"), style = MaterialTheme.typography.bodySmall)
                    Text("«${target.name}»", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                }
                Text(tr("Dirección:"), style = MaterialTheme.typography.bodySmall)
                Text(address, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                Text(
                    tr("Acepta solo si acabas de escanear el QR o abrir el enlace que imprime tu router ") +
                        tr("con netgrip pair. NetGrip se conectará a esa dirección y la añadirá a tu red actual."),
                    style = MaterialTheme.typography.bodySmall,
                )
                if (replacesSession) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        tr("Saldrás del router que tienes abierto ahora; su sesión se conserva."),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (TransportRules.isCleartextToRemote(target.url)) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        tr("Esta dirección es pública y usa HTTP sin cifrar: el token del enlace viajaría ") +
                            tr("a la vista de cualquiera en el camino. Usa HTTPS o Tailscale."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onAccept, enabled = !busy) { Text(tr("Emparejar")) }
        },
        dismissButton = {
            TextButton(onClick = onDecline) { Text(tr("Cancelar")) }
        },
    )
}

@Composable
internal fun CertificateConfirmationDialog(
    state: UiState,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val confirmation = state as? UiState.CertificateConfirmation ?: return
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(tr("Confirmar certificado desconocido")) },
        text = {
            Column {
                Text(tr("El router {0} usa un certificado que este dispositivo no reconoce.", confirmation.host))
                Spacer(Modifier.height(12.dp))
                Text(tr("Huella SHA-256:"), fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    formatSha256Fingerprint(confirmation.fingerprint),
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    tr("Confirma solo si has verificado esta huella por otra vía. Un certificado distinto podría pertenecer a un atacante. NetGrip guardará la huella para este host y rechazará cualquier cambio."),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text(tr("Confirmar y continuar"))
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text(tr("Cancelar"))
            }
        },
    )
}
