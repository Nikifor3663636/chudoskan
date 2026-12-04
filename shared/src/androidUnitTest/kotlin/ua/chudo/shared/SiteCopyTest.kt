package ua.chudo.shared

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.data.OfflineGraphql
import ua.chudo.shared.data.SiteCopy
import ua.chudo.shared.data.TextStore

/** Повна копія сайту у вебі: синхронізація сторінками й відповіді на запити застосунку без інтернету. */
class SiteCopyTest {
    private fun store(): Pair<TextStore, HashMap<String, String>> {
        val memory = HashMap<String, String>()
        return object : TextStore {
            override suspend fun get(key: String) = memory[key]
            override suspend fun put(key: String, value: String?) { if (value == null) memory.remove(key) else memory[key] = value }
        } to memory
    }

    private fun row(id: Int, key: String, article: String, name: String, cats: List<Int>, at: String, details: String? = null) =
        """{"id":$id,"url_key":"$key","article":"$article","name":"$name","updated_at":"$at",
           "summary":{"id":$id,"external_id":"$article","name":"$name","url_key":"$key","categories":[${cats.joinToString(",") { "{\"id\":$it}" }}]},
           "details":${details ?: "null"}}"""

    /** База: [rows] сторінками по 500 за (updated_at, id); [ids] — усі id; категорії — 120 штук. */
    private class FakeDb(var rows: List<String>, var ids: List<Int>) {
        val calls = mutableListOf<String>()
        suspend fun rpc(fn: String, params: JsonObject): String {
            calls += fn
            return when (fn) {
                "site_catalog_changes" -> {
                    val afterId = params["p_after_id"]!!.jsonPrimitive.int
                    "[" + rows.filter { Json.parseToJsonElement(it).jsonObject["id"]!!.jsonPrimitive.int > afterId }.joinToString(",") + "]"
                }
                "site_catalog_ids" -> ids.joinToString(",", "[", "]")
                else -> error(fn)
            }
        }
        suspend fun get(path: String): String =
            if ("offset=0" in path) (1..120).joinToString(",", "[", "]") { """{"uid":"${b64(it + 9)}","url_path":"kat-${it + 9}"}""" } else "[]"
        private fun b64(n: Int) = java.util.Base64.getEncoder().encodeToString(n.toString().toByteArray())
    }

    private fun items(answer: String?) = Json.parseToJsonElement(answer!!).jsonObject["data"]!!.jsonObject["products"]!!.jsonObject["items"]!!.jsonArray

