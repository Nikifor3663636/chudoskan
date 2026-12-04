package ua.chudo.scanner.ui.auth

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Test

/** Екран входу: логотип великий (раніше 132 dp у кутку), по центру над формою. */
class LoginLogoTest {
    @Test fun logoIsLarge() {
        assertTrue(LOGIN_LOGO_WIDTH >= 180.dp)
        assertTrue(LOGIN_LOGO_WIDTH <= 240.dp)
    }
}
