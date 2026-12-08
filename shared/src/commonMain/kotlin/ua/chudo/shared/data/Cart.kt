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
import kotlinx.serialization.json.Json
import ua.chudo.shared.KeyValueStore
import ua.chudo.shared.core.ProductDetails
import kotlin.math.roundToLong

/**
 * Рядок кошика. Гроші — у копійках (Long), щоб сума збігалася до копійки.
 * Ціна — магазину (як на касі й на цінниках), без неї — із сайту; назва — із сайту; код 1С, артикул і залишок — із залишків мережі.
 */
@Serializable
data class CartLine(
    val barcode: String,
    val name: String,
    val article: String = "",
    val code1C: String = "",
    val image: String? = null,
    val urlKey: String? = null,
    /** Ціна магазину (1С), а без неї — з сайту з урахуванням акції; `null` — ціни немає. */
    val priceKop: Long? = null,
    /** Звичайна ціна (без акції), якщо вона більша за [priceKop]. */
    val regularKop: Long? = null,
    val qty: Int = 1,
    /** Скільки в 1С у своєму магазині; `null` — невідомо. */
    val inShop: Double? = null,
    val loading: Boolean = false,
    val failed: Boolean = false,
    /** Справжній штрихкод з довідника номенклатури 1С — для товару, доданого з сайту без штрихкоду. */
    val ean: String = "",
)

object Cart {
    const val MAX_QTY = 999

    /** Ключ рядка для товару без штрихкоду (відкрили з пошуку чи каталогу): «site:<url_key>». */
    const val SITE = "site:"

    fun kop(uah: Double?): Long? = uah?.takeIf { it.isFinite() && it > 0 }?.let { (it * 100).roundToLong() }

    /**
     * Ціна рядка — як проб'є каса: магазину (роздрібна 1С, без «старої» ціни); немає — з сайту з акцією.
     * Повертає ціну й звичайну ціну (для закресленої), обидві в копійках.
     */
    fun prices(store: Double?, siteFinal: Double?, siteRegular: Double?): Pair<Long?, Long?> {
        kop(store)?.let { return it to null }
        val p = kop(siteFinal)
        return p to kop(siteRegular)?.takeIf { p != null && it > p }
    }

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

    fun isSiteKey(key: String): Boolean = key.startsWith(SITE)

    /**
     * Внутрішній EAN-13 (29…) з артикулу — ядро на Rust, однаковий на Android і в браузері.
     * Ядро недоступне (JVM-тести) — null, і касир бачить артикул.
     */
    var internalCode: (String) -> String? = { article -> runCatching { ua.chudo.shared.core.Core.internalEan13(article) }.getOrNull() }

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
        return row.second.firstNotNullOfOrNull { ua.chudo.shared.print.Ean13.normalize(it) }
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

    /** 123450 → «1 234,50 грн», 64900 → «649 грн»: копійки лише коли вони є. */
    fun money(kop: Long): String {
        val neg = kop < 0
        val abs = if (neg) -kop else kop
        val whole = (abs / 100).toString().reversed().chunked(3).joinToString(" ").reversed()
        val cents = abs % 100
        return (if (neg) "−" else "") + whole + (if (cents == 0L) "" else "," + cents.toString().padStart(2, '0')) + " грн"
    }

    /** Сума для термінала: усі рядки знайдені й з ціною, без переповнення; інакше `null`. */
    fun terminalAmount(lines: List<CartLine>): Long? {
        if (lines.isEmpty() || lines.any { it.loading || it.failed || it.priceKop == null || it.priceKop < 0 || it.qty <= 0 }) return null
        var sum = 0L
        for (l in lines) {
            val p = l.priceKop!!
            if (p > 0 && l.qty > (Long.MAX_VALUE - sum) / p) return null
            sum += p * l.qty
        }
        return sum.takeIf { it > 0 }
    }
}

/**
 * Кошик продавця: один на пристрій, переживає закриття сторінки (localStorage).
 * Товар шукаємо у фоні — продавець тим часом сканує далі.
 */