    @Test fun syncAndAnswer() = runBlocking {
        val (s, memory) = store()
        val db = FakeDb(
            listOf(
                row(1, "lego-city", "10698", "Конструктор LEGO City", listOf(27), "2026-12-02T01:00:00+00:00",
                    """{"description":{"html":"<p>Опис</p>"},"specifications":[]}"""),
                row(2, "bike", "MBB 1053-5", "Біговел дитячий", listOf(30), "2026-12-02T01:00:01+00:00"),
                row(3, "lego-friends", "41700", "Конструктор LEGO Friends", listOf(27, 30), "2026-12-02T01:00:02+00:00"),
            ),
            listOf(1, 2, 3),
        )
        val copy = SiteCopy(s, db::rpc, db::get)
        assertNull("копії ще немає — не відповідаємо", copy.answer("""{"query":"query(${'$'}q:String!,${'$'}n:Int!){products(search:${'$'}q,pageSize:${'$'}n){items{id}}}","variables":{"q":"lego","n":20}}"""))

        assertEquals(3, copy.sync(1000))
        assertEquals(Triple(3, 1, 1000L), copy.status())
        assertTrue("сховище поділене на частини", memory.keys.count { it.startsWith("site-copy:s:") } >= 2)

        val search = """{"query":"query(${'$'}q:String!,${'$'}n:Int!){products(search:${'$'}q,pageSize:${'$'}n){items{id}}}","variables":{"q":"%s","n":20}}"""
        assertEquals(listOf(1, 3), items(copy.answer(search.format("lego конструктор"))).map { it.jsonObject["id"]!!.jsonPrimitive.int }.sorted())
        assertEquals("точний артикул — першим", 2, items(copy.answer(search.format("mbb10535"))).first().jsonObject["id"]!!.jsonPrimitive.int)

        val card = items(copy.answer("""{"query":"query(${'$'}k:String!){products(filter:{url_key:{eq:${'$'}k}}){items{id}}}","variables":{"k":"lego-city"}}""")).single().jsonObject
        assertEquals("картка = товар зі списку + опис", "<p>Опис</p>", card["description"]!!.jsonObject["html"]!!.jsonPrimitive.content)
        assertEquals("Конструктор LEGO City", card["name"]!!.jsonPrimitive.content)

        val category = """{"query":"query(${'$'}c:String!,${'$'}n:Int!){products(filter:{category_uid:{eq:${'$'}c}},pageSize:${'$'}n){total_count items{id}}}","variables":{"c":"Mjc=","n":60}}"""
        assertEquals(2, items(copy.answer(category)).size)

        val route = Json.parseToJsonElement(copy.answer("""{"query":"query(${'$'}u:String!){route(url:${'$'}u){__typename}}","variables":{"u":"kat-27.html"}}""")!!)
        assertEquals("Mjc=", route.jsonObject["data"]!!.jsonObject["route"]!!.jsonObject["uid"]!!.jsonPrimitive.content)
        assertEquals(OfflineGraphql.NO_FILTERS, copy.answer("""{"query":"query(${'$'}c:String!){products(filter:{category_uid:{eq:${'$'}c}},pageSize:1){aggregations{attribute_code}}}","variables":{"c":"Mjc="}}"""))

        // Наступна синхронізація: лише нове після курсора; знятий із сайту товар прибрано.
        db.rows = db.rows + row(4, "doll", "A558B", "Пупс", listOf(27), "2026-12-03T01:00:00+00:00")
        db.ids = listOf(1, 3, 4)
        assertEquals(1, copy.sync(2000))
        assertEquals(3, copy.status().first)
        assertEquals(0, items(copy.answer(search.format("біговел"))).size)
        // Покажчик карток перебудовано після синхронізації: новий товар є, знятого немає.
        val byKey = """{"query":"query(${'$'}k:String!){products(filter:{url_key:{eq:${'$'}k}}){items{id}}}","variables":{"k":"%s"}}"""
        assertEquals("Пупс", items(copy.answer(byKey.format("doll"))).single().jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals(0, items(copy.answer(byKey.format("bike"))).size)
    }

    @Test fun suspiciousIdListRemovesNothing() = runBlocking {
        val (s, _) = store()
        val db = FakeDb((1..10).map { row(it, "p$it", "A$it", "Товар $it", listOf(27), "2026-12-02T01:00:${10 + it}+00:00") }, (1..10).toList())
        val copy = SiteCopy(s, db::rpc, db::get)
        copy.sync(1)
        db.ids = listOf(1)
        copy.sync(2 + 13L * 60 * 60 * 1000)
        assertEquals("1 id замість 10 — нічого не видаляємо", 10, copy.status().first)
    }

    /** Сама копія не завантажується: перший раз — лише кнопкою; далі — раз на 12 год. */
    @Test fun firstDownloadOnlyByButton() = runBlocking {
        val (s, _) = store()
        val db = FakeDb((1..3).map { row(it, "p$it", "A$it", "Товар $it", listOf(27), "2026-12-02T01:00:${10 + it}+00:00") }, (1..3).toList())
        val copy = SiteCopy(s, db::rpc, db::get)
        assertEquals(false, copy.syncIfDue(13L * 60 * 60 * 1000))
        assertTrue("копії немає — жодного запиту", db.calls.isEmpty())

        copy.sync(1000)
        db.calls.clear()
        assertEquals("менше 12 год — не оновлюємо", false, copy.syncIfDue(1000 + 60_000))
        assertTrue(db.calls.isEmpty())
        assertEquals("копія є, минуло 12 год — оновлюємо", true, copy.syncIfDue(1000 + 12L * 60 * 60 * 1000))
        assertTrue("site_catalog_changes" in db.calls)
    }

    @Test fun recognisesRequests() {
        assertEquals(27, OfflineGraphql.categoryId("Mjc="))
        assertNull(OfflineGraphql.categoryId("!!"))
        assertEquals("konstruktory/lego", OfflineGraphql.routePath("/konstruktory/lego.html?p=2"))
        assertNull("категорія з фільтрами — не відтворюємо", OfflineGraphql.parse(
            """{"query":"query(${'$'}c:String!,${'$'}n:Int!){products(filter:{category_uid:{eq:${'$'}c},seriya:{in:[\"12\"]}},pageSize:${'$'}n){items{id}}}","variables":{"c":"Mjc=","n":60}}""",
        ))
    }
}

class SiteCopyPhotoTest {
    private fun entry(id: Int, article: String, url: String?) = ua.chudo.shared.data.SiteCopyEntry(
        id, "u$id", ua.chudo.shared.data.OfflineGraphql.key(article), article.lowercase(), "n", ",",
        if (url == null) """{"id":$id}""" else """{"id":$id,"small_image":{"url":"$url"}}""",
    )

