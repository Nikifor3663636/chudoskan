package ua.chudo.shared.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import ua.chudo.shared.KeyValueStore

/**
 * Рядок перерахунку: скільки продавець нарахував сканом і скільки за 1С у своєму магазині.
 * [inShop] — `null`, поки не знайшли товар або залишок невідомий.
 */
@Serializable
data class RecountLine(
    val barcode: String,
    val name: String = "",
    val counted: Int = 1,
    val inShop: Double? = null,
    val loading: Boolean = false,
)

/** Чисті правила перерахунку (без мережі) — однакові на Android і iPhone, під тести. */
object Recount {
    const val MAX = 9999

    /** Скан: новий товар — нагору з 1; уже є — +1 і теж нагору (видно, що щойно рахували). */
    fun add(lines: List<RecountLine>, barcode: String): Pair<List<RecountLine>, Boolean> {
        val found = lines.firstOrNull { it.barcode == barcode }
            ?: return (listOf(RecountLine(barcode, loading = true)) + lines) to true
        val next = found.copy(counted = (found.counted + 1).coerceAtMost(MAX))
        return (listOf(next) + lines.filter { it.barcode != barcode }) to false
    }

    /** Нова кількість; 0 — прибрати рядок. */
    fun setCount(lines: List<RecountLine>, barcode: String, count: Int): List<RecountLine> =
        if (count <= 0) lines.filter { it.barcode != barcode }
        else lines.map { if (it.barcode == barcode) it.copy(counted = count.coerceAtMost(MAX)) else it }

    /** Нараховано мінус 1С: >0 — зайве, <0 — не вистачає; `null` — залишок 1С невідомий. */
    fun diff(l: RecountLine): Double? = l.inShop?.let { l.counted - it }

    fun mismatch(l: RecountLine): Boolean = diff(l)?.let { kotlin.math.abs(it) > 0.0001 } ?: false

    fun units(lines: List<RecountLine>): Int = lines.sumOf { it.counted }

    /** 1 товар, 2 товари, 5 товарів, 21 товар. */
    fun goods(n: Int): String {
        val d = n % 10; val h = n % 100
        val w = when { d == 1 && h != 11 -> "товар"; d in 2..4 && h !in 12..14 -> "товари"; else -> "товарів" }
        return "$n $w"
    }

    /**
     * Текст, щоб надіслати адміну (месенджер, пошта). [counts] — чи можна показувати кількість 1С
     * (галочка «Показувати кількість співробітникам»); ні — лише нараховане.
     */
    fun shareText(lines: List<RecountLine>, shop: String, date: String, counts: Boolean): String = buildString {
        append("Перерахунок · ").append(shop).append(" · ").append(date).append('\n')
        append(goods(lines.size)).append(", одиниць: ").append(units(lines))
        if (counts) append(", розбіжностей: ").append(lines.count(::mismatch))
        append("\n\n")
        lines.sortedWith(compareByDescending<RecountLine> { counts && mismatch(it) }.thenBy { it.name.ifBlank { it.barcode } })
            .forEach { l ->
                append(l.name.ifBlank { "Без назви" }).append(" (").append(l.barcode).append("): ").append(l.counted).append(" шт")
                if (counts) {
                    val d = diff(l)
                    append(" · 1С: ").append(l.inShop?.let(::qty) ?: "?")
                    if (d != null && mismatch(l)) append(" · ").append(if (d > 0) "+" else "").append(qty(d))
                }
                append('\n')
            }
    }

    fun qty(v: Double): String = if (v == kotlin.math.floor(v)) v.toLong().toString() else ((v * 100).toLong() / 100.0).toString()
}

/**
 * Перерахунок на пристрої: переживає закриття застосунку. Назву й залишок 1С шукаємо у фоні —
 * спершу збережені на телефоні залишки, далі мережа.
 */
class RecountRepository(
    private val kv: KeyValueStore,
    private val offline: OfflineStock,
    private val stock: NetworkStock,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _lines = MutableStateFlow(read())
    val lines: StateFlow<List<RecountLine>> = _lines.asStateFlow()
    private var shopId = ""

    fun attach(shopId: String) {
        this.shopId = shopId
        _lines.value.filter { it.loading }.forEach { resolve(it.barcode) }
    }

    fun add(raw: String) {
        val bc = raw.trim().ifEmpty { return }
        var isNew = false
        _lines.update { Recount.add(it, bc).also { r -> isNew = r.second }.first }
        save()
        if (isNew) resolve(bc)
    }

    fun setCount(barcode: String, count: Int) { _lines.update { Recount.setCount(it, barcode, count) }; save() }

    fun clear() { _lines.value = emptyList(); save() }

    private fun resolve(bc: String) {
        scope.launch {
            val off = offline.snapshot.value?.byBarcode(bc)
            val (name, own) = if (off != null) off.name to off.qty else try {
                stock.byBarcode(shopId, bc)?.let { it.item.name to it.own } ?: ("" to null)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                "" to null
            }
            _lines.update { cur -> cur.map { if (it.barcode == bc) it.copy(name = name, inShop = own, loading = false) else it } }
            save()
        }
    }

    private fun save() = kv.put(KEY, json.encodeToString(ListSerializer(RecountLine.serializer()), _lines.value))

    private fun read(): List<RecountLine> = runCatching {
        json.decodeFromString(ListSerializer(RecountLine.serializer()), kv.get(KEY) ?: "[]")
    }.getOrDefault(emptyList())

    private companion object { const val KEY = "recount" }
}

/** Останній скан для смужки «Останні» на сканері. */
@Serializable
data class RecentScan(val barcode: String, val name: String = "")

object RecentScans {
    const val MAX = 10

    /** Новий — на початок; той самий код — переїжджає на початок (назва — свіжіша, якщо є). */
    fun push(list: List<RecentScan>, item: RecentScan): List<RecentScan> {
        val old = list.firstOrNull { it.barcode == item.barcode }
        val merged = item.copy(name = item.name.ifBlank { old?.name.orEmpty() })
        return (listOf(merged) + list.filter { it.barcode != item.barcode }).take(MAX)
    }
}

class RecentScansRepository(private val kv: KeyValueStore) {
    private val json = Json { ignoreUnknownKeys = true }
    private val _items = MutableStateFlow(read())
    val items: StateFlow<List<RecentScan>> = _items.asStateFlow()

    fun push(barcode: String, name: String = "") {
        _items.update { RecentScans.push(it, RecentScan(barcode, name)) }
        kv.put(KEY, json.encodeToString(ListSerializer(RecentScan.serializer()), _items.value))
    }

    private fun read(): List<RecentScan> = runCatching {
        json.decodeFromString(ListSerializer(RecentScan.serializer()), kv.get(KEY) ?: "[]")
    }.getOrDefault(emptyList())

    private companion object { const val KEY = "recent_scans" }
}
