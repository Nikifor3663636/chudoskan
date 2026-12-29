package ua.chudo.shared.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import ua.chudo.shared.core.ProductSummary

/** Свіжі ціни й мітки сайту для «Нещодавніх»: один запит на всі товари. */
object HistoryBadges {
    /** Тіло пошуку з ядра → ті самі поля, але для товарів [keys] (`url_key`). */
    fun body(searchBody: String, keys: List<String>): String {
        val query = Json.parseToJsonElement(searchBody).jsonObject.getValue("query").jsonPrimitive.content
            .replace("\$q:String!", "\$k:[String]")
            .replace("search:\$q", "filter:{url_key:{in:\$k}}")
        return buildJsonObject {
            put("query", query)
            put("variables", buildJsonObject { put("k", JsonArray(keys.map(::JsonPrimitive))); put("n", keys.size) })
        }.toString()
    }

    /** Записи, яких у цьому запуску ще не оновлювали. */
    fun missing(history: List<HistoryItem>, asked: Set<String>): List<String> =
        history.filter { it.urlKey !in asked }.map { it.urlKey }

    /** Мітки й свіжа ціна з [found]; порядок і решта полів — як були. */
    fun merge(history: List<HistoryItem>, found: List<ProductSummary>): List<HistoryItem> {
        val byKey = found.associateBy { it.urlKey }
        return history.map { h ->
            val p = byKey[h.urlKey] ?: return@map h
            val price = Cart.kop(p.price?.finalPrice)
            h.copy(
                id = p.id, labels = p.labels, discount = p.price?.discountPercent ?: 0.0, priceKop = price ?: h.priceKop,
                regularKop = if (price != null) Cart.kop(p.price?.regularPrice) else h.regularKop,
            )
        }
    }
}
