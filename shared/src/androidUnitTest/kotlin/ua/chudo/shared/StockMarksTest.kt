package ua.chudo.shared

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ua.chudo.shared.data.StockMarks
import ua.chudo.shared.core.Price
import ua.chudo.shared.core.ProductSummary
import ua.chudo.shared.core.StockStatus

class StockMarksTest {
    private fun product(id: Long, code: String?, vararg labels: String) = ProductSummary(
        id, "5859", "x", "x", ".html", StockStatus.IN_STOCK, Price(70.0, 100.0, 30.0, "UAH"),
        code?.let { "https://chudo-ostriv.com.ua/media/catalog/product/b/o/${it}_1.jpg" }, false, labels.toList(),
    )

    @Test fun bodyJoinsSearches() {
        val base = """{"query":"query(${'$'}q:String!,${'$'}n:Int!){products(search:${'$'}q,pageSize:${'$'}n){total_count items{id categories{id}}}}","variables":{"q":"","n":1}}"""
        val o = Json.parseToJsonElement(StockMarks.body(base, listOf("5859", "M \"1\""))).jsonObject
        assertEquals(
            "query(\$q0:String!,\$q1:String!){a0:products(search:\$q0,pageSize:10){items{id categories{id}}} a1:products(search:\$q1,pageSize:10){items{id categories{id}}}}",
            o.getValue("query").jsonPrimitive.content,
        )
        assertEquals("M \"1\"", o.getValue("variables").jsonObject.getValue("q1").jsonPrimitive.content)
    }

    @Test fun mergesAnswers() = assertEquals(
        """{"data":{"products":{"total_count":2,"items":[{"id":1},{"id":2}]}}}""",
        StockMarks.merged("""{"data":{"a0":{"items":[{"id":1}]},"a1":null,"a2":{"items":[{"id":2}]}}}"""),
    )

    @Test fun codeFromPhoto() {
        assertEquals("boc155681", StockMarks.imageCode("https://x/b/o/BOC155681_1.jpg"))
        assertEquals("odr019749", StockMarks.imageCode("https://x/o/d/odr019749_1_1.jpeg"))
        assertNull(StockMarks.imageCode("https://x/p/placeholder.jpg"))
        assertNull(StockMarks.imageCode(null))
    }

    /** Рядки екрана — одним запитом; той самий артикул в іншого товару не беремо; удруге не питаємо. */
    @Test fun oneRequestPerScreenAndOnlyOwnCode() = runBlocking<Unit> {
        val asked = mutableListOf<List<String>>()
        val marks = StockMarks { asked += it; listOf(product(1, "boc315512"), product(2, "boc155681", "Хіт"), product(3, null)) }
        coroutineScope {
            launch { marks.load("BOC155681", "5859, BOC155681.jpg", "482") }
            launch { marks.load("BOC2", "", "4823") }
            launch { marks.load("", "77", "1") }
        }
        assertEquals(listOf(listOf("5859", "4823")), asked)
        assertEquals(mapOf("boc155681" to 2L), marks.found.value.mapValues { it.value.id })
        marks.load("BOC2", "", "4823")
        assertEquals(1, asked.size)
    }

    /** Більше десяти пошуків в одному запиті сайт відхиляє. */
    @Test fun noMoreThanTenSearchesPerRequest() = runBlocking<Unit> {
        val sizes = mutableListOf<Int>()
        val marks = StockMarks { sizes += it.size; emptyList() }
        coroutineScope { repeat(23) { i -> launch { marks.load("BOC$i", "a$i", "") } } }
        assertEquals(listOf(10, 10, 3), sizes)
    }

    /** Рядок, що питав, прокрутили — решта пачки все одно отримує мітки. Немає зв'язку — питаємо знову. */
    @Test fun survivesCancelAndErrors() = runBlocking<Unit> {
        var fail = false
        var calls = 0
        val marks = StockMarks { calls++; if (fail) error("мережа"); kotlinx.coroutines.delay(1000); listOf(product(1, "boc1"), product(2, "boc2")) }
        coroutineScope {
            val first = launch { marks.load("BOC1", "1", "") }
            launch { marks.load("BOC2", "2", "") }
            launch { kotlinx.coroutines.delay(600); first.cancel() }
        }
        assertEquals(setOf("boc2"), marks.found.value.keys)
        fail = true
        assertEquals(false, marks.load("BOC1", "1", ""))
        fail = false
        assertEquals(true, marks.load("BOC1", "1", ""))
        assertEquals(setOf("boc1", "boc2"), marks.found.value.keys)
        assertEquals(4, calls)
    }

    /** Мітки й ціна одного рядка питають той самий товар: один запит, і скасування одного не заважає другому. */
    @Test fun twoAskersOfOneProduct() = runBlocking<Unit> {
        var calls = 0
        val marks = StockMarks { calls++; listOf(product(1, "boc1")) }
        var second = false
        coroutineScope {
            val first = launch { marks.load("BOC1", "1", "") }
            launch { second = marks.load("BOC1", "1", "") }
            launch { kotlinx.coroutines.delay(50); first.cancel() }
        }
        assertEquals(true, second)
        assertEquals(1, calls)
        assertEquals(setOf("boc1"), marks.found.value.keys)
    }

    /** «-30%» — лише коли й у магазині ціна знижена; відсоток — від ціни в рядку. */
    @Test fun discountOnlyWithSalePrice() {
        val p = product(1, "boc1", "Акція", "Хіт")
        assertEquals(listOf("Акція", "Хіт") to 30.0, StockMarks.labels(p, 70.0))
        assertEquals(listOf("Акція", "Хіт") to 25.0, StockMarks.labels(p, 75.0))
        assertEquals(listOf("Хіт") to 0.0, StockMarks.labels(p, 100.0))
        assertEquals(listOf("Хіт") to 0.0, StockMarks.labels(p, 120.0))
        val full = p.copy(price = Price(100.0, 100.0, 0.0, "UAH"), labels = listOf("Хіт"))
        assertEquals(listOf("Хіт") to 0.0, StockMarks.labels(full, 75.0))
        assertEquals(listOf("Хіт") to 0.0, StockMarks.labels(p, null))
    }
}
