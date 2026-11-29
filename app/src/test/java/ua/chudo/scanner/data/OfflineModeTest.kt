package ua.chudo.scanner.data

import okhttp3.Interceptor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.scanner.offlineModeTitle
import ua.chudo.scanner.ui.common.toUiError
import ua.chudo.scanner.ui.profile.offlineModeNote
import java.io.IOException
import java.util.Calendar

class OfflineModeTest {
    @After fun reset() { OfflineMode.on = false }

    /** Ланцюжок OkHttp без мережі: «proceed» — це запит, що пішов би в мережу. */
    private class WentToNetwork : IOException()

    private fun call() {
        val chain = java.lang.reflect.Proxy.newProxyInstance(
            Interceptor.Chain::class.java.classLoader, arrayOf(Interceptor.Chain::class.java),
        ) { _, method, _ ->
            when (method.name) {
                "request" -> null
                "proceed" -> throw WentToNetwork()
                else -> throw UnsupportedOperationException(method.name)
            }
        } as Interceptor.Chain
        OfflineMode.interceptor.intercept(chain)
    }

    @Test fun offlineModeStopsRequestsBeforeNetwork() {
        OfflineMode.on = true
        assertTrue(runCatching { call() }.exceptionOrNull() is OfflineModeException)
    }

    @Test fun normalModeGoesToNetwork() {
        OfflineMode.on = false
        val e = runCatching { call() }.exceptionOrNull()
        assertTrue(e is WentToNetwork)
        assertFalse(e is OfflineModeException)
    }

    @Test fun offlineModeErrorTellsWhereToTurnItOff() {
        val ui = OfflineModeException().toUiError()
        assertEquals("Офлайн-режим", ui.title)
        assertTrue("Профілі" in ui.hint)
    }

    @Test fun bannerAndProfileTextShowStockDate() {
        val at = Calendar.getInstance().apply { set(2026, Calendar.NOVEMBER, 28, 9, 30) }.timeInMillis
        assertEquals("Офлайн-режим · залишки на 28.11 о 09:30", offlineModeTitle(at))
        assertEquals("Офлайн-режим · копії залишків немає", offlineModeTitle(null))
        assertEquals("Увімкнено · без інтернету, залишки на 28.11 о 09:30", offlineModeNote(true, at, 120))
        assertEquals("Пошук і скан без інтернету · копія: 120 товарів на 28.11 о 09:30", offlineModeNote(false, at, 120))
        assertTrue(offlineModeNote(false, null, null).contains("завантажимо"))
        assertEquals("Увімкнено · копії залишків немає", offlineModeNote(true, null, null))
    }
}
