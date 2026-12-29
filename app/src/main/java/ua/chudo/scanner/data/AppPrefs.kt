package ua.chudo.scanner.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import ua.chudo.scanner.ui.theme.ThemeMode
import uniffi.chudo_core.Region
import uniffi.chudo_core.defaultRegion
import uniffi.chudo_core.regions

data class HistoryItem(
    val urlKey: String,
    val name: String,
    val article: String?,
    val image: String?,
    val priceKop: Long? = null,
    /** Для міток сайту: номер товару (null — збережено до появи міток), мітки й знижка у відсотках. */
    val id: Long? = null,
    val labels: List<String> = emptyList(),
    val discount: Double = 0.0,
    /** Звичайна ціна сайту — під час акції закреслена над [priceKop]. */
    val regularKop: Long? = null,
)

data class ScannerOptions(val sound: Boolean = false, val vibrate: Boolean = true, val continuous: Boolean = true)

enum class ActivityKind(val title: String) { PRINT("Друк"), ORDER("Замовлення"), SCAN("Скани"), CART("Кошик"), STOCK("Залишки"), PRINTER("Принтери") }

data class ShopActivity(val kind: ActivityKind, val title: String, val detail: String, val time: Long)

class AppPrefs(context: Context) {
    private val sp = context.getSharedPreferences("chudo", Context.MODE_PRIVATE)

    /** Мітки сайту ([SiteBadges]), прочитані востаннє. */
    var siteBadges: String?
        get() = sp.getString("site_badges", null)
        set(value) = sp.edit { putString("site_badges", value) }

    private val _scanner = MutableStateFlow(
        ScannerOptions(sp.getBoolean("scan_sound", false), sp.getBoolean("scan_vibrate", true), sp.getBoolean("scan_continuous", true)),
    )
    val scanner: StateFlow<ScannerOptions> = _scanner.asStateFlow()

    fun setScanner(options: ScannerOptions) {
        sp.edit {
            putBoolean("scan_sound", options.sound)
            putBoolean("scan_vibrate", options.vibrate)
            putBoolean("scan_continuous", options.continuous)
        }
        _scanner.value = options
    }

    private val _activityRevision = MutableStateFlow(0)
    val activityRevision = _activityRevision.asStateFlow()

    private fun activityKey(employee: Employee) = "activity_${employee.uid}_${employee.shopId}"

    fun activities(employee: Employee): List<ShopActivity> = runCatching {
        val saved = JSONArray(sp.getString(activityKey(employee), "[]"))
        List(saved.length()) { index ->
            val row = saved.getJSONObject(index)
            ShopActivity(ActivityKind.valueOf(row.getString("kind")), row.getString("title"), row.getString("detail"), row.getLong("time"))
        }
    }.getOrDefault(emptyList())

    /** Кожна нова операція — ще й у стрічку дій адмінки (ставить ChudoApp). */
    var onActivity: ((ActivityKind, String, String) -> Unit)? = null

    @Synchronized
    fun addActivity(employee: Employee, kind: ActivityKind, title: String, detail: String, time: Long = System.currentTimeMillis()) {
        val event = ShopActivity(kind, title, detail, time)
        val old = activities(employee)
        if (event in old) return
        onActivity?.invoke(kind, title, detail)
        val rows = JSONArray()
        (listOf(event) + old).sortedByDescending { it.time }.take(100).forEach {
            rows.put(JSONObject().put("kind", it.kind.name).put("title", it.title).put("detail", it.detail).put("time", it.time))
        }
        sp.edit { putString(activityKey(employee), rows.toString()) }
        _activityRevision.update { it + 1 }
    }

    fun notificationsReadAt(employee: Employee): Long = sp.getLong(activityKey(employee) + "_read", 0)

    fun readNotifications(employee: Employee, time: Long) {
        sp.edit { putLong(activityKey(employee) + "_read", time) }
        _activityRevision.update { it + 1 }
    }

    val allRegions: List<Region> = regions()

    private val _region = MutableStateFlow(regionByCode(sp.getString(KEY_REGION, null)))
    val region: StateFlow<Region> = _region.asStateFlow()

    private val _history = MutableStateFlow(readHistory())
    val history: StateFlow<List<HistoryItem>> = _history.asStateFlow()

