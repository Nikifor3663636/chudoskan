package ua.chudo.shared.ui

import ua.chudo.shared.NativeCover
import kotlinx.coroutines.async

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_image
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.core.Core
import ua.chudo.shared.data.LookupResult
import ua.chudo.shared.data.isNetworkFailure
import ua.chudo.shared.data.NetAvailability
import ua.chudo.shared.data.NetCity
import ua.chudo.shared.data.NetItem
import ua.chudo.shared.data.NetworkAvailability
import ua.chudo.shared.data.StockLevel
import ua.chudo.shared.data.qtyText
import ua.chudo.shared.data.stockLevel
import ua.chudo.shared.openUrl

private val LowInk = Color(0xFFA35A00)

/** Фон і колір цифри за рівнем залишку. */
@Composable
internal fun stockTone(level: StockLevel): Pair<Color, Color> {
    val m = Mine.colors
    return when (level) {
        StockLevel.OK -> m.successTint to m.success
        StockLevel.LOW -> m.warningTint to m.warningText
        StockLevel.NONE -> m.surface to m.textTertiary
    }
}

internal suspend fun <T> optional(read: suspend () -> T): T? = try {
    read()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

/** «У вашому магазині»: велике число з кольором за рівнем і підказка. */
@Composable
/** [counts] = false — без кількості, лише «Є» / «Ні» (так на сканері: рішення власника 04.12). */
internal fun OwnStockCard(quantity: Double, modifier: Modifier = Modifier, counts: Boolean = ua.chudo.shared.data.StockCounts.visible) {
    val level = stockLevel(quantity).let { if (!counts && it == StockLevel.LOW) StockLevel.OK else it }
    val (tone, ink) = stockTone(level)
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.size(76.dp).background(tone, RoundedCornerShape(16.dp)),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Text(ua.chudo.shared.data.stockBig(quantity, counts, ::qtyText), style = PriceStyle.copy(fontSize = 30.sp, lineHeight = 32.sp), color = ink, maxLines = 1)
                if (counts) Text("шт", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = ink)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("У вашому магазині", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    when (level) {
                        StockLevel.NONE -> "Немає — запропонуйте інший магазин"
                        StockLevel.LOW -> "Мало — перевірте на полиці"
                        StockLevel.OK -> "Є на складі магазину"
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}

/** Магазини свого міста (до трьох) і «Усі N шт у мережі» → повний список по містах. */
@Composable
internal fun CityStores(net: NetAvailability, myShop: String) {
    var all by rememberSaveable(net.barcode) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                net.cityName?.let { NetworkAvailability.shopsOfCity(it) } ?: "Залишки мережі",
                Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
            )
            Text(
                "Усі ${qtyText(net.item.total)} шт у мережі",
                Modifier.clip(RoundedCornerShape(8.dp)).clickable { all = true }.padding(horizontal = 6.dp, vertical = 10.dp),
                fontSize = 15.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.primary,
            )
        }
        val visible = net.city.take(3)
        if (visible.isNotEmpty()) Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)) {
            Column {
                visible.forEachIndexed { i, shop ->
                    if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    StoreRowView(shop.name, shop.qty, own = false)
                }
            }
        } else if (net.cityName != null) {
            Text("В інших магазинах міста немає.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (all) NetworkAvailabilityDialog(net.item, net.ownCode, myShop, net.item.name.ifBlank { net.barcode }) { all = false }
}

@Composable
private fun StoreRowView(name: String, qty: Double, own: Boolean) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (own) Text("ваш магазин", fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
        }
        val (tone, ink) = stockTone(stockLevel(qty))
        Box(Modifier.height(30.dp).background(tone, RoundedCornerShape(50)).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            Text(if (qty > 0) "${qtyText(qty)} шт" else "немає", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = ink)
        }
    }
}

