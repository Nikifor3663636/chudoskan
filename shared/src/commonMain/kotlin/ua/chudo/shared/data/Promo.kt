package ua.chudo.shared.data

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText

/**
 * Акції мережі — текстові кампанії з таблиці (як на Android, PromoSheet.kt).
 * «Канали і магазини» визначають, де акція діє: уся мережа, лише окремі «ЧО NN» або лише онлайн.
 */
data class PromoCampaign(
    val title: String,
    val brand: String,
    val supplier: String,
    val startsOn: String,
    val endsOn: String,
    val status: String,
    val details: List<Pair<String, String>>,
    /** `null` — уся мережа; інакше лише ці коди «ЧО NN» (без нулів попереду). */
    val stores: Set<String>? = null,
    /** Лише онлайн — у магазинах не діє. */
    val onlineOnly: Boolean = false,
) {
    /** Акція лише для окремих магазинів. */
    val limitedToStores: Boolean get() = stores != null

    /** Чи діє акція в магазині [storeCode] («ЧО 22» → "22"); код невідомий — лише акції для всієї мережі. */
    fun appliesTo(storeCode: String?): Boolean = when {
        onlineOnly -> false
        stores == null -> true
        else -> storeCode?.let(::normalizeStoreCode) in stores
    }

    /** «Діє» і сьогодні ([today] — РРРРММДД) між початком і кінцем; дати без кінця — до розпродажу. */
    fun isActive(today: Int): Boolean {
        if (status != "Діє") return false
        val start = promoDate(startsOn)
        val end = promoDate(endsOn)
        return (start == null || start <= today) && (end == null || end >= today)
    }
}

/** «15.10.2026» → 20261015; інше — `null`. */
internal fun promoDate(s: String): Int? {
    val m = Regex("""^(\d{2})\.(\d{2})\.(\d{4})$""").matchEntire(s.trim()) ?: return null
    val (d, mo, y) = m.destructured
    if (mo.toInt() !in 1..12 || d.toInt() !in 1..31) return null
    return y.toInt() * 10000 + mo.toInt() * 100 + d.toInt()
}

private val storeList = Regex("Ч[ОO]\\s*(\\d{1,4}(?:\\s*,\\s*(?:Ч[ОO]\\s*)?\\d{1,4}(?!\\d))*)", RegexOption.IGNORE_CASE)
private val storeNumber = Regex("\\d{1,4}")

internal fun normalizeStoreCode(code: String): String = code.trim().trimStart('0').ifEmpty { "0" }

/** «лише магазини ЧО 13, 14» → {13, 14}; «10 магазинів ЧО (… ЧО 17, 74)» → {17, 74}; без номерів — `null`. */
internal fun promoStores(channels: String): Set<String>? =
    storeList.findAll(channels)
        .flatMap { m -> storeNumber.findAll(m.groupValues[1]).map { normalizeStoreCode(it.value) } }
        .toSet().ifEmpty { null }

/** «Онлайн» без «офлайн» і без магазинів — акція лише на сайті. */
internal fun promoOnlineOnly(channels: String): Boolean {
    val t = channels.lowercase()
    return "онлайн" in t && "офлайн" !in t && "магазин" !in t && "чо " !in t
}

fun parsePromoSheet(csv: String): List<PromoCampaign> {
    val records = readCsv(csv.removePrefix("﻿"))
    val columns = records.firstOrNull().orEmpty().map(String::trim)
    val required = listOf("Тема акції", "Початок", "Кінець", "Статус")
    require(required.all { it in columns }) { "Не знайдено колонки акцій." }
    // «Період у механіці» не показуємо (рішення власника 23.12): дати акції вже є в картці.
    val extra = listOf("Днів до старту / кінця", "Пріоритет", "Умови",
        "Канали і магазини", "Інші особливості", "Артикулів", "Дата листа")
    return records.drop(1).mapNotNull { row ->
        fun cell(column: String) = row.getOrNull(columns.indexOf(column)).orEmpty().trim()
        val title = cell("Тема акції")
        if (title.isBlank()) return@mapNotNull null
        val channels = cell("Канали і магазини")
        PromoCampaign(
            title, cell("ТМ"), cell("Постачальник"), cell("Початок"), cell("Кінець"), cell("Статус"),
            extra.mapNotNull { key -> cell(key).takeIf(String::isNotBlank)?.let { key to it } },
            promoStores(channels), promoOnlineOnly(channels),
        )
    }
}

private fun readCsv(csv: String): List<List<String>> {
    val records = mutableListOf<List<String>>()
    val fields = mutableListOf<String>()
    val field = StringBuilder()
    var quoted = false
    fun endField() { fields += field.toString(); field.clear() }
    fun endRecord() { endField(); records += fields.toList(); fields.clear() }
    var i = 0
    while (i < csv.length) {
        val c = csv[i]
        when {
            c == '"' && quoted -> if (csv.getOrNull(i + 1) == '"') { field.append('"'); i++ } else quoted = false
            c == '"' && field.isEmpty() -> quoted = true
            quoted -> field.append(c)
            c == ',' -> endField()
            c == '\n' -> endRecord()
            c == '\r' -> { if (csv.getOrNull(i + 1) == '\n') i++; endRecord() }
            else -> field.append(c)
        }
        i++
    }
    require(!quoted) { "Незавершене поле CSV." }
    if (fields.isNotEmpty() || field.isNotEmpty()) endRecord()
    return records
}

/** Таблиця акцій; остання вдала відповідь зберігається — без мережі показуємо її. */
@OptIn(kotlin.time.ExperimentalTime::class)
class PromoSheet(private val http: HttpClient, private val store: TextStore) {
    suspend fun read(): Loaded<List<PromoCampaign>> = try {
        val body = http.get(URL).bodyAsText()
        val list = parsePromoSheet(body)
        runCatching { store.put(KEY, body); store.put("$KEY:at", kotlin.time.Clock.System.now().toEpochMilliseconds().toString()) }
        Loaded(list)
    } catch (e: Exception) {
        val saved = if (e.isNetworkFailure()) runCatching { store.get(KEY) }.getOrNull() else null
        saved?.let { Loaded(parsePromoSheet(it), runCatching { store.get("$KEY:at") }.getOrNull()?.toLongOrNull() ?: 0L) } ?: throw e
    }

    private companion object {
        const val URL = "https://docs.google.com/spreadsheets/d/1G2AuB_eOTTqbe8Jp0X-sZvVjeXwwVmtGzfU6gEACC3I/export?format=csv&gid=0"
        const val KEY = "promo-sheet"
    }
}
