package dev.gnacho.netgrip.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import dev.gnacho.netgrip.i18n.Lang

/**
 * Selector de idioma (#146). Con quince idiomas no cabe un control
 * segmentado: un boton con el idioma actual abre la lista. Cada idioma va
 * escrito en si mismo, que es como lo reconoce quien no entiende el actual.
 *
 * [compact] es el boton de texto de la pantalla de bienvenida, que solo
 * muestra el codigo; el normal, el de Ajustes, el nombre entero.
 */
@Composable
fun LanguagePicker(
    selected: Lang,
    onSelect: (Lang) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        if (compact) {
            TextButton(onClick = { open = true }) {
                Text(selected.code.uppercase())
            }
        } else {
            OutlinedButton(onClick = { open = true }) {
                Text(selected.nativeName)
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Lang.entries.forEach { lang ->
                DropdownMenuItem(
                    text = {
                        Text(
                            lang.nativeName,
                            fontWeight = if (lang == selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (lang == selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    },
                    onClick = {
                        open = false
                        if (lang != selected) onSelect(lang)
                    },
                )
            }
        }
    }
}