/** «Наявність у мережі» на весь екран: чипи міст і магазини вибраного міста. */
@Composable
internal fun NetworkAvailabilityDialog(item: NetItem, ownCode: String?, ownName: String, title: String, onClose: () -> Unit) {
    val graph = LocalGraph.current
    val cities by produceState<List<NetCity>?>(null, item) {
        value = NetworkAvailability.cities(item, optional { graph.stock.stores() }.orEmpty(), ownCode, ownName)
    }
    NativeCover { Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            NetworkAvailabilityContent(cities, title, onClose)
        }
    } }
}

@Composable
internal fun NetworkAvailabilityContent(cities: List<NetCity>?, title: String, onBack: () -> Unit) {
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val city = cities?.firstOrNull { it.name == picked } ?: cities?.firstOrNull()
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopBar("Наявність у мережі", onBack = onBack)
        Text(title, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (cities == null) {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
            return@Column
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            cities.forEach { c ->
                AppFilterChip(
                    selected = c.name == city?.name, onClick = { picked = c.name },
                    label = { Text("${c.name} · ${qtyText(c.total)}", fontSize = 15.sp) },
                    
                )
            }
        }
        LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            items(city?.rows.orEmpty(), key = { it.code }) { row ->
                StoreRowView(row.name, row.qty, row.own)
                HorizontalDivider()
            }
        }
    }
}

/** Що показати після скану: товар із сайту й/або 1С і залишок свого магазину. */
internal data class ScanSummary(
    val title: String,
    val urlKey: String?,
    val price: ua.chudo.shared.core.Price?,
    val article: String?,
    val image: String?,
    val net: NetAvailability?,
    val stamp: String?,
    /** Попередня картка (з даних на телефоні) — ще догружаємо сайт і залишки. */
    val loading: Boolean = false,
)

/** Останні повні картки скану в пам'яті: повторний скан — миттєво. */
internal object ScanSummaryCache {
    private const val MAX = 60
    private val map = LinkedHashMap<String, ScanSummary>()
    fun get(code: String): ScanSummary? = map[code]
    fun put(code: String, s: ScanSummary) {
        map.remove(code)
        map[code] = s.copy(loading = false)
        while (map.size > MAX) map.remove(map.keys.first())
    }
    fun clear() = map.clear()
}

/**
 * Миттєва картка скану, поки йдуть запити: недавня повна картка, інакше рядок збережених залишків свого магазину
 * (назва, артикул, кількість) і фото з «Останніх». Нічого не знаємо — `null` («Шукаємо товар…»).
 */
internal fun quickScanSummary(
    code: String, cached: ScanSummary?, offline: ua.chudo.shared.data.OfflineItem?, storeCode: String?, recent: ua.chudo.shared.data.RecentScan?,
): ScanSummary? {
    if (cached != null) return cached.copy(loading = true)
    if (offline == null && recent?.name.isNullOrBlank()) return null
    val net = offline?.let {
        NetAvailability(code, ua.chudo.shared.data.NetItem(it.name, it.code, it.article, storeCode?.let { c -> mapOf(c to it.qty) }.orEmpty()), storeCode, it.qty, emptyList(), null, null)
    }
    return ScanSummary(
        title = offline?.name?.ifBlank { null } ?: recent?.name?.ifBlank { null } ?: "Товар за кодом $code",
        urlKey = null, price = null,
        article = offline?.article?.ifBlank { null } ?: recent?.article?.ifBlank { null },
        image = recent?.image, net = net, stamp = null, loading = true,
    )
}

/**
 * Результат скану: одразу видно залишок свого магазину (велике кольорове число), де ще є в місті,
 * ціну й кнопки «Картка товару» / «Шукати на сайті» та «Сканувати далі».
 */
