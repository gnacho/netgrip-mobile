package dev.gnacho.netgrip.ui.common

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import dev.gnacho.netgrip.i18n.tr

/** Estado de visibilidad de un campo de contraseña: oculto al entrar y conservado al girar. */
@Composable
fun rememberPasswordVisible(): MutableState<Boolean> = rememberSaveable { mutableStateOf(false) }

/** Transformacion del campo segun se muestre o no la contraseña. */
fun passwordTransformation(visible: Boolean): VisualTransformation =
    if (visible) VisualTransformation.None else PasswordVisualTransformation()

/** Texto accesible del boton: describe la accion que hara al pulsarlo. */
fun passwordToggleLabel(visible: Boolean): String =
    if (visible) "Ocultar contraseña" else "Mostrar contraseña"

/** Icono del boton: el ojo tachado oculta, el ojo abierto muestra. */
fun passwordToggleIcon(visible: Boolean): ImageVector =
    if (visible) NetGripIcons.EyeOff else NetGripIcons.Eye

/** Boton de ojo para el trailingIcon de un campo de contraseña. IconButton ya da 48dp de toque. */
@Composable
fun PasswordVisibilityToggle(
    visible: Boolean,
    onToggle: () -> Unit,
    enabled: Boolean = true,
) {
    IconButton(onClick = onToggle, enabled = enabled) {
        Icon(
            passwordToggleIcon(visible),
            contentDescription = tr(passwordToggleLabel(visible)),
            modifier = Modifier.size(20.dp),
        )
    }
}
