package ua.chudo.scanner.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Пошук сайту сторінками: перша відповідь — 20 товарів одразу, решту догружаємо по [SIZE]
 * (сайт за раз віддає й тисячу, але це ~20 с; сторінка зі 100 — ~2 с).
 * Тіло запиту — з ядра (`buildSearchBody`), до нього додаємо `currentPage`.
 */
object SearchPages {
    const val SIZE = 100

    /** Скільки сторінок догружати одночасно. */
    const val PARALLEL = 3

    /** Перша відповідь неповна (сайт віддав рівно стільки, скільки просили) — є що догружати. */
    fun hasMore(firstCount: Int, firstPageSize: Int = 20): Boolean = firstCount >= firstPageSize

    /** Тіло з ядра + сторінка [page] (з 1). */
    fun body(base: String, page: Int): String {
        val o = Json.parseToJsonElement(base).jsonObject
        val query = o.getValue("query").jsonPrimitive.content
            .replace("\$n:Int!)", "\$n:Int!,\$p:Int!)")
            .replace("pageSize:\$n)", "pageSize:\$n,currentPage:\$p)")
        val vars = o.getValue("variables").jsonObject
        return buildJsonObject {
            put("query", query)
            put("variables", buildJsonObject { vars.forEach { (k, v) -> put(k, v) }; put("p", page) })
        }.toString()
    }

    /** `total_count` з відповіді; немає — null. */
    fun total(response: String): Int? = runCatching {
        Json.parseToJsonElement(response).jsonObject.getValue("data").jsonObject.getValue("products").jsonObject
            .getValue("total_count").jsonPrimitive.int
    }.getOrNull()

    fun pages(total: Int, size: Int = SIZE): Int = if (total <= 0) 0 else (total + size - 1) / size

    /** Додати нові товари в кінець, без повторів (за [id]). */
    fun <T> merge(have: List<T>, more: List<T>, id: (T) -> Any): List<T> {
        val seen = have.mapTo(HashSet(), id)
        return have + more.filter { seen.add(id(it)) }
    }
}
