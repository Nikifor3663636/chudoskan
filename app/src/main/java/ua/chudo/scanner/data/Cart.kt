package ua.chudo.scanner.data

import uniffi.chudo_core.ProductDetails
import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.roundToLong

/**
 * Рядок кошика. Гроші — у копійках (Long), щоб сума збігалася до копійки; так само їх потім віддамо в чек (ПРРО).
 * Ціна — лише магазину (як на касі й на цінниках); назва — із сайту; код 1С, артикул і залишок — із залишків мережі.
 */
data class CartLine(
    val barcode: String,
    val name: String,
    val article: String = "",
    val code1C: String = "",
    val image: String? = null,
    val urlKey: String? = null,
    /** Ціна магазину (1С); `null` — ціни магазину немає, рядок без ціни. */
    val priceKop: Long? = null,
    /** Звичайна ціна, якщо вона більша за [priceKop]. У кошику ціна магазину без закресленої. */
    val regularKop: Long? = null,
    val qty: Int = 1,
    /** Скільки в 1С у своєму магазині; `null` — невідомо. */
    val inShop: Double? = null,
    /** Ще шукаємо товар на сайті й у залишках. */
    val loading: Boolean = false,
    /** Не вдалося знайти (немає інтернету тощо) — можна повторити. */
    val failed: Boolean = false,
    /** Справжній штрихкод з довідника номенклатури 1С — для товару, доданого з сайту без штрихкоду. */
    val ean: String = "",
)

object Cart {
    const val MAX_QTY = 999

    fun kop(uah: Double?): Long? = uah?.takeIf { it.isFinite() && it > 0 }?.let { (it * 100).roundToLong() }

    /**
     * Ціна рядка — як проб'є каса: лише магазину (роздрібна 1С, без «старої» ціни).
     * Немає ціни магазину — рядок без ціни. Повертає ціну й звичайну ціну, обидві в копійках.
     */
    fun prices(store: Double?): Pair<Long?, Long?> = kop(store) to null

    fun lineSum(l: CartLine): Long? = l.priceKop?.let { it * l.qty }

    /** Сума лише рядків із ціною; рядки без ціни показуємо окремо ([unpriced]). */
    fun total(lines: List<CartLine>): Long = lines.sumOf { lineSum(it) ?: 0L }

    fun units(lines: List<CartLine>): Int = lines.sumOf { it.qty }

    fun unpriced(lines: List<CartLine>): Int = lines.count { !it.loading && it.priceKop == null }

    /** Економія покупця на акціях. */
    fun savings(lines: List<CartLine>): Long = lines.sumOf { l ->
        val r = l.regularKop; val p = l.priceKop
        if (r != null && p != null && r > p) (r - p) * l.qty else 0L
    }

    /** Ще раз той самий штрихкод — +1 до кількості; новий — нагору списку й «шукаємо». */
    fun add(lines: List<CartLine>, barcode: String): Pair<List<CartLine>, Boolean> {
        val i = lines.indexOfFirst { it.barcode == barcode }
        if (i >= 0) return lines.toMutableList().also { it[i] = it[i].copy(qty = (it[i].qty + 1).coerceAtMost(MAX_QTY)) } to false
        return (listOf(CartLine(barcode, name = barcode, loading = true)) + lines) to true
    }

    /** Ключ рядка для товару без штрихкоду (відкрили з пошуку чи каталогу): «site:<url_key>». */
    const val SITE = "site:"

    fun isSiteKey(key: String): Boolean = key.startsWith(SITE)

    /**
     * Внутрішній EAN-13 (29…) з артикулу — ядро на Rust, однаковий на Android і в браузері.
     * Ядро недоступне (JVM-тести) — null, і касир бачить артикул.
     */
    var internalCode: (String) -> String? = { article -> runCatching { uniffi.chudo_core.internalEan13(article) }.getOrNull() }

    /**
     * Код для каси: штрихкод; товар з сайту без штрихкоду — внутрішній EAN-13 з артикулу (каса його ще не знає:
     * касир пробиває такий товар за артикулом), без артикулу — код 1С.
     */
    fun cashierCode(l: CartLine): String =
        if (isSiteKey(l.barcode) && l.ean.isNotBlank()) l.ean
        else if (isSiteKey(l.barcode)) l.article.takeIf(String::isNotBlank)?.let(internalCode) ?: l.article.ifBlank { l.code1C } else l.barcode

