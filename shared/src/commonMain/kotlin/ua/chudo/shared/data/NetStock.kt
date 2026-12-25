package ua.chudo.shared.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Товар із залишків мережі (1С): назва, код, артикул і кількість по складах «ЧО NN». */
data class NetItem(val name: String, val code: String, val article: String, val q: Map<String, Double>) {
    val total: Double get() = q.values.filter { it > 0 }.sum()
}

/** Склад мережі: назва, місто й прив'язаний магазин застосунку. */
data class StoreDoc(val name: String, val city: String, val shopId: String?)

/** Кількість у магазині мережі. */
data class StoreQty(val code: String, val name: String, val qty: Double)

/** Що показати співробітнику по товару із залишків мережі. */
data class NetAvailability(
    val barcode: String,
    val item: NetItem,
    /** Код свого магазину в 1С; `null` — магазин ще не прив'язано до складу. */
    val ownCode: String?,
    /** Кількість у своєму магазині (0 — немає); `null`, якщо свій код невідомий. */
    val own: Double?,
    /** Магазини того самого міста з кількістю > 0, за спаданням кількості. */
    val city: List<StoreQty>,
    val cityName: String?,
    /** Коли завантажено залишки (timestamptz з бази, як є). */
    val updatedAt: String?,
)

/** Рядок «Наявності в мережі»: магазин, місто, кількість; свій — з позначкою «ваш». */
data class NetStoreRow(val code: String, val name: String, val city: String, val qty: Double, val own: Boolean)

/** Місто-чип: назва й сума по місту. */
data class NetCity(val name: String, val total: Double, val rows: List<NetStoreRow>)

/** Рівень залишку: як на Android — немає / мало (≤ 2) / є. */
enum class StockLevel { NONE, LOW, OK }

fun stockLevel(quantity: Double) = when {
    quantity <= 0 -> StockLevel.NONE
    quantity <= 2 -> StockLevel.LOW
    else -> StockLevel.OK
}

/** 3.0 → «3», 2.5 → «2,5». */
fun qtyText(v: Double): String =
    if (v == kotlin.math.floor(v)) v.toLong().toString() else v.toString().replace('.', ',')

object NetworkAvailability {
    /**
     * Хто бачить залишки інших магазинів («Магазини міста», «Усі N шт у мережі»): лише адмін мережі
     * й адмін залишків. Співробітник і адмін магазину — тільки свій магазин (правило власника).
     */
    fun seesNetwork(e: ua.chudo.shared.auth.Employee): Boolean = e.seesAllStores

    /**
     * Свій магазин — за кодом 1С; «магазини міста» — склади з тим самим city (без свого), кількість > 0,
     * за спаданням кількості, при рівній — за кодом.
     */
    fun of(barcode: String, item: NetItem, ownCode: String?, stores: Map<String, StoreDoc>, updatedAt: String?): NetAvailability {
        val cityName = ownCode?.let { stores[it]?.city }?.trim()?.takeIf { it.isNotEmpty() }
        val city = if (cityName == null) emptyList() else item.q
            .filter { (code, qty) -> code != ownCode && qty > 0 && stores[code]?.city?.trim().equals(cityName, ignoreCase = true) }
            .map { (code, qty) -> StoreQty(code, stores[code]?.name?.ifBlank { null } ?: "ЧО $code", qty) }
            .sortedWith(compareByDescending<StoreQty> { it.qty }.thenBy { it.code })
        return NetAvailability(barcode, item, ownCode, ownCode?.let { item.q[it] ?: 0.0 }, city, cityName, updatedAt)
    }

    /** Код свого магазину: прив'язка stores.shop_id, інакше shops.code1c. */
    fun ownCode(shopId: String, stores: Map<String, StoreDoc>, code1C: String?): String? =
        stores.entries.firstOrNull { it.value.shopId == shopId && shopId.isNotEmpty() }?.key ?: code1C?.trim()?.ifEmpty { null }

