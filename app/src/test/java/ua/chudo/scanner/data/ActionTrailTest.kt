package ua.chudo.scanner.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.time.Duration.Companion.hours

/** Стрічка дій для адмінки з Android: пакети, черга без мережі, що відповідає якому екрану. */
class ActionTrailTest {
    private fun trail(sent: MutableList<JsonArray>, fail: () -> Boolean = { false }) = ActionTrail(
        send = { batch -> if (fail()) error("offline") else sent += batch },
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        period = 1.hours,
    )

    @Test fun burstIsSentAtOnce() = runBlocking {
        val sent = mutableListOf<JsonArray>()
        val t = trail(sent)
        repeat(ActionTrail.BURST) { t.push(TrailEntry("scan", mapOf("code" to "$it"))) }
        assertEquals(1, sent.size)
        assertEquals(ActionTrail.BURST, sent[0].size)
    }

    @Test fun offlineActionsWaitAndGoInOrder() = runBlocking {
        val sent = mutableListOf<JsonArray>()
        var offline = true
        val t = trail(sent) { offline }
        repeat(120) { t.push(TrailEntry("scan", mapOf("code" to "$it"))) }
        assertEquals(120, t.pending())
        offline = false
        t.flush()
        assertEquals(listOf(50, 50, 20), sent.map { it.size })
        assertEquals("0", sent[0][0].jsonObject["d"]!!.jsonObject["code"]!!.jsonPrimitive.content)
    }

    @Test fun queueKeepsNewest() = runBlocking {
        val sent = mutableListOf<JsonArray>()
        val t = trail(sent) { true }
        repeat(ActionTrail.MAX_QUEUE + 10) { t.push(TrailEntry("scan")) }
        assertEquals(ActionTrail.MAX_QUEUE, t.pending())
    }

    @Test fun routesBecomeActions() {
        fun route(r: String, vararg args: Pair<String, String?>) = Trail.forRoute(r) { key -> args.toMap()[key] }
        assertEquals(TrailEntry("search", mapOf("query" to "лего")), route("results?q={q}&cat={cat}&n={n}&link={link}", "q" to "лего"))
        assertEquals(TrailEntry("catalog", mapOf("category" to "Іграшки")), route("results?q={q}&cat={cat}&n={n}&link={link}", "q" to "Іграшки", "link" to "igrushki"))
        assertEquals("482", route("product/{urlKey}?bc={bc}&scanned={scanned}&print={print}", "urlKey" to "lego", "bc" to "482").detail["code"])
        assertEquals("lego", route("product/{urlKey}?bc={bc}&scanned={scanned}&print={print}", "urlKey" to "lego").detail["code"])
        assertEquals("Сканер цінників", route("scan?mode={mode}", "mode" to "price").detail["screen"])
        assertEquals("Акції", route("highlights?kind={kind}", "kind" to "promo").detail["screen"])
        assertEquals("Кошик", route("cart").detail["screen"])
        assertEquals("Адмінка: співробітники", route("admin-staff?shop={shop}").detail["screen"])
        assertEquals("Екран", Trail.forRoute(null) { null }.detail["screen"])
    }

    @Test fun phoneOperationsExceptSystemOnes() {
        assertEquals("scan", Trail.forActivity(ActivityKind.SCAN, "Штрихкод відскановано", "482")?.kind)
        assertEquals("order", Trail.forActivity(ActivityKind.ORDER, "Видано", "Лялька")?.kind)
        assertNull(Trail.forActivity(ActivityKind.STOCK, "Залишки оновлено", "ЧО 22"))
        assertNull(Trail.forActivity(ActivityKind.PRINTER, "Принтер", ""))
    }

    @Test fun jsonIsCompact() {
        val d = TrailEntry("cart_add", mapOf("code" to "482", "qty" to 2, "name" to null, "x" to "  ")).toJson()["d"]!!.jsonObject
        assertEquals(setOf("code", "qty"), d.keys)
    }
}
