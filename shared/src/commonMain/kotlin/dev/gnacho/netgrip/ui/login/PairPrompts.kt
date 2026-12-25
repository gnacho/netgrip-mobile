package dev.gnacho.netgrip.ui.login

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.gnacho.netgrip.core.network.formatSha256Fingerprint
import dev.gnacho.netgrip.domain.sites.PairTarget
import dev.gnacho.netgrip.domain.sites.TransportRules
import dev.gnacho.netgrip.presentation.HttpTrustPrompt
import dev.gnacho.netgrip.presentation.ManagerOffer
import dev.gnacho.netgrip.presentation.SessionViewModel
import dev.gnacho.netgrip.presentation.UiState
import dev.gnacho.netgrip.presentation.localNetworkPermissionMessage
import dev.gnacho.netgrip.i18n.tr
import dev.gnacho.netgrip.ui.common.CertificateChangedDialog
import dev.gnacho.netgrip.ui.shell.DeviceLoginDialog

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
    viewModel.httpTrustPrompt?.let { prompt ->
        HttpTrustDialog(
            prompt = prompt,
            onAccept = viewModel::acceptHttpTrust,
            onDecline = viewModel::declineHttpTrust,
        )
    }
    ManagerOfferDialogs(viewModel)
    viewModel.forgetNotice?.takeIf { it.failed > 0 }?.let { notice ->
        AlertDialog(
            onDismissRequest = viewModel::clearForgetNotice,
            title = { Text(tr("Red olvidada con avisos")) },
            text = { Text(notice.text) },
            confirmButton = {
                TextButton(onClick = viewModel::clearForgetNotice) { Text(tr("Entendido")) }
            },
        )
    }
    viewModel.fleetJoinNotice?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissFleetJoinNotice,
            title = { Text(tr("No se ha añadido a la flota")) },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissFleetJoinNotice) { Text(tr("Entendido")) }
            },
        )
    }
    viewModel.trustNotice?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissTrustNotice,
            title = { Text(tr("No se ha enviado la sesión")) },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissTrustNotice) { Text(tr("Entendido")) }
            },
        )
    }
    if (viewModel.uiState == UiState.LocalNetworkDenied) {
        AlertDialog(
            onDismissRequest = viewModel::dismissLocalNetwork,
            title = { Text(tr("Permiso de red local")) },
            text = { Text(localNetworkPermissionMessage()) },
            confirmButton = {
                Button(onClick = viewModel::retryLocalNetwork) { Text(tr("Reintentar")) }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissLocalNetwork) { Text(tr("Cerrar")) }
            },
        )
    }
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
                if (target.externalUrl.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(tr("Dirección desde fuera:"), style = MaterialTheme.typography.bodySmall)
                    Text(
                        target.externalUrl.removePrefix("https://").removePrefix("http://"),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (TransportRules.isCleartextToRemote(target.externalUrl)) {
                        Spacer(Modifier.height(4.dp))
                        CleartextExternalWarning()
                    }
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

/**
 * Aviso de una direccion externa en HTTP publico. NetGrip no manda la sesion
 * por ella (SiteRules.candidateUrls), asi que fuera de casa no servira.
 */
@Composable
internal fun CleartextExternalWarning() {
    Text(
        tr("La dirección externa usa HTTP sin cifrar hacia Internet. NetGrip no mandará la sesión por ella: ") +
            tr("fuera de casa no podrás entrar por esa dirección. Usa HTTPS o Tailscale."),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
    )
}

/**
 * El router guardado se abre por HTTP y el equipo que contesta en esa
 * direccion no se ha podido identificar (#95). Mandar la sesion a ciegas se
 * la entregaria a cualquiera que tenga esa IP en otra red.
 */
@Composable
private fun HttpTrustDialog(
    prompt: HttpTrustPrompt,
    onAccept: (Boolean) -> Unit,
    onDecline: () -> Unit,
) {
    var always by remember(prompt) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDecline,
        title = { Text(tr("¿Es tu router?")) },
        text = {
            Column {
                Text(
                    tr("NetGrip no ha podido comprobar que el equipo de {0} es «{1}»: no contesta a la sonda de identidad de NetGrip.", prompt.host, prompt.name),
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    tr("La sesión guardada viaja por HTTP sin cifrar. Si estás en otra red con la misma dirección, se la entregarías a ese equipo. Envíala solo si estás en la red de tu router."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = always, onCheckedChange = { always = it })
                    Text(tr("No volver a preguntar por este router"), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(onClick = { onAccept(always) }) { Text(tr("Enviar sesión")) }
        },
        dismissButton = {
            TextButton(onClick = onDecline) { Text(tr("Entrar con contraseña")) }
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
    confirmation.previousFingerprint?.let { previous ->
        CertificateChangedDialog(confirmation.host, previous, confirmation.fingerprint, onConfirm, onCancel)
        return
    }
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

/**
 * Se emparejo un miembro de la flota antes que su maestro: el maestro ya esta
 * en la red y se ofrece entrar en el, que es quien da el permiso a los
 * routers nuevos.
 */
@Composable
private fun ManagerOfferDialogs(viewModel: SessionViewModel) {
    var signingIn by remember { mutableStateOf<ManagerOffer?>(null) }
    viewModel.managerOffer?.let { offer ->
        AlertDialog(
            onDismissRequest = viewModel::dismissManagerOffer,
            title = { Text(tr("Maestro de la flota")) },
            text = {
                Text(
                    tr("{0} gestiona esta flota y ya está en la red. Entra en él para que los routers nuevos lleguen solos y con permiso de cambios.", offer.name),
                )
            },
            confirmButton = {
                Button(onClick = {
                    signingIn = offer
                    viewModel.dismissManagerOffer()
                }) { Text(tr("Entrar")) }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissManagerOffer) { Text(tr("Ahora no")) }
            },
        )
    }
    signingIn?.let { offer ->
        DeviceLoginDialog(
            title = tr("Conectar con {0}", offer.name),
            initialUrl = offer.url,
            onDismiss = { signingIn = null },
            onConnected = { signingIn = null },
            connect = { url, user, pass, host, fingerprint ->
                viewModel.connectDevice(url, user, pass, host, fingerprint)
            },
        )
    }
}