    /**
     * Міста з магазинами, де товар є (свій магазин — завжди, навіть з нулем).
     * Своє місто першим, далі за кількістю; у місті свій магазин зверху, потім за спаданням.
     */
    fun cities(item: NetItem, stores: Map<String, StoreDoc>, ownCode: String?, ownName: String): List<NetCity> {
        val codes = (stores.keys + item.q.filter { (code, qty) -> qty > 0 || code == ownCode }.keys).distinct()
        val rows = codes.map { code ->
            val doc = stores[code]
            NetStoreRow(
                code,
                if (code == ownCode && ownName.isNotBlank()) ownName else doc?.name?.ifBlank { null } ?: "ЧО $code",
                doc?.city?.trim()?.ifEmpty { null } ?: "Інше", item.q[code] ?: 0.0, code == ownCode,
            )
        }.toMutableList()
        if (ownCode != null && rows.none { it.own }) {
            rows += NetStoreRow(ownCode, ownName.ifBlank { "ЧО $ownCode" }, stores[ownCode]?.city?.trim()?.ifEmpty { null } ?: "Інше", 0.0, true)
        }
        return rows.groupBy { it.city.lowercase() }.map { (_, list) ->
            NetCity(
                list.first().city,
                list.sumOf { it.qty },
                list.sortedWith(compareByDescending<NetStoreRow> { it.own }.thenByDescending { it.qty }.thenBy { it.code }),
            )
        }.sortedWith(compareByDescending<NetCity> { c -> c.rows.any { it.own } }.thenByDescending { it.total }.thenBy { it.name })
    }

    private val cityGenitive = mapOf(
        "Київ" to "Києва", "Миколаїв" to "Миколаєва", "Кривий Ріг" to "Кривого Рогу",
        "Рівне" to "Рівного", "Тернопіль" to "Тернополя", "Суми" to "Сум", "Черкаси" to "Черкас",
        "Чернівці" to "Чернівців", "Хмельницький" to "Хмельницького", "Кропивницький" to "Кропивницького",
        "Біла Церква" to "Білої Церкви", "Запоріжжя" to "Запоріжжя",
    )

    /** «Одеса» → «Магазини Одеси»; для невідомих складених назв — «Магазини · Назва». */
    fun shopsOfCity(city: String): String {
        val c = city.trim()
        cityGenitive[c]?.let { return "Магазини $it" }
        if (c.isEmpty() || c.contains(' ')) return if (c.isEmpty()) "Магазини" else "Магазини · $c"
        val g = when {
            c.endsWith("ів") -> c.dropLast(2) + "ова"
            c.endsWith("а") -> c.dropLast(1) + "и"
            c.endsWith("я") -> c.dropLast(1) + "і"
            c.endsWith("о") -> c.dropLast(1) + "а"
            c.last() in "бвгґджзклмнпрстфхцчшщ" -> c + "а"
            else -> return "Магазини · $c"
        }
        return "Магазини $g"
    }

    /**
     * «2026-11-28T07:30:00.123+00:00» → «Залишки з 1С на 28.11, 09:30» у часі України,
     * «… на сьогодні, 09:30», якщо [today] (рррр-мм-дд за Києвом) збігається.
     * Зсув — [offsetMinutes] (Україна: +120 взимку, +180 влітку); невідомий формат — `null`.
     */
    fun stamp(updatedAt: String?, today: String?, offsetMinutes: Int): String? {
        val (local, day, time) = localParts(updatedAt, offsetMinutes) ?: return null
        return if (local == today) "Залишки з 1С на сьогодні, $time" else "Залишки з 1С на $day, $time"
    }

    /**
     * «Залишки оновлено о 09:30», іншого дня — «Залишки оновлено 27.11 о 13:51» (рішення власника 23.12: з часом);
     * не завантажено — «Залишки ще не завантажено».
     */
    fun updatedTitle(updatedAt: String?, today: String?, offsetMinutes: Int): String {
        val (local, day, time) = localParts(updatedAt, offsetMinutes) ?: return "Залишки ще не завантажено"
        return if (local == today) "Залишки оновлено о $time" else "Залишки оновлено $day о $time"
    }

