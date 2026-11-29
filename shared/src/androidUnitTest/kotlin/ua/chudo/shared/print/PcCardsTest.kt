package ua.chudo.shared.print

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** «Принтери»: ПК з Godex, код підключення, IP — як на Android 3.3.28. */
class PcCardsTest {
    private val now = 1_000_000_000L

    @Test fun pcCardFromDeviceAndAgent() {
        val devices = """[{"uid":"a1","name":"Каса"}]"""
        val agents = """[{"uid":"a1","pc_name":"ADMINTZ","online":true,"last_seen":"x","queue":0,
            "printers":[{"name":"Godex G500","isDefault":true,"state":"ok"}]}]"""
        val pc = PcPairing.cards(devices, agents, now) { now - 60_000 }.single()
        assertEquals("ADMINTZ", pc.pcName)
        assertTrue(pc.online)
        assertEquals("Godex G500", pc.printer)
        assertTrue(pc.printerOk)
        assertEquals(0, pc.queue)
    }

    @Test fun stalePulseIsOffline() {
        val pc = PcPairing.cards("""[{"uid":"a1","name":"Каса"}]""", "[]", now) { null }.single()
        assertEquals("Каса", pc.pcName)
        assertFalse(pc.online)
        assertNull(pc.printer)
    }

    @Test fun pairingCode() {
        assertNull(PcPairing.formatError("123 456"))
        assertEquals("Код — 6 цифр із вікна програми «ЧудоСкан Друк»", PcPairing.formatError("012345"))
        assertEquals("Неправильний код. Перевірте цифри у вікні програми.", PcPairing.pairingError(false, null, now))
        assertEquals("Код минув — у вікні програми вже новий код.", PcPairing.pairingError(true, now - 1, now))
        assertNull(PcPairing.pairingError(true, now + 60_000, now))
    }

    @Test fun ipAndId() {
        assertTrue(validIp("172.17.15.25"))
        assertFalse(validIp("172.17.15"))
        assertFalse(validIp("300.1.1.1"))
        assertEquals("m-принтер-a4-172-17-15-25", printerIdFor("Принтер A4 172.17.15.25"))
    }
}