    private val _themeMode = MutableStateFlow(
        ThemeMode.entries.firstOrNull { it.name == sp.getString(KEY_THEME, null) } ?: ThemeMode.SYSTEM,
    )

    /** «Тема оформлення»: темна, світла або як у системі. */
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    fun setThemeMode(mode: ThemeMode) {
        sp.edit { putString(KEY_THEME, mode.name) }
        _themeMode.value = mode
    }

    fun setRegion(code: String) {
        sp.edit { putString(KEY_REGION, code) }
        _region.value = regionByCode(code)
    }

    /** Телефон (9 цифр після +380), з яким востаннє входили: підставляємо на вході й у «Забули пароль?». */
    var lastPhone: String
        get() = sp.getString(KEY_LAST_PHONE, "").orEmpty()
        set(value) { if (value.length == 9) sp.edit { putString(KEY_LAST_PHONE, value) } }

    /** Останній вибраний магазин ([region] — код області): підставляємо в «Забули пароль?». */
    fun lastShop(region: String): String? = shopFor(sp.getString(KEY_LAST_SHOP, null), region)

    fun rememberShop(region: String, shop: String) {
        if (shop.isNotBlank()) sp.edit { putString(KEY_LAST_SHOP, shopEntry(region, shop)) }
    }

    /** Штрихкод → url_key товара, который пользователь подтвердил вручную. */
    fun rememberedProduct(barcode: String): String? = sp.getString("$KEY_BARCODE$barcode", null)

    fun rememberBarcode(barcode: String, urlKey: String) =
        sp.edit { putString("$KEY_BARCODE$barcode", urlKey) }

    fun addToHistory(item: HistoryItem) {
        updateHistory { old -> (listOf(item) + old.filterNot { it.urlKey == item.urlKey }).take(MAX_HISTORY) }
    }

    fun updateHistory(change: (List<HistoryItem>) -> List<HistoryItem>) {
        _history.update(change)
        writeHistory(_history.value)
    }

    fun clearHistory() {
        _history.value = emptyList()
        sp.edit { remove(KEY_HISTORY) }
    }

    private fun regionByCode(code: String?): Region =
        allRegions.firstOrNull { it.code == code }
            ?: allRegions.first { it.code == defaultRegion() }

    private fun readHistory(): List<HistoryItem> = runCatching {
        val arr = JSONArray(sp.getString(KEY_HISTORY, "[]"))
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            HistoryItem(
                urlKey = o.getString("k"),
                name = o.getString("n"),
                article = o.optString("a").ifEmpty { null },
                image = o.optString("i").ifEmpty { null },
                priceKop = o.optLong("p").takeIf { it > 0 },
                id = o.optLong("id").takeIf { it > 0 },
                labels = o.optJSONArray("l")?.let { l -> List(l.length()) { l.getString(it) } }.orEmpty(),
                discount = o.optDouble("d", 0.0),
                regularKop = o.optLong("r").takeIf { it > 0 },
            )
        }
    }.getOrDefault(emptyList())

    private fun writeHistory(list: List<HistoryItem>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("k", it.urlKey).put("n", it.name).put("a", it.article ?: "").put("i", it.image ?: "").put("p", it.priceKop)
                .put("id", it.id).put("l", JSONArray(it.labels)).put("d", it.discount).put("r", it.regularKop))
        }
        sp.edit { putString(KEY_HISTORY, arr.toString()) }
    }

    private companion object {
        const val KEY_REGION = "region"
        const val KEY_LAST_PHONE = "last_phone"
        const val KEY_LAST_SHOP = "last_shop"
        const val KEY_THEME = "theme"
        const val KEY_HISTORY = "history"
        const val KEY_BARCODE = "bc:"
        const val MAX_HISTORY = 20
    }
}

/** Останній магазин зберігаємо як «код області, перенос рядка, адреса». */
internal fun shopEntry(region: String, shop: String): String = region + "\n" + shop

/** Адреса з [entry], якщо вона з тієї самої області [region]; інакше `null`. */
internal fun shopFor(entry: String?, region: String): String? =
    entry?.split('\n', limit = 2)?.takeIf { it.size == 2 && it[0] == region }?.get(1)?.takeIf { it.isNotBlank() }
