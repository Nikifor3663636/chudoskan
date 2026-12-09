package ua.chudo.scanner.data

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.util.Date
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Склад мережі в копії («ЧО NN» → назва, місто, магазин застосунку). */
@Serializable
internal data class CopyStore(val name: String, val city: String, val shopId: String? = null)

/** Залишки всієї мережі на телефоні: дата звіту 1С, склади, код свого магазину для кожного магазину застосунку, рядки. */
@Serializable
internal data class NetworkStockFile(
    val updatedAt: Long?,
    val savedAt: Long,
    val stores: Map<String, CopyStore>,
    val ownCodes: Map<String, String> = emptyMap(),
    val rows: List<SbStockRow>,
    /** Ціни магазину {BOC… → ціна} і коли їх завантажив адмін. */
    val prices: Map<String, Double> = emptyMap(),
    val pricesAt: Long? = null,
    /** Ціни інтернет-магазину з 1С {BOC… → ціна} і коли їх завантажили (для товарів, яких немає на сайті, і без інтернету). */
    val online: Map<String, Double> = emptyMap(),
    val onlineAt: Long? = null,
)

/** Пошук у копії: за штрихкодом, кодом 1С і артикулом — як запити до stock. */
internal class NetworkStockIndex(val file: NetworkStockFile) {
    private val byBarcode = file.rows.associateBy { it.barcode }
    private val byCode = file.rows.groupBy { it.code.trim().uppercase() }
    private val byArticle = file.rows.groupBy { it.article.trim() }

    val stores: Map<String, StoreDoc> = file.stores.mapValues { (_, s) -> StoreDoc(s.name, s.city, s.shopId) }
    val updatedAt: Date? = file.updatedAt?.let(::Date)

    fun barcode(bc: String): SbStockRow? = byBarcode[bc]
    fun field(field: String, value: String): List<SbStockRow> = when (field) {
        "code" -> byCode[value.trim().uppercase()].orEmpty()
        "article" -> byArticle[value.trim()].orEmpty()
        else -> emptyList()
    }.take(10)
    fun price(code: String): Double? = file.prices[code.trim().uppercase()]
    fun onlinePrice(code: String): Double? = file.online[code.trim().uppercase()]
    fun articles(articles: List<String>): List<SbStockRow> = articles.flatMap { byArticle[it.trim()].orEmpty() }
}

/**
 * Залишки всієї мережі зі звіту 1С на телефоні (~21 тис. рядків, ~1 МБ у стиснутому вигляді): без інтернету
 * картка товару показує свій магазин і магазини міста, пошук за кодом 1С і артикулом теж працює.
 * Оновлюється, коли адмін завантажив новий звіт або копія старша за 12 год.
 */
class NetworkStockCopy(context: Context) {
    private val target = AtomicFile(File(context.applicationContext.filesDir, "network-stock.json.gz"))
    private val lock = Mutex()
    @Volatile private var index: NetworkStockIndex? = null

    internal suspend fun index(): NetworkStockIndex? = index ?: lock.withLock {
        index ?: withContext(Dispatchers.IO) {
            runCatching {
                GZIPInputStream(target.openRead()).use { Supabase.json.decodeFromString<NetworkStockFile>(it.readBytes().decodeToString()) }
            }.getOrNull()?.let(::NetworkStockIndex)
        }.also { index = it }
    }

    /** Коли збережено (0 — ще ні) і скільки рядків — для налаштувань. */
    internal suspend fun status(): Pair<Long, Int> = index()?.file?.let { it.savedAt to it.rows.size } ?: (0L to 0)

    /**
     * Свіжа копія, якщо адмін завантажив новий звіт 1С або копія старша за 12 год. Помилка — лишається стара.
     * [ownCode] — код «ЧО NN» магазину співробітника (без мережі за ним рахуємо «свій магазин»).
     */
    internal suspend fun syncIfDue(shopId: String, lookup: NetworkStockLookup, now: Long = System.currentTimeMillis()): Boolean {
        if (!Backend.isSupabase) return false
        return try {
            val info = SupabaseStock.info()?.updatedAt?.time
            val pricesAt = runCatching { SupabaseStock.storePricesUpdatedAt() }.getOrNull()
            val onlineAt = runCatching { SupabaseStock.onlinePricesUpdatedAt() }.getOrNull()
            val saved = index()?.file
            if (saved != null && saved.updatedAt == info && saved.pricesAt == pricesAt && saved.onlineAt == onlineAt && now - saved.savedAt < REFRESH_MS && shopId in saved.ownCodes) {
                // Адмін сховав ціну магазину — прибираємо її і з копії.
                saved.withoutHiddenPrices(StorePriceAccess.visible)?.let { write(it); return true }
                return false
            }
            download(shopId, lookup, info, pricesAt, onlineAt, now)
            true
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun download(shopId: String, lookup: NetworkStockLookup, updatedAt: Long?, pricesAt: Long?, onlineAt: Long?, now: Long) {
        val rows = ArrayList<SbStockRow>(24_000)
        while (true) {
            val page = SupabaseStock.catalogPage(rows.size, PAGE)
            rows += page
            if (page.size < PAGE) break
        }
        check(rows.isNotEmpty()) { "Залишки мережі порожні — копію не змінюємо." }
        val stores = lookup.stores().mapValues { (_, s) -> CopyStore(s.name, s.city, s.shopId) }
        val own = lookup.storeCode(shopId)
        val ownCodes = (index()?.file?.ownCodes.orEmpty() + listOfNotNull(own?.let { shopId to it })).toMap()
        // Ціни не прочитались — лишаються ті, що вже були в копії.
        val old = index()?.file
        val prices = if (pricesAt == null) null else runCatching { SupabaseStock.storePricesAll() }.getOrNull()
        val online = if (onlineAt == null) null else runCatching { SupabaseStock.onlinePricesAll() }.getOrNull()
        val file = NetworkStockFile(
            updatedAt, now, stores, ownCodes, rows,
            prices ?: old?.prices.orEmpty(), if (prices != null) pricesAt else old?.pricesAt,
            online ?: old?.online.orEmpty(), if (online != null) onlineAt else old?.onlineAt,
        ).let { it.withoutHiddenPrices(StorePriceAccess.visible) ?: it }
        write(file)
    }

    private suspend fun write(file: NetworkStockFile) {
        withContext(Dispatchers.IO) {
            val out = target.startWrite()
            try {
                GZIPOutputStream(out).let { gz ->
                    gz.write(Supabase.json.encodeToString(NetworkStockFile.serializer(), file).encodeToByteArray())
                    gz.finish()
                }
                target.finishWrite(out)
            } catch (e: Exception) {
                target.failWrite(out)
                throw e
            }
        }
        lock.withLock { index = NetworkStockIndex(file) }
    }

    private companion object {
        const val PAGE = 1000
        const val REFRESH_MS = 12L * 60 * 60 * 1000
    }
}
