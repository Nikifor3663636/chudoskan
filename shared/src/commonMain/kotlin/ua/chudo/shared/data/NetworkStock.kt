package ua.chudo.shared.data

import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import ua.chudo.shared.auth.AuthRepository
import ua.chudo.shared.localOffsetMinutes
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Залишки мережі (Supabase): товар — один запит `stock?barcode=eq.…`; склади, дата завантаження
 * й код свого магазину читаються раз на сесію. Доступ вирішує RLS — читає підтверджений співробітник.
 */
class NetworkStock(private val auth: AuthRepository) {
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()
    private var stores: Map<String, StoreDoc>? = null
    private var updatedAt: String? = null
    private var metaLoaded = false
    private val code1C = HashMap<String, String?>()

    val available get() = auth.isSupabase

    suspend fun stores(): Map<String, StoreDoc> = lock.withLock {
        stores ?: json.decodeFromString<List<StoreRow>>(auth.supabaseGet("stores?select=code,name,city,shop_id"))
            .associate { it.code to it.doc() }.also { stores = it }
    }

    private suspend fun updatedAt(): String? = lock.withLock {
        if (!metaLoaded) {
            updatedAt = runCatching {
                json.decodeFromString<List<MetaStockRow>>(auth.supabaseGet("meta_stock?select=updated_at")).firstOrNull()?.updatedAt
            }.getOrNull()
            metaLoaded = true
        }
        updatedAt
    }

    /** Код «ЧО NN» магазину [shopId]; `null` — магазин не прив'язано до складу 1С. */
    suspend fun storeCode(shopId: String): String? {
        val all = stores()
        if (shopId.isEmpty()) return null
        all.entries.firstOrNull { it.value.shopId == shopId }?.let { return it.key }
        val c = lock.withLock {
            if (shopId !in code1C) {
                code1C[shopId] = runCatching {
                    json.decodeFromString<List<ShopCodeRow>>(auth.supabaseGet("shops?select=id,code1c&id=eq.${shopId.encodeURLParameter()}"))
                        .firstOrNull()?.code1c
                }.getOrNull()
            }
            code1C[shopId]
        }
        return NetworkAvailability.ownCode(shopId, all, c)
    }

    /** `null` — товару з таким штрихкодом немає в залишках 1С. */
    suspend fun byBarcode(shopId: String, barcode: String): NetAvailability? {
        val bc = barcode.filter(Char::isDigit).ifEmpty { return null }
        val row = json.decodeFromString<List<StockRow>>(auth.supabaseGet("stock?select=barcode,name,code,article,q&barcode=eq.$bc&limit=1"))
            .firstOrNull() ?: return null
        return availability(shopId, row)
    }

    /** Перший товар 1С з цим артикулом (сайт → 1С, коли штрихкоду немає). */
    suspend fun byArticle(shopId: String, article: String): NetAvailability? {
        val a = article.trim().ifEmpty { return null }
        val row = json.decodeFromString<List<StockRow>>(
            auth.supabaseGet("stock?select=barcode,name,code,article,q&article=eq.${a.encodeURLParameter()}&limit=1"),
        ).firstOrNull() ?: return null
        return availability(shopId, row)
    }

    /** «Залишки з 1С на сьогодні, 09:30». */
    @OptIn(ExperimentalTime::class)
    fun stamp(updatedAt: String?): String? {
        val offset = localOffsetMinutes()
        return NetworkAvailability.stamp(updatedAt, localDate(Clock.System.now().toEpochMilliseconds(), offset), offset)
    }

    private suspend fun availability(shopId: String, row: StockRow) =
        NetworkAvailability.of(row.barcode, row.item(), storeCode(shopId), stores(), updatedAt())
}
