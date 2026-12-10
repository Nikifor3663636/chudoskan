package ua.chudo.scanner.data

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

@Serializable
internal data class OfflineStockItem(val barcode: String, val name: String, val article: String, val code: String, val quantity: Double)

@Serializable
internal data class OfflineStockSnapshot(val shopCode: String, val updatedAt: Long, val savedAt: Long, val rows: List<OfflineStockItem>) {
    /** Назви малими — один раз на копію, а не на кожен пошук для всіх ~20 тис. рядків. */
    internal val searchNames: Array<String> by lazy { Array(rows.size) { rows[it].name.lowercase(Locale.ROOT) } }

    /** Штрихкод, артикул і код 1С без розділових знаків → номери рядків (у порядку рядків). */
    internal val exactIndex: Map<String, List<Int>> by lazy {
        val out = HashMap<String, MutableList<Int>>()
        rows.forEachIndexed { i, item ->
            listOf(item.barcode, item.article, item.code).map(::offlineKey).filter { it.isNotEmpty() }.distinct()
                .forEach { out.getOrPut(it) { mutableListOf() } += i }
        }
        out
    }
}

private fun offlineKey(value: String) = value.filter(Char::isLetterOrDigit).lowercase(Locale.ROOT)
private val WHITESPACE = Regex("\\s+")

internal fun OfflineStockSnapshot.search(query: String): List<OfflineStockItem> {
    val normalized = query.trim().lowercase(Locale.ROOT)
    if (normalized.isEmpty()) return emptyList()
    val words = normalized.split(WHITESPACE)
    val queryKey = offlineKey(normalized)
    val exactAt = (if (queryKey.isEmpty()) null else exactIndex[queryKey]).orEmpty().toHashSet()
    val names = searchNames
    val named = mutableListOf<OfflineStockItem>()
    for (i in rows.indices) {
        if (i !in exactAt && words.all { it in names[i] }) named += rows[i]
    }
    return exactAt.sorted().map { rows[it] } + named
}

/**
 * Розібрана копія в пам'яті: той самий файл (шлях, час зміни, розмір) — не читаємо й не розбираємо його знову.
 * Раніше кожен скан і кожен пошук читав і розбирав мегабайти JSON.
 */
internal class FileMemo<T : Any> {
    private class Entry<T>(val path: String, val stamp: Long, val size: Long, val value: T)

    @Volatile private var entry: Entry<T>? = null

    fun get(path: String, stamp: Long, size: Long): T? =
        entry?.takeIf { it.path == path && it.stamp == stamp && it.size == size }?.value

    fun put(path: String, stamp: Long, size: Long, value: T) { entry = Entry(path, stamp, size, value) }

    fun clear() { entry = null }
}

/** Копію оновлюємо тихо, коли вона старша за 12 год (живе 3 дні) — щоб офлайн не «зникав» сам. */
internal const val OFFLINE_REFRESH_MS = 12L * 60 * 60 * 1000

internal fun offlineRefreshDue(savedAt: Long?, now: Long): Boolean = savedAt != null && now - savedAt >= OFFLINE_REFRESH_MS

/** Пошук рядка за штрихкодом: швидко (рядки відсортовані), а для старих копій — перебором. */
internal fun List<OfflineStockItem>.findBarcode(barcode: String): OfflineStockItem? =
    binarySearchBy(barcode) { it.barcode }.takeIf { it >= 0 }?.let(::get) ?: firstOrNull { it.barcode == barcode }

class OfflineStock(private val context: Context) {
    private val lifetime = TimeUnit.DAYS.toMillis(3)
    private val memo = FileMemo<OfflineStockSnapshot>()

    private fun file(employee: Employee): AtomicFile {
        val scope = "${employee.uid}\u0000${employee.shopId}"
        val id = MessageDigest.getInstance("SHA-256").digest(scope.encodeToByteArray()).joinToString("") { "%02x".format(it) }
        return AtomicFile(File(context.filesDir, "offline-stock-$id.json"))
    }

