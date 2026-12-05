package dev.gnacho.netgrip.ui.login

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Boton que abre la camara y devuelve el contenido del QR. El panel pinta el
 * enlace de emparejamiento como QR, asi que escanearlo ahorra copiar el token
 * a mano. En plataformas sin escaner (iOS por ahora) no pinta nada.
 */
@Composable
expect fun QrScanButton(onScanned: (String) -> Unit, modifier: Modifier = Modifier)