    @Test
    fun `ціна на сайті з копії — за кодом 1С з фото й за артикулом`() {
        val img = "https://chudo-ostriv.com.ua/media/catalog/product/cache/74c1/b/o/boc335391_1.jpg"
        val idx = ua.chudo.shared.data.priceIndex(listOf(
            ua.chudo.shared.data.SiteCopyEntry(1, "u1", "5785", "5785", "n", ",",
                """{"id":1,"small_image":{"url":"$img"},"price_range":{"minimum_price":{"regular_price":{"value":2599,"currency":"UAH"},"final_price":{"value":1999.5,"currency":"UAH"}}}}"""),
            ua.chudo.shared.data.SiteCopyEntry(2, "u2", "x1", "x1", "n", ",", """{"id":2}"""),
        ))
        assertEquals(1999.5, idx["c:boc335391"]!!, 0.001)
        assertEquals(1999.5, idx["a:5785"]!!, 0.001)
        assertNull(idx["a:x1"])
    }

    @Test
    fun `фото за кодом 1С з назви файлу й за артикулом, без заглушки`() {
        val idx = ua.chudo.shared.data.photoIndex(listOf(
            entry(1, "21276", "https://chudo-ostriv.com.ua/media/catalog/product/cache/74c1/b/o/boc335391_1.jpg"),
            entry(2, "HJT00", "https://chudo-ostriv.com.ua/static/placeholder/small_image.jpg"),
            entry(3, "X1", null),
        ))
        assertEquals("https://chudo-ostriv.com.ua/media/catalog/product/cache/74c1/b/o/boc335391_1.jpg", idx["c:boc335391"])
        assertEquals(idx["c:boc335391"], idx["a:21276"])
        assertNull(idx["a:hjt00"])
        assertNull(idx["a:x1"])
    }

    @Test
    fun `копія сайту дає фото без пошуку на сайті`() = runBlocking {
        var searched = 0
        val images = ua.chudo.shared.data.SiteImages(local = { c, a -> if (c == "BOC335391" || a == "21276") "photo" else null }) { searched++; emptyList<ua.chudo.shared.core.ProductSummary>() }
        assertEquals("photo", images.image("5702017815503", "21276", "Кріпер", "BOC335391"))
        assertEquals(0, searched)
        assertNull(images.image("1", "nope", "", "BOC1", remote = false))
        assertEquals(0, searched)
    }
}
