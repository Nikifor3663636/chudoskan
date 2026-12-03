package ua.chudo.shared

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Test
import ua.chudo.shared.ui.ZOOM
import ua.chudo.shared.ui.photoPan

/** Фото на весь екран: збільшене фото рухається пальцем, але не далі своїх країв. */
class PhotoViewerTest {
    @Test fun panStaysInsideZoomedPhoto() {
        // 400×300, удвічі: край — на 200 і 150 від центру.
        assertEquals(Offset(50f, -20f), photoPan(Offset(50f, -20f), 400f, 300f, ZOOM))
        assertEquals(Offset(200f, -150f), photoPan(Offset(900f, -900f), 400f, 300f, ZOOM))
        assertEquals(Offset(-200f, 150f), photoPan(Offset(-900f, 900f), 400f, 300f, ZOOM))
    }

    @Test fun notZoomedDoesNotMove() {
        assertEquals(Offset.Zero, photoPan(Offset(30f, 30f), 400f, 300f, 1f))
    }
}