    /**
     * Головна: «Залишки оновлено о 13:51», іншого дня — «Залишки оновлено 27.11 о 13:51»
     * (рішення власника 23.12: час — лише на головній); невідомо — `null`.
     */
    fun homeStamp(updatedAt: String?, today: String?, offsetMinutes: Int): String? {
        localParts(updatedAt, offsetMinutes) ?: return null
        return updatedTitle(updatedAt, today, offsetMinutes)
    }

    /** UTC-час з бази → (рррр-мм-дд, дд.мм, гг:хв) у місцевому часі; невідомий формат — `null`. */
    private fun localParts(updatedAt: String?, offsetMinutes: Int): Triple<String, String, String>? {
        val m = Regex("""^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2})""").find(updatedAt ?: return null) ?: return null
        val (y, mo, d, h, mi) = m.destructured
        // Переводимо UTC у місцевий час з переходом через добу.
        val utcMinutes = h.toInt() * 60 + mi.toInt() + offsetMinutes
        var day = d.toInt(); var month = mo.toInt(); var year = y.toInt()
        val shift = utcMinutes.floorDiv(24 * 60)
        val minutes = utcMinutes - shift * 24 * 60
        if (shift > 0) {
            day++
            if (day > daysIn(year, month)) { day = 1; month++; if (month > 12) { month = 1; year++ } }
        } else if (shift < 0) {
            day--
            if (day < 1) { month--; if (month < 1) { month = 12; year-- }; day = daysIn(year, month) }
        }
        fun two(n: Int) = n.toString().padStart(2, '0')
        val time = "${two(minutes / 60)}:${two(minutes % 60)}"
        val local = "$year-${two(month)}-${two(day)}"
        return Triple(local, "${two(day)}.${two(month)}", time)
    }

    private fun daysIn(year: Int, month: Int) = when (month) {
        2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }
}

// ---------- Рядки PostgREST ----------

@Serializable
data class StockRow(
    val barcode: String,
    val name: String = "",
    val code: String = "",
    val article: String = "",
    val q: Map<String, Double> = emptyMap(),
) {
    fun item() = NetItem(name, code, article, q)
}

@Serializable
data class StoreRow(
    val code: String,
    val name: String = "",
    val city: String = "",
    @SerialName("shop_id") val shopId: String? = null,
) {
    fun doc() = StoreDoc(name, city, shopId?.ifEmpty { null })
}

@Serializable
data class MetaStockRow(@SerialName("updated_at") val updatedAt: String? = null)

@Serializable
data class ShopCodeRow(val id: String, val code1c: String? = null)

/** Місцева дата «рррр-мм-дд» для моменту [epochMs] зі зсувом [offsetMinutes]. */
fun localDate(epochMs: Long, offsetMinutes: Int): String {
    val days = (epochMs + offsetMinutes * 60_000L).floorDiv(86_400_000L)
    // Civil-from-days (Howard Hinnant).
    val z = days + 719_468
    val era = z.floorDiv(146_097L)
    val doe = z - era * 146_097
    val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = doy - (153 * mp + 2) / 5 + 1
    val m = if (mp < 10) mp + 3 else mp - 9
    val y = yoe + era * 400 + if (m <= 2) 1 else 0
    return "$y-${m.toString().padStart(2, '0')}-${d.toString().padStart(2, '0')}"
}

/** Товар у вибраному магазині: штрихкод, дані 1С і кількість саме там. */
data class StoreItem(val barcode: String, val item: NetItem, val qty: Double)

object StockSearch {
    private val CODE = Regex("^[A-Za-z]{3}\\d{6}$")

    /**
     * Той самий товар під іншим записом штрихкоду: UPC-A з 12 цифр сканер і пошук перетворюють на EAN-13
     * з нулем попереду (840148225510 → 0840148225510), а 1С зберігає як є. Спершу — точний, потім — інший запис.
     */
    fun barcodeVariants(bc: String): List<String> = when {
        bc.length == 13 && bc[0] == '0' -> listOf(bc, bc.substring(1))
        bc.length == 12 -> listOf(bc, "0$bc")
        else -> listOf(bc)
    }

    /** «BOC022446» — код 1С (BOC/BUK/DPK/ODR…). */
    fun isCode(q: String) = CODE.matches(q.trim())

