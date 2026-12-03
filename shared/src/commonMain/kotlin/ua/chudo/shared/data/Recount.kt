package ua.chudo.shared.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import ua.chudo.shared.KeyValueStore
import kotlin.math.abs

/**
 * Рядок перерахунку полиці: скільки штук нарахували сканом і скільки за 1С у своєму магазині.
 * [expected] — `null`, поки не знаємо (немає мережі); [inStock] — `false`, якщо такого товару немає в 1С.
 */
@Serializable
data class RecountLine(
    val barcode: String,
    val name: String = "",
    val article: String = "",
    val counted: Int = 1,
    val expected: Double? = null,
    val inStock: Boolean? = null,
)

enum class RecountStatus(val title: String) {
    PENDING("Перевіряємо…"),
    MATCH("Збігається"),
    SHORTAGE("Недостача"),
    SURPLUS("Надлишок"),
    UNKNOWN("Немає в 1С"),
}

/** Підсумок: скільки товарів у кожному стані. */
data class RecountSummary(val match: Int, val shortage: Int, val surplus: Int, val unknown: Int, val pending: Int) {
    val mismatched get() = shortage + surplus
}

/**
 * «Перерахунок»: продавець сканує полицю підряд (кожен скан +1), застосунок порівнює з залишком 1С свого
 * магазину. Порівнюємо лише відскановане — полиця, а не весь склад.
 */
object Recount {
    const val MAX_QTY = 9999

    /** +1 до товару; новий — на початок списку. */
    fun add(lines: List<RecountLine>, barcode: String): List<RecountLine> {
        val old = lines.firstOrNull { it.barcode == barcode }
            ?: return listOf(RecountLine(barcode)) + lines
        return lines.map { if (it === old) it.copy(counted = (it.counted + 1).coerceAtMost(MAX_QTY)) else it }
    }

    /** Нова кількість; 0 і менше — прибрати товар. */
    fun setQty(lines: List<RecountLine>, barcode: String, qty: Int): List<RecountLine> =
        if (qty <= 0) lines.filter { it.barcode != barcode }
        else lines.map { if (it.barcode == barcode) it.copy(counted = qty.coerceAtMost(MAX_QTY)) else it }

    /** Що відомо з 1С: товар є — назва й залишок свого магазину; [found] `false` — такого товару в 1С немає. */
    fun resolve(lines: List<RecountLine>, barcode: String, found: Boolean, name: String = "", article: String = "", expected: Double = 0.0) =
        lines.map {
            if (it.barcode != barcode) it
            else if (!found) it.copy(inStock = false, expected = null)
            else it.copy(name = name.ifBlank { it.name }, article = article.ifBlank { it.article }, expected = expected, inStock = true)
        }

    fun status(line: RecountLine): RecountStatus = when {
        line.inStock == false -> RecountStatus.UNKNOWN
        line.expected == null -> RecountStatus.PENDING
        abs(line.counted - line.expected) < 0.001 -> RecountStatus.MATCH
        line.counted < line.expected -> RecountStatus.SHORTAGE
        else -> RecountStatus.SURPLUS
    }

    fun summary(lines: List<RecountLine>): RecountSummary {
        val by = lines.groupingBy(::status).eachCount()
        return RecountSummary(
            by[RecountStatus.MATCH] ?: 0, by[RecountStatus.SHORTAGE] ?: 0, by[RecountStatus.SURPLUS] ?: 0,
            by[RecountStatus.UNKNOWN] ?: 0, by[RecountStatus.PENDING] ?: 0,
        )
    }

    /** Скільки штук нарахували всього. */
    fun units(lines: List<RecountLine>): Int = lines.sumOf { it.counted }

    /**
     * Рядок під назвою: «порахували 3 · у 1С 5» — лише якщо співробітнику показують кількість 1С ([counts]);
     * інакше — тільки «порахували 3» (стан підказує, чи збігається).
     */
    fun detail(line: RecountLine, counts: Boolean, format: (Double) -> String): String {
        val got = "порахували ${line.counted}"
        val exp = line.expected
        return if (counts && exp != null && line.inStock != false) "$got · у 1С ${format(exp)}" else got
    }

    /** Текст для адміна («Поділитися»): спершу розбіжності, далі «немає в 1С», в кінці — скільки збіглося. */
    fun report(lines: List<RecountLine>, shop: String, at: String, counts: Boolean, format: (Double) -> String): String {
        val s = summary(lines)
        val out = StringBuilder("Перерахунок · $shop · $at\n")
        out.append("Товарів: ${lines.size}, штук: ${units(lines)}. Збігається: ${s.match}, розбіжностей: ${s.mismatched}, немає в 1С: ${s.unknown}")
        if (s.pending > 0) out.append(", не перевірено: ${s.pending}")
        out.append('\n')
        fun section(title: String, pick: (RecountStatus) -> Boolean) {
            val part = lines.filter { pick(status(it)) }
            if (part.isEmpty()) return
            out.append("\n$title:\n")
            part.forEach { l ->
                val name = l.name.ifBlank { l.barcode }
                val art = l.article.ifBlank { null }?.let { " (арт. $it)" }.orEmpty()
                out.append("• $name$art — ${status(l).title.lowercase()}, ${detail(l, counts, format)} · ${l.barcode}\n")
            }
        }
        section("Розбіжності") { it == RecountStatus.SHORTAGE || it == RecountStatus.SURPLUS }
        section("Немає в 1С") { it == RecountStatus.UNKNOWN }
        section("Не перевірено") { it == RecountStatus.PENDING }
        return out.toString().trimEnd()
    }
}

/** Перерахунок свого магазину на пристрої: переживає перезавантаження сторінки; у кожного магазину — свій. */
class RecountRepository(private val read: (String) -> String?, private val write: (String, String?) -> Unit) {
    constructor(kv: KeyValueStore) : this(kv::get, kv::put)

    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(RecountLine.serializer())
    private var shopId = ""
    private val _lines = MutableStateFlow<List<RecountLine>>(emptyList())
    val lines: StateFlow<List<RecountLine>> = _lines.asStateFlow()

    fun attach(shop: String) {
        if (shop == shopId) return
        shopId = shop
        _lines.value = runCatching { json.decodeFromString(serializer, read(key()) ?: "[]") }.getOrDefault(emptyList())
    }

    fun add(barcode: String) = change { Recount.add(it, barcode) }
    fun setQty(barcode: String, qty: Int) = change { Recount.setQty(it, barcode, qty) }
    fun resolve(barcode: String, found: Boolean, name: String = "", article: String = "", expected: Double = 0.0) =
        change { Recount.resolve(it, barcode, found, name, article, expected) }
    fun clear() = change { emptyList() }

    private fun change(f: (List<RecountLine>) -> List<RecountLine>) {
        _lines.update(f)
        write(key(), json.encodeToString(serializer, _lines.value))
    }

    private fun key() = "recount_$shopId"
}
