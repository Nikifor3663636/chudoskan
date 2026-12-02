package ua.chudo.shared

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import ua.chudo.shared.data.ActionTrail
import ua.chudo.shared.data.ActivityKind
import ua.chudo.shared.data.TrailEntry
import ua.chudo.shared.data.toJson
import ua.chudo.shared.ui.Screen
import ua.chudo.shared.ui.trailFor
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import kotlin.time.Duration.Companion.hours

/** Стрічка дій для адмінки: пакети, без мережі — черга, що відповідає якому екрану. */
class ActionTrailTest {
    private fun trail(sent: MutableList<JsonArray>, fail: () -> Boolean = { false }) = ActionTrail(
        send = { batch -> if (fail()) error("offline") else sent += batch },
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        period = 1.hours, // таймер не спрацює під час тесту — відправляємо вручну
    )

    @Test fun sendsImmediatelyWhenBurstIsReached() = runBlocking {
        val sent = mutableListOf<JsonArray>()
        val t = trail(sent)
        repeat(ActionTrail.BURST - 1) { t.push(TrailEntry("scan", mapOf("code" to "$it"))) }
        assertEquals("менше пакета — чекаємо таймера", 0, sent.size)
        t.push(TrailEntry("scan", mapOf("code" to "last")))
        assertEquals(1, sent.size)
        assertEquals(ActionTrail.BURST, sent[0].size)
        assertEquals(0, t.pending())
    }

    @Test fun keepsActionsWhileOfflineAndSendsThemLater() = runBlocking {
        val sent = mutableListOf<JsonArray>()
        var offline = true
        val t = trail(sent) { offline }
        t.push(TrailEntry("search", mapOf("query" to "лего")))
        t.flush()
        assertEquals("без мережі дія лишається", 1, t.pending())
        offline = false
        t.push(TrailEntry("product", mapOf("code" to "1")))
        t.flush()
        assertEquals(0, t.pending())
        assertEquals(listOf("search", "product"), sent.flatten().map { it.jsonObject["kind"]!!.jsonPrimitive.content })
    }

    @Test fun queueIsBoundedAndKeepsNewest() = runBlocking {
        val sent = mutableListOf<JsonArray>()
        val t = trail(sent) { true }
        repeat(ActionTrail.MAX_QUEUE + 30) { t.push(TrailEntry("screen", mapOf("screen" to "$it"))) }
        assertEquals(ActionTrail.MAX_QUEUE, t.pending())
    }

    @Test fun batchesAreAtMostFifty() = runBlocking {
        val sent = mutableListOf<JsonArray>()
        var offline = true
        val t = trail(sent) { offline }
        repeat(120) { t.push(TrailEntry("scan")) }
        offline = false
        t.flush()
        assertEquals(listOf(50, 50, 20), sent.map { it.size })
    }

    @Test fun jsonDropsEmptyValuesAndLimitsText() {
        val json = TrailEntry("search", mapOf("query" to "  " + "я".repeat(200), "results" to 3, "name" to null, "code" to " ")).toJson()
        val d = json["d"]!!.jsonObject
        assertEquals(120, d["query"]!!.jsonPrimitive.content.length)
        assertEquals("3", d["results"]!!.jsonPrimitive.content)
        assertEquals(setOf("query", "results"), d.keys)
    }

    @Test fun screensBecomeActions() {
        assertEquals(TrailEntry("search", mapOf("query" to "лего")), trailFor(Screen.Results("лего")))
        assertEquals("4820000000001", trailFor(Screen.Product("lego-1", "4820000000001")).detail["code"])
        assertEquals("lego-1", trailFor(Screen.Product("lego-1", null)).detail["code"])
        assertEquals(TrailEntry("catalog", mapOf("category" to "Іграшки")), trailFor(Screen.CatalogProducts("Іграшки", "igrushki")))
        assertEquals(TrailEntry("screen", mapOf("screen" to "Кошик")), trailFor(Screen.Cart))
        assertEquals("Акції", trailFor(Screen.Highlights("promo")).detail["screen"])
    }

    @Test fun phoneOperationsGoToTheFeedExceptSystemOnes() {
        assertEquals(TrailEntry("scan", mapOf("code" to "123", "mode" to "Товар")), trailFor(ActivityKind.SCAN, "Штрихкод відскановано", "123"))
        assertEquals("tag_print", trailFor(ActivityKind.PRINT, "Надруковано", "Лялька")?.kind)
        assertNull(trailFor(ActivityKind.STOCK, "Залишки оновлено", "ЧО 22"))
        assertNull(trailFor(ActivityKind.PRINTER, "Принтер", ""))
    }
}