@Composable
fun ScanResultScreen(code: String, employee: Employee, nav: Navigator) {
    val graph = LocalGraph.current
    var summary by remember(code) { mutableStateOf<ScanSummary?>(null) }
    LaunchedEffect(code, employee.shopId) {
        summary = loadScanSummary(graph, employee, code) { summary = it } ?: run { nav.replace(Screen.Results(code)); return@LaunchedEffect }
    }
    // Свайп по картці — сусідній товар зі списку «Залишків» (як на Android).
    val previous = StockBrowse.neighbor(code, -1)?.let { c -> { nav.replace(Screen.ScanResult(c)) } }
    val next = StockBrowse.neighbor(code, 1)?.let { c -> { nav.replace(Screen.ScanResult(c)) } }
    // Товар є на сайті — одразу повна картка (фото, опис, ціна сайту й магазину, залишок), а не коротка довідка.
    val siteKey = summary?.urlKey
    androidx.compose.foundation.layout.Box(Modifier.swipeProducts(previous, next)) {
        if (siteKey != null) androidx.compose.runtime.key(siteKey) { ProductScreen(siteKey, null, nav, scanned = code) }
        else ScanResultContent(code, summary, employee, nav)
    }
}

/**
 * Товар за кодом: сайт і залишки 1С. `null` — мережі немає (або Wi-Fi без інтернету):
 * тоді показуємо офлайн-пошук у залишках свого магазину.
 */
internal suspend fun loadScanSummary(
    graph: AppGraph, employee: Employee, code: String, onPartial: (ScanSummary) -> Unit = {},
): ScanSummary? {
    if (!ua.chudo.shared.data.deviceOnline()) return null
    // Одразу — з того, що вже є на телефоні; далі сайт і залишки паралельно, картка доповнюється.
    val snap = graph.offlineStock.snapshot.value?.takeIf { it.shopId == employee.shopId }
    val offline = snap?.byBarcode(code)
    val recent = graph.recentScans.items.value.firstOrNull { it.barcode == code }
    var shown = quickScanSummary(code, ScanSummaryCache.get("${employee.shopId}|$code"), offline, snap?.storeCode, recent)
    shown?.let(onPartial)
    // Wi-Fi є, а інтернету немає: телефон каже «онлайн», але запити не доходять — теж офлайн-пошук.
    var unreachable = false
    suspend fun <T> reach(read: suspend () -> T): T? = try {
        read()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (e.isNetworkFailure()) unreachable = true
        null
    }
    return kotlinx.coroutines.coroutineScope {
        val netJob = async { if (graph.stock.available) reach { graph.stock.byBarcode(employee.shopId, code) } else null }
        // Артикул і назва з 1С відомі з телефону — сайт шукаємо одразу, не чекаючи залишків.
        val early = offline?.takeIf { it.article.isNotBlank() || it.name.isNotBlank() }
        val lookupJob = async {
            val item = early?.let { ua.chudo.shared.data.NetItem(it.name, it.code, it.article, emptyMap()) } ?: netJob.await()?.item
            // Артикул із 1С — сайт шукаємо за ним, а не через UPCitemdb (у нього ліміт запитів на всіх).
            reach { graph.repo.lookup(code, articles = listOfNotNull(item?.article), names = listOfNotNull(item?.name)) } as? LookupResult.Single
        }
        val net = netJob.await()
        // Залишки прийшли раніше за сайт — показуємо їх уже.
        if (net != null && !lookupJob.isCompleted) {
            val base = shown ?: ScanSummary(net.item.name.ifBlank { "Товар за кодом $code" }, null, null, net.item.article.ifBlank { null }, recent?.image, null, null, loading = true)
            shown = base.copy(net = net, stamp = graph.stock.stamp(net.updatedAt), loading = true)
            onPartial(shown!!)
        }
        val lookup = lookupJob.await()
        if (net == null && lookup == null && unreachable) return@coroutineScope null
        // Товар знайшли — ціна й фото з відповіді пошуку вже є, повна картка доповнить їх.
        lookup?.let { optional { graph.repo.savedDetails(it.urlKey) } }?.let { found ->
            shown = ScanSummary(
                found.name, lookup.urlKey, found.price, found.article ?: net?.item?.article?.ifBlank { null }, found.images.firstOrNull() ?: recent?.image,
                net ?: shown?.net, net?.let { graph.stock.stamp(it.updatedAt) }, loading = true,
            )
            onPartial(shown!!)
        }
        val product = lookup?.let { optional { graph.repo.details(it.urlKey) } }
        ScanSummary(
            title = product?.name ?: net?.item?.name?.ifBlank { null } ?: offline?.name?.ifBlank { null } ?: "Товар за кодом $code",
            urlKey = lookup?.urlKey,
            price = product?.price,
            article = product?.article ?: net?.item?.article?.ifBlank { null } ?: offline?.article?.ifBlank { null },
            // Товар лише з 1С (на сайті не знайшли за кодом) — фото шукаємо на сайті за артикулом і назвою, як у «Залишках».
            image = product?.images?.firstOrNull()
                ?: net?.let { optional { graph.images.image(it.barcode, it.item.article, it.item.name, it.item.code) } }
                ?: recent?.image,
            net = net ?: shown?.net,
            stamp = net?.let { graph.stock.stamp(it.updatedAt) },
        ).also { ScanSummaryCache.put("${employee.shopId}|$code", it) }
    }
}

