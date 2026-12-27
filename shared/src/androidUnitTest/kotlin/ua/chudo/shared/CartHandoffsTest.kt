package ua.chudo.shared

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.data.CartHandoffs
import ua.chudo.shared.data.CartLine
import ua.chudo.shared.data.handoffGoods
import ua.chudo.shared.data.handoffRequest
import ua.chudo.shared.data.parseHandoffs

/** «Переслати касиру»: що надсилаємо, як читаємо відповідь, «прочитано» лишається прочитаним. */
class CartHandoffsTest {
    private val lego = CartLine("4820", "LEGO Ninjago", article = "71832", code1C = "BOC274719", priceKop = 258900, regularKop = 369900, qty = 2, inShop = 5.0)

    @Test fun requestSkipsUnfoundAndCountsTotal() {
        val body = handoffRequest(listOf(lego, CartLine("999", "999", loading = true)))
        val lines = body["p_lines"]!!.jsonArray
        assertEquals(1, lines.size)
        assertEquals("4820", lines[0].jsonObject["barcode"]!!.jsonPrimitive.content)
        assertFalse("залишок магазину продавця касиру не передаємо", "inShop" in lines[0].jsonObject)
        assertEquals(517800L, body["p_total_kop"]!!.jsonPrimitive.long)
    }

    @Test fun parsesServerRows() {
        val rows = parseHandoffs(
            """[{"id":7,"from_name":"Вакаренко Микита","created_at":"2026-12-04T10:15:30.123+00:00",
               "lines":[{"barcode":"4820","name":"LEGO Ninjago","priceKop":258900,"qty":2}],"total_kop":517800,"read":false},
               {"id":"битий"}]""",
        )
        val h = rows.single()
        assertEquals("Кошик від Вакаренко Микита", h.title)
        assertEquals("2 товари · 5 178 грн", h.detail)
        assertEquals(java.time.Instant.parse("2026-12-04T10:15:30.123Z").toEpochMilli(), h.at)
        assertFalse(h.read)
    }

    @Test fun goodsWord() {
        assertEquals("1 товар", handoffGoods(1))
        assertEquals("3 товари", handoffGoods(3))
        assertEquals("11 товарів", handoffGoods(11))
        assertEquals("21 товар", handoffGoods(21))
    }

    @Test fun readStaysRead() = runBlocking {
        val calls = mutableListOf<String>()
        var serverRead = false
        val h = CartHandoffs { fn, _: JsonObject ->
            calls += fn
            when (fn) {
                "my_cart_handoffs" -> """[{"id":1,"from_name":"Оля","created_at":"2026-12-04T10:00:00+00:00","lines":[],"total_kop":0,"read":$serverRead}]"""
                "read_cart_handoffs" -> { serverRead = true; "" }
                else -> "1"
            }
        }
        h.refresh()
        assertTrue(h.hasUnread)
        h.markRead(listOf(1))
        assertFalse("одразу прочитано на екрані", h.hasUnread)
        h.refresh()
        assertFalse("і після оновлення з сервера — теж", h.hasUnread)
        assertEquals(listOf("my_cart_handoffs", "read_cart_handoffs", "my_cart_handoffs"), calls)
        assertEquals(1, h.send(listOf(lego)))
    }

    @Test fun resultText() {
        assertTrue(ua.chudo.shared.ui.handoffResult(0).startsWith("У магазині немає касира"))
        assertTrue(ua.chudo.shared.ui.handoffResult(1).startsWith("Кошик надіслано касиру"))
    }

    private val pickJson = """{"send":true,"inbox":true,"people":[{"uid":"c","name":"Яна","job":"cashier"},
        {"uid":"s","name":" ","job":""},{"name":"без uid"}]}"""

    @Test fun parsesColleagues() {
        val p = ua.chudo.shared.data.parseCartPick(pickJson)!!
        assertTrue(p.send && p.inbox)
        assertEquals(listOf("Яна", "Без імені"), p.people.map { it.name })
        assertEquals(listOf(ua.chudo.shared.auth.JobTitle.CASHIER, null), p.people.map { it.job })
        assertEquals(listOf("Каса", "Колеги"), ua.chudo.shared.ui.cartPeopleGroups(p.people).map { it.first })
        assertEquals("не магазин / немає прав", null, ua.chudo.shared.data.parseCartPick("null"))
    }

    @Test fun sendsToOnePersonAndForgetsOnUserChange() = runBlocking {
        val bodies = mutableListOf<Pair<String, kotlinx.serialization.json.JsonObject>>()
        var fail = false
        val h = CartHandoffs { fn, body ->
            bodies += fn to body
            if (fail) error("немає мережі")
            when (fn) {
                "cart_pick" -> pickJson
                "my_cart_handoffs" -> """[{"id":1,"from_name":"Оля","created_at":"2026-12-04T10:00:00+00:00","lines":[],"total_kop":0,"read":false}]"""
                else -> ""
            }
        }
        assertTrue(h.loadPick("a")!!.send)
        h.refresh()
        h.sendTo("c", listOf(lego))
        val (fn, body) = bodies.last()
        assertEquals("send_cart_to", fn)
        assertEquals("c", body["p_uid"]!!.jsonPrimitive.content)
        assertEquals(517800L, body["p_total_kop"]!!.jsonPrimitive.long)
        assertEquals(1, body["p_lines"]!!.jsonArray.size)
        fail = true
        assertTrue("збій мережі — лишаємо, що знали", h.loadPick("a")!!.send)
        assertEquals(1, h.list.value.size)
        assertEquals("інший співробітник — чужого не показуємо", null, h.loadPick("b"))
        assertTrue(h.list.value.isEmpty())
    }
}