class CartRepository(
    private val kv: KeyValueStore,
    private val repo: ChudoRepository,
    private val stock: NetworkStock,
    /** Стрічка дій для адмінки; null — у тестах. */
    private val trail: ActionTrail? = null,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _lines = MutableStateFlow(read())
    val lines: StateFlow<List<CartLine>> = _lines.asStateFlow()
    private var shopId: String = ""

    /** Рядки, які шукали, коли сторінку закрили, — шукаємо знову. */
    fun attach(shopId: String) {
        this.shopId = shopId
        _lines.value.filter { it.loading }.forEach { resolve(it.barcode) }
    }

    fun add(raw: String) {
        val bc = raw.trim().ifEmpty { return }
        var isNew = false
        _lines.update { cur -> Cart.add(cur, bc).also { isNew = it.second }.first }
        save()
        if (isNew) resolve(bc)
        trail?.add("cart_add", "code" to bc)
    }

    /** «У кошик» з картки: назва, ціна й фото вже є. Без штрихкоду ключ — «site:<url_key>». */
    fun addProduct(p: ProductDetails, barcode: String?, av: NetAvailability?) {
        val key = barcode?.takeIf(String::isNotBlank) ?: (Cart.SITE + p.urlKey)
        val price = Cart.kop(p.price?.finalPrice)
        val line = CartLine(
            barcode = key, name = p.name, article = p.article.orEmpty(), code1C = av?.item?.code.orEmpty(),
            image = p.images.firstOrNull(), urlKey = p.urlKey, priceKop = price,
            regularKop = Cart.kop(p.price?.regularPrice)?.takeIf { price != null && it > price },
            inShop = av?.own,
        )
        _lines.update { Cart.addKnown(it, line) }
        save()
        trail?.add("cart_add", "code" to line.ean.ifBlank { barcode ?: p.urlKey }, "name" to p.name)
        if (Cart.isSiteKey(key)) findEan(key, line.code1C, line.article)
        applyStorePrice(key, line.code1C)
    }

    /** Ціна магазину знайшлася — замінює ціну сайту в рядку (каса проб'є саме її). */
    private fun applyStorePrice(key: String, code1C: String) {
        if (code1C.isBlank() || !stock.available) return
        scope.launch {
            val kop = Cart.kop(storePrice(code1C)) ?: return@launch
            _lines.update { cur -> cur.map { if (it.barcode == key) it.copy(priceKop = kop, regularKop = null) else it } }
            save()
        }
    }

    private suspend fun storePrice(code1C: String): Double? = try {
        code1C.trim().ifEmpty { null }?.let { stock.storePrice(it) }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** Товар з сайту без штрихкоду: справжній штрихкод — з довідника номенклатури 1С (за кодом 1С, інакше артикулом). */
    private fun findEan(key: String, code1C: String, article: String) {
        if (!stock.available) return
        val query = code1C.ifBlank { cleanArticle(article) }.ifBlank { return }
        scope.launch {
            val rows = runCatching { stock.nomenclature(query) }.getOrNull().orEmpty()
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

    fun clear() {
        val count = _lines.value.size
        _lines.value = emptyList()
        save()
        if (count > 0) trail?.add("cart_clear", "count" to count)
    }

    /** Касир відкрив пересланий кошик: його товари замінюють поточний кошик. */
    fun load(lines: List<CartLine>) {
        _lines.value = lines.map { it.copy(loading = false, failed = false) }
        save()
        trail?.add("cart_handoff_open", "count" to lines.size)
    }

    fun retry(barcode: String) {
        _lines.update { cur -> cur.map { if (it.barcode == barcode) it.copy(loading = true, failed = false) else it } }
        resolve(barcode)
    }

    private fun resolve(bc: String) {
        scope.launch {
            val av = if (stock.available) runCatching { stock.byBarcode(shopId, bc) }.getOrNull() else null
            var siteFailed = false
            val site = try {
                // Артикул із 1С — раніше за UPCitemdb (у того ліміт запитів на всіх).
                (repo.lookup(bc, articles = listOfNotNull(av?.item?.article), names = listOfNotNull(av?.item?.name)) as? LookupResult.Single)?.let { repo.details(it.urlKey) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                siteFailed = true; null
            }
            val store = av?.item?.code?.let { storePrice(it) }
            _lines.update { cur ->
                cur.map { l ->
                    if (l.barcode != bc) l else {
                        val (price, regular) = Cart.prices(store, site?.price?.finalPrice, site?.price?.regularPrice)
                        l.copy(
                            name = site?.name ?: av?.item?.name?.ifBlank { null } ?: "Невідомий товар $bc",
                            article = site?.article ?: av?.item?.article?.let(::cleanArticle).orEmpty(),
                            code1C = av?.item?.code.orEmpty(),
                            image = site?.images?.firstOrNull(),
                            urlKey = site?.urlKey,
                            priceKop = price,
                            regularKop = regular,
                            inShop = av?.own,
                            loading = false,
                            // Ні сайт, ні залишки не відповіли — швидше за все, немає інтернету.
                            failed = site == null && av == null && siteFailed,
                        )
                    }
                }
            }
            save()
        }
    }

    private fun save() = kv.put(KEY, json.encodeToString(kotlinx.serialization.builtins.ListSerializer(CartLine.serializer()), _lines.value))

    private fun read(): List<CartLine> = runCatching {
        json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(CartLine.serializer()), kv.get(KEY) ?: "[]")
            .map { it.copy(qty = it.qty.coerceIn(1, Cart.MAX_QTY)) }
    }.getOrDefault(emptyList())

    private companion object { const val KEY = "cart" }
}
