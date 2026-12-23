package ua.chudo.scanner.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.StringReader
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.concurrent.TimeUnit

class PromoSheet(client: OkHttpClient) {
    companion object {
        const val REFRESH_MS = 300_000L
        private const val URL = "https://docs.google.com/spreadsheets/d/1G2AuB_eOTTqbe8Jp0X-sZvVjeXwwVmtGzfU6gEACC3I/export?format=csv&gid=0"
    }

    private val http = client.newBuilder().callTimeout(12, TimeUnit.SECONDS).build()
    private val lock = Mutex()
    private var lastFetch = 0L
    private var cached: List<PromoCampaign>? = null

    suspend fun read(force: Boolean = false): List<PromoCampaign> = lock.withLock {
        val now = System.nanoTime()
        cached?.takeIf { !force && now - lastFetch < TimeUnit.SECONDS.toNanos(60) }?.let { return@withLock it }
        val fresh = withContext(Dispatchers.IO) {
            http.newCall(Request.Builder().url(URL).build()).execute().use { response ->
                val body = checkNotNull(response.body)
                check(response.isSuccessful && body.contentType()?.subtype == "csv")
                val source = body.source()
                val maxBytes = 2_000_000L
                check(!source.request(maxBytes + 1))
                parsePromoSheet(source.readUtf8())
            }
        }
        cached = fresh
        lastFetch = System.nanoTime()
        fresh
    }
}

data class PromoCampaign(
    val title: String,
    val brand: String,
    val supplier: String,
    val startsOn: String,
    val endsOn: String,
    val status: String,
    val details: List<Pair<String, String>>,
    /** «Канали і магазини»: `null` — уся мережа; інакше лише ці коди «ЧО NN» (без нулів попереду). */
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

    fun isActive(today: LocalDate = LocalDate.now(ZoneId.of("Europe/Kyiv"))): Boolean {
        if (status == "Діє") {
            val start = runCatching { LocalDate.parse(startsOn, promoDate) }.getOrNull()
            val end = runCatching { LocalDate.parse(endsOn, promoDate) }.getOrNull()
            return (start == null || start <= today) && (end == null || end >= today)
        }
        return false
    }
}

/** Список номерів після «ЧО»: «ЧО 13, 14, 16», «ЧО 17, ЧО 74». */
private val storeList = Regex("Ч[ОO]\\s*(\\d{1,4}(?:\\s*,\\s*(?:Ч[ОO]\\s*)?\\d{1,4}(?!\\d))*)", RegexOption.IGNORE_CASE)
private val storeNumber = Regex("\\d{1,4}")

internal fun normalizeStoreCode(code: String): String = code.trim().trimStart('0').ifEmpty { "0" }

/**
 * «Канали і магазини» → коди магазинів: «лише магазини ЧО 13, 14, 16» → {13, 14, 16};
 * «10 магазинів ЧО (… ЧО 17, 74, 76)» → {17, 74, 76}. Без номерів («Офлайн та онлайн», «усі магазини») — `null`.
 */
internal fun promoStores(channels: String): Set<String>? =
    storeList.findAll(channels)
        .flatMap { m -> storeNumber.findAll(m.groupValues[1]).map { normalizeStoreCode(it.value) } }
        .toSet().ifEmpty { null }

/** «Онлайн» без «офлайн» і без магазинів — акція лише на сайті. */
internal fun promoOnlineOnly(channels: String): Boolean {
    val t = channels.lowercase()
    return "онлайн" in t && "офлайн" !in t && "магазин" !in t && "чо " !in t
}

private val promoDate =DateTimeFormatter.ofPattern("dd.MM.uuuu").withResolverStyle(ResolverStyle.STRICT)

internal fun parsePromoSheet(csv: String): List<PromoCampaign> {
    val records = readPromoCsv(csv.removePrefix("\uFEFF"))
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
        PromoCampaign(title, cell("ТМ"), cell("Постачальник"), cell("Початок"), cell("Кінець"),
            cell("Статус"), extra.mapNotNull { key -> cell(key).takeIf(String::isNotBlank)?.let { key to it } },
            promoStores(channels), promoOnlineOnly(channels))
    }
}

private fun readPromoCsv(csv: String): List<List<String>> {
    val records = mutableListOf<List<String>>()
    val fields = mutableListOf<String>()
    val field = StringBuilder()
    var quoted = false
    fun endField() { fields += field.toString(); field.clear() }
    fun endRecord() { endField(); records += fields.toList(); fields.clear() }
    val reader = StringReader(csv)
    while (true) {
        val next = reader.read()
        if (next == -1) break
        val char = next.toChar()
        when {
            char == '"' && quoted -> {
                reader.mark(1)
                if (reader.read() == '"'.code) field.append('"')
                else { reader.reset(); quoted = false }
            }
            char == '"' && field.isEmpty() -> quoted = true
            quoted -> field.append(char)
            char == ',' -> endField()
            char == '\n' -> endRecord()
            char == '\r' -> {
                reader.mark(1)
                if (reader.read() != '\n'.code) reader.reset()
                endRecord()
            }
            else -> field.append(char)
        }
    }
    require(!quoted) { "Незавершене поле CSV." }
    if (fields.isNotEmpty() || field.isNotEmpty()) endRecord()
    return records
}
