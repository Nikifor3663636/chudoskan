package ua.chudo.shared

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.data.SearchPages

/** Пошук сайту сторінками: показуємо всі знайдені товари, а не лише перші 20. */
class SearchPagesTest {
    // Таке тіло дає ядро (build_search_body).
    private val base = """{"query":"query(${'$'}q:String!,${'$'}n:Int!){products(search:${'$'}q,pageSize:${'$'}n){total_count items{id}}}","variables":{"q":"lego","n":100}}"""

    @Test fun addsCurrentPage() {
        val o = Json.parseToJsonElement(SearchPages.body(base, 3)).jsonObject
        val q = o.getValue("query").jsonPrimitive.content
        assertTrue(q.contains("\$p:Int!)"))
        assertTrue(q.contains("pageSize:\$n,currentPage:\$p)"))
        val v = o.getValue("variables").jsonObject
        assertEquals("lego", v.getValue("q").jsonPrimitive.content)
        assertEquals(100, v.getValue("n").jsonPrimitive.int)
        assertEquals(3, v.getValue("p").jsonPrimitive.int)
    }

    @Test fun totalAndPages() {
        assertEquals(1162, SearchPages.total("""{"data":{"products":{"total_count":1162,"items":[]}}}"""))
        assertNull(SearchPages.total("""{"errors":[]}"""))
        assertEquals(12, SearchPages.pages(1162))
        assertEquals(1, SearchPages.pages(100))
        assertEquals(0, SearchPages.pages(0))
    }

    @Test fun moreOnlyWhenFirstPageFull() {
        assertTrue(SearchPages.hasMore(20))
        assertFalse(SearchPages.hasMore(7))
    }

    @Test fun mergeKeepsOrderWithoutRepeats() {
        assertEquals(listOf(1, 2, 3, 4), SearchPages.merge(listOf(1, 2), listOf(2, 3, 1, 4)) { it })
    }
}
