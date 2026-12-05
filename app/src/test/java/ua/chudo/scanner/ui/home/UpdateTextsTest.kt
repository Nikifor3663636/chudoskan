package ua.chudo.scanner.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ua.chudo.scanner.data.UpdateInfo
import ua.chudo.scanner.data.UpdateState
import java.io.File

/** Екран обов'язкового оновлення: є нова версія — показуємо завжди; немає — нічого. */
class UpdateTextsTest {
    private val info = UpdateInfo("3.3.73", "https://github.com/x.apk", "")

    @Test fun noUpdateNoScreen() = assertNull(updateTexts(UpdateState.None))

    @Test fun availableStartsDownloadWithoutButton() {
        val t = updateTexts(UpdateState.Available(info))!!
        assertNull(t.button)
    }

    @Test fun downloadingShowsProgress() {
        val t = updateTexts(UpdateState.Downloading(info, 0.42f))!!
        assertEquals(0.42f, t.progress!!, 0f)
        assertEquals("Завантажую… 42%", t.note)
    }

    @Test fun readyAsksToInstall() = assertEquals("Встановити", updateTexts(UpdateState.Ready(info, File("a.apk")))!!.button)

    @Test fun failedRetries() = assertEquals("Ще раз", updateTexts(UpdateState.Failed(info, "x"))!!.button)
}
