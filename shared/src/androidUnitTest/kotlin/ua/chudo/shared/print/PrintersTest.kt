package ua.chudo.shared.print

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Принтер для цінників з iPhone: Brother A4 по мережі з реєстру магазину (як на Android). */
class PrintersTest {
    private val body = """[
        {"id":"g1","model":"Godex G500","kind":"label_40x24","name":"","ip":"192.168.1.30","port":9100,"transport":"tcp"},
        {"id":"b1","model":"Brother MFC-L2700DW","kind":"a4","name":"Каса","ip":"192.168.1.40","port":9100,"transport":"tcp"},
        {"id":"b2","model":"Brother HL-L2360DN","kind":"a4","name":"","ip":"","transport":"agent"},
        {"id":"x","model":"?","kind":"unknown","ip":"1.2.3.4"}
    ]"""

    @Test fun parsesKnownKinds() {
        val all = Printers.parse(body)
        assertEquals(listOf("g1", "b1", "b2"), all.map { it.id })
        assertEquals(LabelKind.PLAIN, all[1].kind)
    }

    @Test fun phonePrintsOnNetworkBrotherOnly() {
        val p = Printers.forPhone(Printers.parse(body))
        assertEquals("b1", p?.id)
        assertEquals("Каса", p?.title)
    }

    @Test fun noBrotherNoPrinter() = assertNull(Printers.forPhone(Printers.parse(body).filter { it.kind == LabelKind.STICKY }))

    @Test fun pathFiltersShop() = assertEquals(
        "printers?select=id,model,kind,name,ip,port,transport,agent_id,printer_name,density,speed&shop_id=eq.s22", Printers.path("s22"),
    )

    @Test fun preferredBrotherWins() {
        val two = Printers.parse(body) + ShopPrinter("b3", "Brother HL", "Склад", LabelKind.PLAIN, "192.168.1.41")
        assertEquals("b3", Printers.forPhone(two, preferredId = "b3")?.id)
        assertEquals("b1", Printers.forPhone(two, preferredId = "g1")?.id) // Godex з телефона не друкується
    }

    @Test fun browserPaperGoesToPcQueue() {
        val tcp = ShopPrinter("b1", "Brother", "", LabelKind.PLAIN, "192.168.1.40")
        val pc = ShopPrinter("agent:pc1:HL", "HL", "", LabelKind.PLAIN, "", transport = "agent", agentId = "pc1", printerName = "HL", windowsDriver = true)
        assertEquals("agent:pc1:HL", Printers.forBrowserPaper(listOf(tcp, pc))?.id)
        assertNull(Printers.forBrowserPaper(listOf(tcp)))
        val chosen = pc.copy(id = "agent:pc1:MFC", model = "MFC", printerName = "MFC", mainQueue = true)
        assertEquals("agent:pc1:MFC", Printers.forBrowserPaper(listOf(tcp, pc, chosen))?.id) // вибраний у програмі на ПК
    }

    @OptIn(kotlin.time.ExperimentalTime::class)
    @Test fun explainsWhyPcGivesNoPrinter() {
        val now = 1_800_000_000_000L
        fun agents(json: String) = kotlinx.serialization.json.Json.parseToJsonElement(json) as kotlinx.serialization.json.JsonArray
        val t = { _: Long -> "12:00" }
        val fresh = kotlin.time.Instant.fromEpochMilliseconds(now - 10_000).toString()
        val old = kotlin.time.Instant.fromEpochMilliseconds(now - 3_600_000).toString()
        assertEquals(
            "ЧудоСкан Друк не підключено до магазину: адмін вводить код з ПК у «Принтерах»",
            Printers.agentNote(agents("""[{"uid":"pc1","pc_name":"KASA","online":true,"last_seen":"$fresh"}]"""), emptySet(), now, LabelKind.STICKY, t),
        )
        assertEquals(
            "ПК «KASA» не в мережі з 12:00 — увімкніть ПК і ЧудоСкан Друк",
            Printers.agentNote(agents("""[{"uid":"pc1","pc_name":"KASA","online":true,"last_seen":"$old"}]"""), setOf("pc1"), now, LabelKind.STICKY, t),
        )
        assertEquals(
            "На ПК «KASA» немає принтера етикеток 40×24 — підключіть принтер у ЧудоСкан Друк",
            Printers.agentNote(agents("""[{"uid":"pc1","pc_name":"KASA","online":true,"last_seen":"$fresh","printers":[]}]"""), setOf("pc1"), now, LabelKind.STICKY, t),
        )
    }
}
