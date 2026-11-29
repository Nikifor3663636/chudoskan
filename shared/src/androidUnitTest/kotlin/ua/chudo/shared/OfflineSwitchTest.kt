package ua.chudo.shared

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import ua.chudo.shared.data.NetworkException
import ua.chudo.shared.data.OfflineSwitch
import ua.chudo.shared.data.deviceOnline
import ua.chudo.shared.data.isNetworkFailure
import ua.chudo.shared.data.stopWhenOffline

class OfflineSwitchTest {
    private var calls = 0
    private val client = HttpClient(MockEngine { calls++; respond("ok") }).stopWhenOffline()

    @After fun reset() { OfflineSwitch.on = false }

    @Test fun requestsGoThroughWhenOfflineModeIsOff() = runBlocking {
        assertTrue(deviceOnline())
        assertEquals("ok", client.get("https://example.test/").bodyAsText())
        assertEquals(1, calls)
    }

    @Test fun offlineModeStopsRequestsBeforeTheNetwork() = runBlocking {
        OfflineSwitch.on = true
        assertFalse(deviceOnline())
        try {
            client.get("https://example.test/")
            fail("запит не мав піти в мережу")
        } catch (e: NetworkException) {
            // Як відсутність мережі: екрани беруть збережені дані.
            assertTrue(e.isNetworkFailure())
        }
        assertEquals(0, calls)
    }

    @Test fun turningOfflineModeOffRestoresRequests() = runBlocking {
        OfflineSwitch.on = true
        runCatching { client.get("https://example.test/") }
        OfflineSwitch.on = false
        assertEquals("ok", client.get("https://example.test/").bodyAsText())
        assertEquals(1, calls)
    }
}