    /**
     * Фільтр PostgREST «артикул = [article]»: у звіті 1С артикул буває з назвою фото — «71832, BOC274719.png»,
     * тож шукаємо і точний збіг, і «артикул, …». Лапки — щоб кома в шаблоні не ламала or=(…).
     */
    fun articleFilter(article: String, encode: (String) -> String): String {
        val a = article.trim().replace("\"", "")
        return "or=" + encode("(article.eq.\"$a\",article.like.\"$a,*\")")
    }

    /** Товари довідника, яких ще немає серед знайдених у залишках (за кодом 1С). */
    fun missingFromStock(found: List<NetAvailability>, nomenclature: List<NomenclatureRow>): List<NomenclatureRow> {
        val codes = found.map { it.item.code.trim().uppercase() }.filter(String::isNotEmpty).toSet()
        return nomenclature.filter { it.code.trim().uppercase() !in codes }
    }

    /** «лего  поліція» → «*лего*поліція*» для ilike (слова в тому самому порядку; * і , прибираємо). */
    fun namePattern(q: String): String =
        "*" + q.trim().split(Regex("\\s+")).map { it.replace(Regex("[*,()%]"), "") }.filter(String::isNotEmpty).joinToString("*") + "*"

    /**
     * Магазини, залишки яких можна переглядати: співробітник і адмін магазину — лише свій;
     * адмін мережі й адмін залишків — свій першим, далі своє місто, далі решта за номером ЧО.
     */
    fun visibleStores(stores: Map<String, StoreDoc>, ownCode: String?, seesAll: Boolean): List<Pair<String, StoreDoc>> {
        if (!seesAll) return listOfNotNull(ownCode?.let { c -> c to (stores[c] ?: StoreDoc("ЧО $c", "", null)) })
        val ownCity = ownCode?.let { stores[it]?.city }?.trim()?.lowercase()
        return stores.entries.sortedWith(
            compareByDescending<Map.Entry<String, StoreDoc>> { it.key == ownCode }
                .thenByDescending { ownCity != null && it.value.city.trim().lowercase() == ownCity }
                .thenBy { it.value.city.trim().lowercase() }
                .thenBy { it.key.toIntOrNull() ?: Int.MAX_VALUE }.thenBy { it.key },
        ).map { it.key to it.value }
    }
}

/** Рядок списку «Залишки»: однаково для знімка свого магазину й запиту по іншому магазину. */
data class StoreLine(val barcode: String, val name: String, val article: String, val code: String, val qty: Double) {
    companion object {
        fun of(i: StoreItem) = StoreLine(i.barcode, i.item.name, i.item.article, i.item.code, i.qty)
        fun of(i: OfflineItem) = StoreLine(i.barcode, i.name, i.article, i.code, i.qty)
    }
}

object StockRows {
    /** Скільки рядків малювати за раз — щоб список у браузері не гальмував. */
    const val PAGE = 300

    /** Свій магазин: лише товари з кількістю > 0, найбільші залишки першими, далі за назвою. */
    fun own(rows: List<OfflineItem>): List<StoreLine> = sorted(rows.map(StoreLine::of))

    /** Лише товари з кількістю > 0, найбільші залишки першими, далі за назвою. */
    fun sorted(lines: List<StoreLine>): List<StoreLine> =
        lines.filter { it.qty > 0 }.sortedWith(compareByDescending<StoreLine> { it.qty }.thenBy { it.name.lowercase() })

    /**
     * Усі товари магазину сторінками за штрихкодом: [fetch] (після штрихкоду) повертає до [pageSize] рядків;
     * коротша сторінка — кінець. [onProgress] — скільки вже завантажено.
     */
    suspend fun allPages(pageSize: Int, fetch: suspend (after: String) -> List<OfflineItem>, onProgress: (Int) -> Unit = {}): List<StoreLine> {
        val rows = mutableListOf<OfflineItem>()
        var after = ""
        while (true) {
            val page = fetch(after)
            rows += page
            onProgress(rows.size)
            if (page.size < pageSize || page.last().barcode == after) break
            after = page.last().barcode
        }
        return own(rows.distinctBy { it.barcode })
    }

