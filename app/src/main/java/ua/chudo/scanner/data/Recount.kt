package ua.chudo.scanner.data

import android.content.Context
import androidx.core.content.edit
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

/**
 * Рядок перерахунку: скільки продавець нарахував сканом і скільки за 1С у своєму магазині
 * ([inShop] — `null`, поки не знайшли товар або залишок невідомий). Як у shared (iPhone).
 */
@Serializable
data class RecountLine(
    val barcode: String,
    val name: String = "",
    val counted: Int = 1,
    val inShop: Double? = null,
    val loading: Boolean = false,
)

/** Чисті правила перерахунку (без мережі) — однакові з iPhone, під тести. */
object Recount {
    const val MAX = 9999

    /** Скан: новий товар — нагору з 1; уже є — +1 і теж нагору. */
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

    /** «1С: 5 · не вистачає 2» / «1С: 5 · збігається»; кількість 1С приховано або невідома — штрихкод. */
    fun note(l: RecountLine, counts: Boolean): String {
        val d = diff(l)
        if (!counts || l.inShop == null || d == null) return l.barcode
        val what = when {
            !mismatch(l) -> "збігається"
            d > 0 -> "зайве +${qty(d)}"
            else -> "не вистачає ${qty(-d)}"
        }
        return "1С: ${qty(l.inShop)} · $what"
    }

    /** Текст, щоб надіслати адміну; [counts] — чи можна показувати кількість 1С. */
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

/** Перерахунок на телефоні: переживає закриття застосунку; назву й 1С шукаємо у фоні. */
class RecountRepository(
    context: Context,
    private val offline: OfflineStock,
    private val net: NetworkStockLookup,
) {
    private val sp = context.getSharedPreferences("recount", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _lines = MutableStateFlow(read())
    val lines: StateFlow<List<RecountLine>> = _lines.asStateFlow()
    private var employee: Employee? = null

    fun attach(employee: Employee) {
        this.employee = employee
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
        val e = employee ?: return
        scope.launch {
            val av = try {
                offline.byBarcode(e, bc) ?: net.byBarcode(e.shopId, bc)
            } catch (c: CancellationException) {
                throw c
            } catch (_: Exception) {
                null
            }
            _lines.update { cur -> cur.map { if (it.barcode == bc) it.copy(name = av?.item?.name.orEmpty(), inShop = av?.own, loading = false) else it } }
            save()
        }
    }

    private fun save() = sp.edit { putString(KEY, json.encodeToString(ListSerializer(RecountLine.serializer()), _lines.value)) }

    private fun read(): List<RecountLine> = runCatching {
        json.decodeFromString(ListSerializer(RecountLine.serializer()), sp.getString(KEY, null) ?: "[]")
    }.getOrDefault(emptyList())

    private companion object { const val KEY = "lines" }
}

/** Недавній скан для смужки «Останні» на сканері. */
@Serializable
data class RecentScan(val barcode: String, val name: String = "")

object RecentScans {
    const val MAX = 10

    /** Новий — на початок; той самий код — переїжджає на початок, відома назва не губиться. */
    fun push(list: List<RecentScan>, item: RecentScan): List<RecentScan> {
        val old = list.firstOrNull { it.barcode == item.barcode }
        val merged = item.copy(name = item.name.ifBlank { old?.name.orEmpty() })
        return (listOf(merged) + list.filter { it.barcode != item.barcode }).take(MAX)
    }
}

class RecentScansRepository(context: Context) {
    private val sp = context.getSharedPreferences("recent_scans", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val _items = MutableStateFlow(read())
    val items: StateFlow<List<RecentScan>> = _items.asStateFlow()

    fun push(barcode: String, name: String = "") {
        _items.update { RecentScans.push(it, RecentScan(barcode, name)) }
        sp.edit { putString(KEY, json.encodeToString(ListSerializer(RecentScan.serializer()), _items.value)) }
    }

    private fun read(): List<RecentScan> = runCatching {
        json.decodeFromString(ListSerializer(RecentScan.serializer()), sp.getString(KEY, null) ?: "[]")
    }.getOrDefault(emptyList())

    private companion object { const val KEY = "items" }
}
