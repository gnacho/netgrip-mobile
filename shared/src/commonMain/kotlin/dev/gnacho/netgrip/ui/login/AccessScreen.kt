package dev.gnacho.netgrip.ui.login

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.gnacho.netgrip.domain.sites.TransportRules
import dev.gnacho.netgrip.presentation.SessionViewModel
import dev.gnacho.netgrip.presentation.UiState
import dev.gnacho.netgrip.i18n.tr
import dev.gnacho.netgrip.ui.common.PasswordVisibilityToggle
import dev.gnacho.netgrip.ui.common.passwordTransformation
import dev.gnacho.netgrip.ui.common.rememberPasswordVisible

@Composable
fun AccessScreen(target: LoginTarget, viewModel: SessionViewModel, onBack: () -> Unit) {
    var url by remember(target) { mutableStateOf(target.baseUrl) }
    var username by remember(target) { mutableStateOf("root") }
    var password by remember(target) { mutableStateOf("") }
    val loading = viewModel.uiState is UiState.Loading

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
            .padding(horizontal = 24.dp),
    ) {
        TextButton(
            onClick = onBack,
            enabled = !loading,
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Text(tr("Volver a resultados"))
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            Spacer(Modifier.height(14.dp))
            Text(
                tr("Identifícate en tu router."),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(18.dp))
            target.routerName?.let { name ->
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surface,
                    border = CardBorder(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            name,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "  ${target.baseUrl.removePrefix("http://").removePrefix("https://")}",
                            maxLines = 1,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
            }
            RouterUrlField(url = url, onValueChange = { url = it }, enabled = !loading)
            if (TransportRules.isCleartextToRemote(if (url.contains("://")) url else "http://${url.trim()}")) {
                Spacer(Modifier.height(6.dp))
                Text(
                    tr("Dirección pública por HTTP: si el router no ofrece HTTPS, la contraseña viajaría sin cifrar. ") +
                        "Usa https:// o entra por Tailscale.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text(tr("Usuario")) },
                enabled = !loading,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Ascii,
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                ),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            )
            Spacer(Modifier.height(14.dp))
            var showPassword by rememberPasswordVisible()
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text(tr("Contraseña")) },
                enabled = !loading,
                visualTransformation = passwordTransformation(showPassword),
                trailingIcon = { PasswordVisibilityToggle(showPassword, { showPassword = !showPassword }, enabled = !loading) },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                ),
                singleLine = true,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            )
            Spacer(Modifier.height(12.dp))
            Text(
                tr("La contraseña no se guarda. NetGrip crea en el router un acceso de lectura y otro para cambios, y los guarda cifrados en el móvil."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (target.routerName != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    tr("Antes de entrar, NetGrip comprueba HTTPS sin enviar tus credenciales."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(16.dp))
            LoginErrorState(viewModel.uiState)
            viewModel.loginNotice?.let { notice ->
                Spacer(Modifier.height(8.dp))
                Text(
                    notice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(16.dp))
        }
        Button(
            onClick = { viewModel.login(url, username, password) },
            enabled = url.isNotBlank() && password.isNotBlank() && !loading,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.size(8.dp))
            }
            Text(if (loading) tr("Entrando") else tr("Entrar"))
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun RouterUrlField(url: String, onValueChange: (String) -> Unit, enabled: Boolean) {
    OutlinedTextField(
        value = url,
        onValueChange = onValueChange,
        label = { Text(tr("URL del router")) },
        enabled = enabled,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Uri,
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
        ),
        singleLine = true,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
    )
}

@Composable
private fun LoginErrorState(state: UiState) {
    when (state) {
        UiState.RouterUnreachable -> ErrorText(tr("Router inalcanzable. Revisa la URL y la red."))
        is UiState.RateLimited -> ErrorText(tr("Demasiados intentos. Reintenta en {0} s.", state.retryAfterSeconds ?: "?"))
        is UiState.Error -> ErrorText(state.message)
        else -> Unit
    }
}

@Composable
private fun ErrorText(message: String) {
    Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun CardBorder() = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
