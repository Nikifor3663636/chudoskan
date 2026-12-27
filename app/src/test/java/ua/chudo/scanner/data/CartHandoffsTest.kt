package ua.chudo.scanner.data

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** «Переслати касиру» на Android: той самий JSON, що й у вебі; «прочитано» лишається прочитаним. */
class CartHandoffsTest {
    private val lego = CartLine("4820", "LEGO Ninjago", article = "71832", code1C = "BOC274719", priceKop = 258900, qty = 2, inShop = 5.0)

    @Test fun requestLikeWeb() {
        val body = CartHandoffs.request(listOf(lego, CartLine("999", "999", loading = true)))
        val line = body["p_lines"]!!.jsonArray.single().jsonObject
        assertEquals("4820", line["barcode"]!!.jsonPrimitive.content)
        assertEquals("BOC274719", line["code1C"]!!.jsonPrimitive.content)
        assertEquals(258900L, line["priceKop"]!!.jsonPrimitive.long)
        assertFalse("залишок магазину продавця касиру не передаємо", "inShop" in line)
        assertEquals(517800L, body["p_total_kop"]!!.jsonPrimitive.long)
    }

    @Test fun parsesWebCart() {
        // Кошик, надісланий з iPhone (поля CartLine у вебі).
        val h = CartHandoffs.parse(
            """[{"id":3,"from_name":"Оля","created_at":"2026-12-04T10:15:30+00:00","total_kop":258900,"read":false,
               "lines":[{"barcode":"site:lego","name":"LEGO","article":"71832","priceKop":258900,"qty":1,"ean":"5702017"}]}]""",
        ).single()
        assertEquals("Кошик від Оля", h.title)
        assertEquals("1 товар · " + Cart.money(258900), h.detail)
        assertEquals("5702017", h.lines.single().ean)
        assertEquals(java.time.Instant.parse("2026-12-04T10:15:30Z").toEpochMilli(), h.at)
    }

    @Test fun readStaysRead() = runBlocking {
        var serverRead = false
        val h = CartHandoffs { fn, _ ->
            when (fn) {
                "my_cart_handoffs" -> """[{"id":1,"from_name":"Оля","created_at":"2026-12-04T10:00:00+00:00","lines":[],"total_kop":0,"read":$serverRead}]"""
                "read_cart_handoffs" -> { serverRead = true; "" }
                else -> "2"
            }
        }
        h.refresh()
        assertTrue(h.list.value.single().let { !it.read })
        h.markRead(listOf(1))
        assertTrue(h.list.value.single().read)
        h.refresh()
        assertTrue("після оновлення з сервера — теж прочитано", h.list.value.single().read)
        assertEquals(2, h.send(listOf(lego)))
    }

    private val pickJson = """{"send":true,"inbox":true,"people":[{"uid":"c","name":"Яна","job":"cashier"},
        {"uid":"s","name":" ","job":""},{"name":"без uid"}]}"""

    @Test fun parsesColleagues() {
        val p = parseCartPick(pickJson)!!
        assertTrue(p.send && p.inbox)
        assertEquals(listOf("Яна", "Без імені"), p.people.map { it.name })
        assertEquals(listOf(JobTitle.CASHIER, null), p.people.map { it.job })
        assertEquals(listOf("Каса", "Колеги"), ua.chudo.scanner.ui.cart.cartPeopleGroups(p.people).map { it.first })
        assertEquals("не магазин / немає прав", null, parseCartPick("null"))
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