@Composable
private fun ScanResultContent(code: String, summary: ScanSummary?, employee: Employee, nav: Navigator) {
    val graph = LocalGraph.current
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopBar("Скан $code", onBack = { nav.back() })
        val s = summary
        if (s == null) {
            Column(Modifier.padding(20.dp)) {
                Text("Шукаємо товар…", style = MaterialTheme.typography.titleMedium)
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
            }
            return@Column
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    ProductPhoto(s.image, 104.dp, barcode = code, article = s.article.orEmpty(), name = s.title, code = s.net?.item?.code.orEmpty(), radius = 14.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(s.title, style = MaterialTheme.typography.titleLarge, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        s.article?.let { Text("Артикул: $it", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        if (s.price != null) PriceLine(s.price, big = true)
                        // Ціна магазину (1С) — одразу, без переходу в картку.
                        StorePriceFor(s.net?.item?.code, s.price?.finalPrice)
                    }
                }
            }
            val net = s.net
            when {
                net?.own != null -> {
                    item { OwnStockCard(net.own) }
                    if (NetworkAvailability.seesNetwork(employee)) item { CityStores(net, employee.shop) }
                }
                net != null -> item {
                    Text("Ваш магазин ще не прив'язано до складу — попросіть адміністратора.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                graph.stock.available -> item {
                    Text("Цього штрихкоду немає в залишках.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            s.stamp?.let { item { Text(it, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        }
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val urlKey = s.urlKey
            if (urlKey != null) AppOutlinedButton(
                onClick = { nav.go(Screen.Product(urlKey, null, code)) }, modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text("Картка товару", fontSize = 17.sp) }
            else AppOutlinedButton(
                onClick = { nav.go(Screen.Results(s.article ?: code)) }, modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text("Шукати", fontSize = 17.sp) }
            if (urlKey == null && s.net == null) AppOutlinedButton(
                onClick = { openUrl(Core.siteSearchUrl(code)) }, modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text("Шукати на сайті", fontSize = 17.sp) }
            AppOutlinedButton(
                onClick = { graph.cart.add(code); nav.replace(Screen.Cart) }, modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text("У кошик покупця", fontSize = 17.sp) }
            AppButton(onClick = { nav.replace(Screen.Scan) }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Text("Сканувати далі", fontSize = 17.sp)
            }
        }
    }
}

/** 8–14 цифр — штрихкод (EAN/UPC): показуємо результат скану із залишком. */
fun isBarcode(query: String): Boolean = query.trim().let { q -> q.length in 8..14 && q.all(Char::isDigit) }