    /** Товар з сайту з внутрішнім кодом: касі показуємо ще й артикул. */
    fun needsArticle(l: CartLine): Boolean = isSiteKey(l.barcode) && l.ean.isBlank() && l.article.isNotBlank()

    /**
     * Штрихкод для каси з довідника номенклатури: перший правильний EAN-13. Кілька товарів з тим самим артикулом
     * (кольори, розміри) і без коду 1С — не вгадуємо, `null`.
     */
    fun eanFrom(rows: List<Pair<String, List<String>>>, code1C: String): String? {
        val row = rows.firstOrNull { code1C.isNotBlank() && it.first.equals(code1C, ignoreCase = true) }
            ?: rows.singleOrNull() ?: return null
        return row.second.firstNotNullOfOrNull { ua.chudo.scanner.print.Ean13.normalize(it) }
    }

    /** Товар, про який уже все відомо (з картки): той самий ключ — +1, новий — нагору готовим рядком. */
    fun addKnown(lines: List<CartLine>, line: CartLine): List<CartLine> {
        val i = lines.indexOfFirst { it.barcode == line.barcode }
        if (i >= 0) return lines.toMutableList().also { it[i] = it[i].copy(qty = (it[i].qty + 1).coerceAtMost(MAX_QTY)) }
        return listOf(line.copy(qty = 1, loading = false, failed = false)) + lines
    }

    /** 0 і менше — прибрати рядок. */
    fun setQty(lines: List<CartLine>, barcode: String, qty: Int): List<CartLine> =
        if (qty <= 0) lines.filter { it.barcode != barcode }
        else lines.map { if (it.barcode == barcode) it.copy(qty = qty.coerceAtMost(MAX_QTY)) else it }

    /** Кількість більша, ніж за 1С є в магазині. */
    fun overStock(l: CartLine): Boolean = l.inShop != null && l.qty > l.inShop

    private val MONEY = DecimalFormat("#,##0.00", DecimalFormatSymbols(Locale.forLanguageTag("uk")).apply {
        groupingSeparator = ' '; decimalSeparator = ','
    })

    /** 123450 → «1 234,50 ₴», 64900 → «649 ₴»: копійки лише коли вони є. */
    fun money(kop: Long): String {
        val text = MONEY.format(kop / 100.0)
        return (if (kop % 100L == 0L) text.removeSuffix(",00") else text) + " ₴"
    }
}

/**
 * Кошик продавця: один на телефон, переживає закриття застосунку (SharedPreferences).
 * Товар шукаємо у фоні — продавець тим часом сканує далі.
 */
