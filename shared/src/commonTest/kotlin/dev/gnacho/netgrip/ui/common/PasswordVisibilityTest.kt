package dev.gnacho.netgrip.ui.common

import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import dev.gnacho.netgrip.i18n.I18n
import dev.gnacho.netgrip.i18n.Lang
import dev.gnacho.netgrip.i18n.tr
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PasswordVisibilityTest {

    @AfterTest
    fun restore() {
        I18n.set(Lang.ES)
    }

    @Test
    fun hiddenMasksTheTextAndVisibleShowsItAsIs() {
        assertTrue(passwordTransformation(visible = false) is PasswordVisualTransformation)
        assertSame(VisualTransformation.None, passwordTransformation(visible = true))
    }

    @Test
    fun theButtonDescribesWhatItWillDo() {
        // Oculta: el boton muestra. Visible: el boton oculta.
        assertEquals("Mostrar contraseña", passwordToggleLabel(visible = false))
        assertEquals("Ocultar contraseña", passwordToggleLabel(visible = true))
        assertSame(NetGripIcons.Eye, passwordToggleIcon(visible = false))
        assertSame(NetGripIcons.EyeOff, passwordToggleIcon(visible = true))
    }

    @Test
    fun theLabelsSpeakEnglishToo() {
        I18n.set(Lang.EN)
        assertEquals("Show password", tr(passwordToggleLabel(visible = false)))
        assertEquals("Hide password", tr(passwordToggleLabel(visible = true)))
    }
}