    /**
     * Пошук у списку: точний штрихкод, код 1С або артикул (без назви фото) — першими;
     * далі назва, що містить усі слова запиту.
     */
    fun filter(lines: List<StoreLine>, query: String): List<StoreLine> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return lines
        val words = q.split(Regex("\\s+"))
        val exact = lines.filter { it.barcode == q || it.code.lowercase() == q || cleanArticle(it.article).lowercase() == q }
        val byName = lines.filter { l -> l !in exact && words.all { w -> l.name.lowercase().contains(w) || cleanArticle(l.article).lowercase().contains(w) } }
        return exact + byName
    }
}

/** Ключ артикула для зіставлення сайту з 1С: лише літери й цифри, нижній регістр. */
fun stockArticleKey(article: String?): String = article.orEmpty().filter(Char::isLetterOrDigit).lowercase()

/**
 * Залишок свого магазину ([code] — «ЧО NN») за артикулом для списку результатів.
 * Кілька штрихкодів одного артикула (кольори, розміри) — сумуємо; товари без артикула пропускаємо.
 */
fun ownByArticle(items: List<NetItem>, code: String): Map<String, Double> =
    items.filter { stockArticleKey(it.article).isNotEmpty() }
        .groupBy { stockArticleKey(it.article) }
        .mapValues { (_, same) -> same.sumOf { it.q[code] ?: 0.0 } }

/**
 * Товари, яких немає в залишках за артикулом, але є в довіднику 1С ([known]: артикул → штрихкоди). У звіті 1С артикул
 * буває порожнім, тож спершу дивимось залишок за штрихкодом ([byBarcode]); немає й там — у магазині 0.
 */
fun ownOfKnown(known: List<Pair<String, List<String>>>, byBarcode: Map<String, Double>): Map<String, Double> =
    known.filter { stockArticleKey(it.first).isNotEmpty() }.groupBy { stockArticleKey(it.first) }
        .mapValues { (_, same) -> same.flatMap { it.second }.flatMap(StockSearch::barcodeVariants).distinct().sumOf { byBarcode[it] ?: 0.0 } }

/** Наявність у своєму магазині на [TTL_MS]: повернулись у список — без нового запиту до бази. */
class ShopStockCache {
    private var code = ""
    private val byKey = HashMap<String, Pair<Long, Double?>>()

    /** Ключі, про які треба питати; відомі свіжі — в [known]. */
    fun missing(code: String, keys: Collection<String>, now: Long): Set<String> {
        if (code != this.code) { byKey.clear(); this.code = code }
        return keys.filterTo(LinkedHashSet()) { k -> byKey[k]?.let { now - it.first in 0 until TTL_MS } != true }
    }

    /** [found] — відповідь на [asked]; чого в ній немає, 1С не знає — теж пам'ятаємо. */
    fun put(code: String, asked: Collection<String>, found: Map<String, Double>, now: Long) {
        if (code == this.code) asked.forEach { byKey[it] = now to found[it] }
    }

    fun known(code: String, keys: Collection<String>): Map<String, Double> =
        if (code != this.code) emptyMap() else keys.mapNotNull { k -> byKey[k]?.second?.let { k to it } }.toMap()

    companion object {
        const val TTL_MS = 5 * 60_000L
        /** Артикулів в одному запиті: довша адреса чи понад 500 рядків відповіді — і частина товарів лишалась без позначки. */
        const val CHUNK = 80
        const val PARALLEL = 3
    }
}

/** Позначка в списку: чи є товар у своєму магазині; кількість — лише кому її видно. */
fun shopMarkText(qty: Double, counts: Boolean, format: (Double) -> String): String = when {
    qty <= 0 -> "Немає в магазині"
    counts -> "У магазині: ${format(qty)} шт"
    else -> "Є в магазині"
}

/** Останнє завантаження залишків мережі: коли, хто, скільки товарів і магазинів. */
@Serializable
data class StockInfo(
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("updated_by") val updatedBy: String? = null,
    val items: Int = 0,
    val stores: Int = 0,
)

/** «21 944» — тисячі через нерозривний пробіл, як на Android. */
fun groupThousands(n: Int): String = n.toString().reversed().chunked(3).joinToString(" ").reversed()