class CartRepository(
    context: Context,
    private val repo: ChudoRepository,
    private val net: NetworkStockLookup,
    /** Стрічка дій для адмінки; null — у тестах. */
    private val trail: ActionTrail? = null,
) {
    private val sp = context.getSharedPreferences("cart", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _lines = MutableStateFlow(read())
    val lines: StateFlow<List<CartLine>> = _lines.asStateFlow()

    /** Останній відсканований (для підказки в сканері). */
    private val _last = MutableStateFlow<String?>(null)
    val last: StateFlow<String?> = _last.asStateFlow()

    /** Штрихкод (ключ рядка) останнього доданого — картка з −/+ і «Скасувати» на сканері. */
    private val _lastBarcode = MutableStateFlow<String?>(null)
    val lastBarcode: StateFlow<String?> = _lastBarcode.asStateFlow()

    /** «Історія» кошика (по днях): усе, що додавали, — і після «Очистити». */
    private val _history = MutableStateFlow(readHistory())
    val history: StateFlow<List<CartHistoryItem>> = _history.asStateFlow()

    private var shopId: String = ""

    /** Рядки, які шукали, коли застосунок закрили, — шукаємо знову. */
    fun attach(shopId: String) {
        this.shopId = shopId
        _lines.value.filter { it.loading }.forEach { resolve(it.barcode) }
    }

    fun add(raw: String) {
        val bc = raw.trim().ifEmpty { return }
        var isNew = false
        _lines.update { cur -> Cart.add(cur, bc).also { isNew = it.second }.first }
        save()
        _lastBarcode.value = bc
        // Новий — в «Історію» після пошуку (resolve); уже був у кошику (+1) — одразу.
        if (isNew) resolve(bc) else { _lines.value.firstOrNull { it.barcode == bc }?.let(::remember); describeLast(bc) }
        trail?.add("cart_add", "code" to bc)
    }

    /**
     * «У кошик» з картки товару: назва й фото вже є. Ціну ставимо лише магазину, коли вона знайдеться.
     * Без штрихкоду рядок отримує ключ «site:<url_key>» — касир побачить артикул.
     */
    fun addProduct(p: ProductDetails, barcode: String?, av: NetAvailability?) {
        val key = barcode?.takeIf(String::isNotBlank) ?: (Cart.SITE + p.urlKey)
        val line = CartLine(
            barcode = key, name = p.name, article = p.article.orEmpty(), code1C = av?.item?.code.orEmpty(),
            image = p.images.firstOrNull(), urlKey = p.urlKey, priceKop = null, regularKop = null,
            inShop = av?.own,
        )
        _lines.update { cur ->
            Cart.addKnown(cur, line).map { if (it.barcode == key) it.copy(priceKop = null, regularKop = null) else it }
        }
        save()
        remember(line)
        describeLast(key)
        if (Cart.isSiteKey(key)) findEan(key, line.code1C, line.article)
        applyStorePrice(key, line.code1C)
        trail?.add("cart_add", "code" to line.ean.ifBlank { barcode ?: p.urlKey }, "name" to p.name)
    }

    /** Ціна магазину — єдина ціна рядка. Немає її — рядок лишається без ціни. */
    private fun applyStorePrice(key: String, code1C: String) {
        scope.launch {
            val kop = if (code1C.isBlank()) null else Cart.kop(storePrice(code1C))
            if (kop == null) return@launch
            _lines.update { cur -> cur.map { if (it.barcode == key) it.copy(priceKop = kop, regularKop = null) else it } }
            save()
            _lines.value.firstOrNull { it.barcode == key }?.let(::remember)
        }
    }

    private suspend fun storePrice(code1C: String): Double? = try {
        code1C.trim().ifEmpty { null }?.let { net.storePrice(it) }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Товар з сайту без штрихкоду: справжній штрихкод — з довідника номенклатури 1С (за кодом 1С, інакше артикулом). */
    private fun findEan(key: String, code1C: String, article: String) {
        val query = code1C.ifBlank { cleanArticle(article) }.ifBlank { return }
        scope.launch {
            val rows = runCatching { net.nomenclature(query) }.getOrNull().orEmpty()
            val ean = Cart.eanFrom(rows.map { it.code to it.barcodes }, code1C) ?: return@launch
            val code = rows.firstOrNull { it.barcodes.contains(ean) }?.code.orEmpty()
            _lines.update { cur -> cur.map { if (it.barcode == key) it.copy(ean = ean, code1C = it.code1C.ifBlank { code }) else it } }
            save()
        }
    }

    fun setQty(barcode: String, qty: Int) {
        val name = _lines.value.firstOrNull { it.barcode == barcode }?.name
        _lines.update { Cart.setQty(it, barcode, qty) }
        save()
        trail?.add(if (qty <= 0) "cart_remove" else "cart_add", "code" to barcode, "name" to name, "qty" to qty)
    }

    fun remove(barcode: String) = setQty(barcode, 0)

    fun clear() {
        val count = _lines.value.size
        _lines.value = emptyList(); _last.value = null; _lastBarcode.value = null; save()
        if (count > 0) trail?.add("cart_clear", "count" to count)
    }

    /** Касир відкрив пересланий кошик: його товари замінюють поточний кошик. */
    fun load(lines: List<CartLine>) {
        _lines.value = lines.map { it.copy(loading = false, failed = false) }
        _last.value = null; _lastBarcode.value = null
        save()
        trail?.add("cart_handoff_open", "count" to lines.size)
    }

    /** Повернути товар з «Історії» в кошик (+1, якщо вже є). */
    fun addFromHistory(line: CartLine) {
        val ready = line.copy(priceKop = null, regularKop = null)
        _lines.update { cur ->
            Cart.addKnown(cur, ready).map { if (it.barcode == line.barcode) it.copy(priceKop = null, regularKop = null) else it }
        }
        save()
        remember(ready)
        _lastBarcode.value = line.barcode
        applyStorePrice(line.barcode, line.code1C)
        trail?.add("cart_add", "code" to line.barcode, "name" to line.name, "from" to "history")
    }

    private fun remember(line: CartLine) {
        _history.update { CartHistory.record(it, line, System.currentTimeMillis()) }
        val arr = JSONArray()
        for (h in _history.value) arr.put(lineJson(h.line).put("at", h.at))
        sp.edit { putString(HISTORY, arr.toString()) }
    }

    private fun readHistory(): List<CartHistoryItem> = runCatching {
        val arr = JSONArray(sp.getString(HISTORY, "[]"))
        List(arr.length()) { i -> arr.getJSONObject(i).let { CartHistoryItem(lineFrom(it), it.optLong("at")) } }
    }.getOrDefault(emptyList())

    fun retry(barcode: String) {
        _lines.update { cur -> cur.map { if (it.barcode == barcode) it.copy(loading = true, failed = false) else it } }
        resolve(barcode)
    }

    private fun describeLast(bc: String) {
        _lines.value.firstOrNull { it.barcode == bc }?.let { l ->
            _last.value = (if (l.loading) bc else l.name) + if (l.qty > 1) " · ${l.qty} шт" else ""
        }
    }

    private fun resolve(bc: String) {
        _last.value = "Шукаю $bc…"
        scope.launch {
            // Залишки мережі — одне читання; сайт — ціна, назва, фото (як для цінника).
            val av = runCatching { net.byBarcode(shopId, bc) }.getOrNull()
            var siteFailed = false
            val site = try {
                (repo.lookup(bc, av) as? LookupResult.Single)?.let { repo.details(it.urlKey) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                siteFailed = true; null
            }
            val store = av?.item?.code?.let { storePrice(it) }
            _lines.update { cur ->
                cur.map { l ->
                    if (l.barcode != bc) l else {
                        val (price, regular) = Cart.prices(store)
                        l.copy(
                            name = site?.name ?: av?.item?.name?.ifBlank { null } ?: "Невідомий товар $bc",
                            article = site?.article ?: av?.item?.article.orEmpty(),
                            code1C = av?.item?.code.orEmpty(),
                            image = site?.images?.firstOrNull(),
                            urlKey = site?.urlKey,
                            priceKop = price, regularKop = regular,
                            inShop = av?.own,
                            loading = false,
                            // Ні сайт, ні залишки не відповіли — швидше за все, немає інтернету.
                            failed = site == null && av == null && siteFailed,
                        )
                    }
                }
            }
            save()
            _lines.value.firstOrNull { it.barcode == bc }?.let(::remember)
            describeLast(bc)
        }
    }

    private fun lineJson(l: CartLine) = JSONObject().apply {
        put("bc", l.barcode); put("n", l.name); put("a", l.article); put("c", l.code1C)
        put("img", l.image ?: ""); put("u", l.urlKey ?: "")
        l.priceKop?.let { put("p", it) }; l.regularKop?.let { put("r", it) }
        put("q", l.qty); l.inShop?.let { put("s", it) }
        put("ld", l.loading); put("f", l.failed); put("e", l.ean)
    }

    private fun lineFrom(o: JSONObject) = CartLine(
        barcode = o.getString("bc"), name = o.optString("n"), article = o.optString("a"), code1C = o.optString("c"),
        image = o.optString("img").ifEmpty { null }, urlKey = o.optString("u").ifEmpty { null },
        priceKop = if (o.has("p")) o.getLong("p") else null, regularKop = if (o.has("r")) o.getLong("r") else null,
        qty = o.optInt("q", 1).coerceIn(1, Cart.MAX_QTY), inShop = if (o.has("s")) o.getDouble("s") else null,
        loading = o.optBoolean("ld"), failed = o.optBoolean("f"), ean = o.optString("e"),
    )

    private fun save() {
        val arr = JSONArray()
        for (l in _lines.value) arr.put(lineJson(l))
        sp.edit { putString(KEY, arr.toString()) }
    }

    private fun read(): List<CartLine> = runCatching {
        val arr = JSONArray(sp.getString(KEY, "[]"))
        List(arr.length()) { i -> lineFrom(arr.getJSONObject(i)) }
    }.getOrDefault(emptyList())

    private companion object { const val KEY = "lines"; const val HISTORY = "history" }
}