    internal suspend fun load(employee: Employee): OfflineStockSnapshot? =
        stored(employee)?.takeIf { System.currentTimeMillis() - it.savedAt in 0..lifetime }

    /** Копія як є, навіть застаріла: її наявність = офлайн увімкнено. */
    private suspend fun stored(employee: Employee): OfflineStockSnapshot? = withContext(Dispatchers.IO) {
        try {
            val target = file(employee)
            val base = target.baseFile
            memo.get(base.path, base.lastModified(), base.length())
                ?: Supabase.json.decodeFromString<OfflineStockSnapshot>(target.readFully().decodeToString())
                    .also { memo.put(base.path, base.lastModified(), base.length(), it) }
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /**
     * Офлайн увімкнено й копія старша за 12 год — завантажити свіжу. Без мережі чи з помилкою — лишаємо стару
     * (вона ще працює до 3 днів), спробуємо наступного разу.
     */
    internal suspend fun refreshIfDue(employee: Employee, network: NetworkStockLookup): Boolean {
        if (!offlineRefreshDue(stored(employee)?.savedAt, System.currentTimeMillis())) return false
        return try {
            download(employee, network)
            true
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    internal suspend fun download(employee: Employee, network: NetworkStockLookup): OfflineStockSnapshot {
        check(Backend.isSupabase) { "Офлайн-залишки доступні для бази Supabase." }
        val code = network.storesWithOwn(employee.shopId).second
        checkNotNull(code?.takeIf { it.matches(Regex("[0-9]{1,4}")) }) { "Магазин ще не прив’язано до складу." }
        val updatedAt = checkNotNull(SupabaseStock.info()?.updatedAt) { "Залишки ще не завантажено." }.time
        val rows = mutableListOf<OfflineStockItem>()
        var cursor = ""
        while (true) {
            val page = SupabaseStock.offlinePage(code, cursor)
            rows += page.map { OfflineStockItem(it.barcode, it.name, it.article, it.code, it.q[code] ?: 0.0) }
            if (page.size < SupabaseStock.OFFLINE_PAGE) break
            cursor = page.last().barcode
        }
        // Порожня копія — це не «офлайн працює», а помилка: кажемо прямо, а не зберігаємо «0 товарів».
        check(rows.isNotEmpty()) { "У залишках магазину ЧО $code немає товарів — копію не збережено." }
        check(SupabaseStock.info()?.updatedAt?.time == updatedAt) { "Залишки змінилися під час завантаження. Спробуйте ще раз." }
        // Порядок бази може відрізнятися від порядку рядків у Kotlin — сортуємо, щоб пошук за штрихкодом не промахувався.
        val snapshot = OfflineStockSnapshot(code, updatedAt, System.currentTimeMillis(), rows.sortedBy { it.barcode })
        withContext(Dispatchers.IO) {
            val target = file(employee)
            val stream = target.startWrite()
            try {
                stream.write(Supabase.json.encodeToString(OfflineStockSnapshot.serializer(), snapshot).encodeToByteArray())
                target.finishWrite(stream)
                target.baseFile.let { memo.put(it.path, it.lastModified(), it.length(), snapshot) }
            } catch (e: Exception) {
                target.failWrite(stream)
                throw e
            }
        }
        return snapshot
    }

    internal suspend fun remove(employee: Employee) = withContext(Dispatchers.IO) {
        memo.clear()
        file(employee).delete()
    }

    internal suspend fun byBarcode(employee: Employee, barcode: String): NetAvailability? {
        val snapshot = load(employee) ?: return null
        var bc = barcode
        val item = NetworkAvailability.barcodeVariants(barcode).firstNotNullOfOrNull { v -> snapshot.rows.findBarcode(v)?.also { bc = v } } ?: return null
        return NetAvailability(
            bc, NetItem(item.name, item.code, item.article, mapOf(snapshot.shopCode to item.quantity)),
            snapshot.shopCode, item.quantity, emptyList(), null, Date(snapshot.updatedAt),
        )
    }
}