/** Рядок `public.store_prices`: ціна магазину (роздрібна 1С). */
@Serializable
data class StorePriceRow(val price: Double, val code: String = "")

/** Ціни магазину пачкою: список «Залишків» питає видимі товари одним запитом, а не по запиту на рядок. */
object StorePrices {
    /** Скільки кодів в одному запиті (довжина адреси). */
    const val BATCH = 100

    fun key(code: String): String = code.trim().uppercase()

    /** Коди без порожніх і повторів, яких ще немає серед [known]. */
    fun missing(codes: Collection<String>, known: Map<String, Double?>): List<String> =
        codes.map(::key).filter { it.isNotEmpty() && it !in known }.distinct()

    /** Запит `store_prices` (або `online_prices`) для [codes] (уже через [key]). */
    fun path(codes: List<String>, table: String = "store_prices", encode: (String) -> String): String =
        "$table?select=code,price&code=in.(" + encode(codes.joinToString(",") { "\"" + it.replace("\"", "\\\"") + "\"" }) + ")"

    /** Відповідь → ціна для кожного запитаного коду; кого немає у відповіді — `null` (ціни немає, більше не питаємо). */
    fun merge(asked: List<String>, rows: List<StorePriceRow>): Map<String, Double?> {
        val found = rows.associate { key(it.code) to it.price }
        return asked.associateWith { found[it] }
    }
}

// ---------- Довідник номенклатури 1С (усі товари, зокрема без залишку) ----------

/** Рядок `public.nomenclature`: код 1С, артикул, назви, чи є на сайті й штрихкоди (поки 1С їх не віддає — порожньо). */
@Serializable
data class NomenclatureRow(
    val code: String,
    val article: String = "",
    val name: String = "",
    @SerialName("name_uk") val nameUk: String = "",
    @SerialName("on_site") val onSite: Boolean = false,
    val barcodes: List<String> = emptyList(),
) {
    val title: String get() = nameUk.ifBlank { name }.ifBlank { code }
}

object NomenclatureSearch {
    private const val SELECT = "nomenclature?select=code,article,name,name_uk,on_site,barcodes"

    /**
     * Запит до довідника, коли в залишках мережі товару немає: код 1С — точно; цифри від 8 — серед штрихкодів;
     * інше — точний артикул. Назву не шукаємо: її шукає сайт. `null` — запит порожній.
     */
    fun path(q: String, encode: (String) -> String): String? {
        val t = q.trim()
        return when {
            t.isEmpty() -> null
            StockSearch.isCode(t) -> "$SELECT&code=eq.${encode(t.uppercase())}&limit=5"
            t.length >= 8 && t.all(Char::isDigit) -> "$SELECT&barcodes=cs.${encode("{$t}")}&limit=10"
            else -> "$SELECT&${StockSearch.articleFilter(t, encode)}&order=code&limit=10"
        }
    }

    /** Що шукати на сайті для товару з довідника: артикул, інакше назва. */
    fun siteQuery(r: NomenclatureRow): String = cleanArticle(r.article).ifBlank { r.title }

    /** «Арт. 39217» під назвою; код 1С — лише на цінниках. Без артикула — порожньо. */
    fun ids(r: NomenclatureRow): String = cleanArticle(r.article).ifBlank { null }?.let { "Арт. $it" }.orEmpty()
}

/** Товари магазину в пам'яті на [TTL_MS]: залишки з 1С оновлюються раз на день, частіше качати немає сенсу. */
class StoreLinesCache {
    private val byCode = mutableMapOf<String, Pair<Long, List<StoreLine>>>()

    fun fresh(code: String, now: Long): List<StoreLine>? =
        byCode[code]?.takeIf { (at, _) -> now - at in 0 until TTL_MS }?.second

    fun put(code: String, lines: List<StoreLine>, now: Long) {
        byCode[code] = now to lines
    }

    companion object {
        const val TTL_MS = 15 * 60_000L
    }
}

/** Підпис під залишками на сканері й у картці — без дати й часу (рішення власника 04.12). */
const val STOCK_UPDATED = "Залишки оновлено"
