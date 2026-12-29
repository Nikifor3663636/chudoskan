package ua.chudo.shared.data

import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import ua.chudo.shared.core.ProductSummary

/**
 * Товар сайту для рядків «Залишків» — щоб показати його мітки. Рядки, що з'явились на екрані разом, питаємо
 * одним запитом. Той самий товар впізнаємо за кодом 1С у назві файлу фото: артикул буває однаковий у різних товарів.
 * Викликати з одного потоку (екран).
 */
class StockMarks(private val ask: suspend (List<String>) -> List<ProductSummary>) {
    private val _found = MutableStateFlow<Map<String, ProductSummary>>(emptyMap())
    /** Ключ — [key] коду 1С. */
    val found: StateFlow<Map<String, ProductSummary>> = _found.asStateFlow()

    private val known = HashSet<String>()
    private val waiting = LinkedHashMap<String, String>()
    /** Скільки викликів чекають той самий товар (мітки й ціна одного рядка). */
    private val askers = HashMap<String, Int>()
    private val lock = Mutex()

    /** `false` — сайт не відповів, варто спитати ще раз. */
    suspend fun load(code: String, article: String, barcode: String): Boolean {
        val k = key(code)
        val query = cleanArticle(article).ifBlank { barcode.trim() }
        if (k.isEmpty() || query.isEmpty() || k in known) return true
        waiting[k] = query
        askers[k] = (askers[k] ?: 0) + 1
        try {
            delay(GATHER_MS) // збираємо сусідні рядки; прокручені повз — скасовуються й не питаються
            lock.withLock {
                if (k !in waiting) return k in known
                val batch = (listOf(k) + waiting.keys.filter { it != k }).take(BATCH).associateWith { waiting.getValue(it) }
                try {
                    val byCode = ask(batch.values.distinct()).mapNotNull { p -> imageCode(p.image)?.let { it to p } }.toMap()
                    known += batch.keys
                    _found.value += byCode.filterKeys { it in batch }
                } catch (e: CancellationException) {
                    throw e // рядок зник з екрана — решта пачки спитає сама
                } catch (_: Exception) {
                    // Немає зв'язку: рядок спитає ще раз.
                }
                batch.keys.forEach { waiting.remove(it) }
                return k in known
            }
        } finally {
            val left = (askers[k] ?: 1) - 1
            if (left > 0) askers[k] = left else { askers.remove(k); waiting.remove(k) }
        }
    }

    companion object {
        const val GATHER_MS = 200L
        /** Сайт відхиляє запит, де пошуків більше десяти («Max Aliases in query should be 10»). */
        const val BATCH = 10
        private const val PER_QUERY = 10
        private val CODE_FILE = Regex("""/([a-z]+[0-9]+)[_.][^/]*$""", RegexOption.IGNORE_CASE)

        fun key(code: String) = code.trim().lowercase()

        /** Код 1С з адреси фото: `…/b/o/boc319795_1.jpg` → «boc319795»; бувають і інші коди: ODR, BUK, DPK. */
        fun imageCode(url: String?): String? = url?.let { CODE_FILE.find(it) }?.groupValues?.get(1)?.lowercase()

        /** Тіло пошуку з ядра → один запит на всі [queries]. */
        fun body(searchBody: String, queries: List<String>): String {
            val fields = Json.parseToJsonElement(searchBody).jsonObject.getValue("query").jsonPrimitive.content
                .substringAfter("items{").removeSuffix("}}}")
            return buildJsonObject {
                put("query", queries.indices.joinToString(",", "query(", ")") { "\$q$it:String!" } +
                    queries.indices.joinToString(" ", "{", "}") { "a$it:products(search:\$q$it,pageSize:$PER_QUERY){items{$fields}}" })
                put("variables", buildJsonObject { queries.forEachIndexed { i, q -> put("q$i", q) } })
            }.toString()
        }

        /** Відповідь на [body] → звичайна відповідь пошуку з усіма товарами. */
        fun merged(response: String): String {
            val data = Json.parseToJsonElement(response).jsonObject["data"] as? JsonObject ?: error("Сайт не відповів на пошук")
            return OfflineGraphql.products(data.values.flatMap { (it as? JsonObject)?.get("items") as? JsonArray ?: emptyList() }.filterIsInstance<JsonObject>())
        }

        /**
         * Мітки й знижка для рядка з ціною [shown]. Знижка сайту часто не діє в магазині, тож «Акція» / «-30%» —
         * лише коли й ціна в рядку нижча за звичайну; відсоток — від ціни в рядку. Ціни ще немає (`null`) — без знижки.
         */
        fun labels(p: ProductSummary, shown: Double?): Pair<List<String>, Double> {
            val site = p.price
            return when {
                shown == null || site == null -> p.labels.filter { it != CardLabel.PROMO.title } to 0.0
                abs(shown - site.finalPrice) < 1 -> p.labels to site.discountPercent
                p.discounted() && shown <= site.regularPrice * 0.99 -> p.labels to (site.regularPrice - shown) / site.regularPrice * 100
                else -> p.labels.filter { it != CardLabel.PROMO.title } to 0.0
            }
        }
    }
}
