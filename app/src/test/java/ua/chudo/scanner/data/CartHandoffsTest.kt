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
}
