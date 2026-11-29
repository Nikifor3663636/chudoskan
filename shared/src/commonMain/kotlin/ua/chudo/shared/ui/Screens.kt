package ua.chudo.shared.ui

import ua.chudo.shared.res.ic_redesign_external_link
import ua.chudo.shared.res.ic_redesign_scan_barcode
import ua.chudo.shared.res.ic_redesign_shopping_cart
import ua.chudo.shared.res.ic_redesign_printer
import ua.chudo.shared.res.ic_redesign_chevron_left

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.ButtonDefaults
import ua.chudo.shared.res.ic_redesign_users
import ua.chudo.shared.res.ic_redesign_history
import ua.chudo.shared.res.ic_redesign_store
import ua.chudo.shared.res.ic_redesign_settings
import ua.chudo.shared.res.ic_redesign_lock
import ua.chudo.shared.res.ic_redesign_check
import ua.chudo.shared.res.ic_redesign_log_out
import ua.chudo.shared.res.ic_redesign_chevron_right

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Store
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.BarcodeScannerView
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.auth.authMessage
import ua.chudo.shared.core.Core
import ua.chudo.shared.core.Price
import ua.chudo.shared.core.ProductDetails
import ua.chudo.shared.core.ProductSummary
import ua.chudo.shared.core.ShopAvailability
import ua.chudo.shared.core.StockStatus
import ua.chudo.shared.data.BlockedException
import ua.chudo.shared.data.HistoryItem
import ua.chudo.shared.data.HttpException
import ua.chudo.shared.data.NetworkAvailability
import ua.chudo.shared.data.LookupResult
import ua.chudo.shared.data.Via
import ua.chudo.shared.data.isNetworkFailure
import ua.chudo.shared.data.ThemePreference
import ua.chudo.shared.openUrl
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_file_spreadsheet
import ua.chudo.shared.res.logo_wordmark

// ---------- Общие элементы ----------

@Composable
/** Шапка 64 dp; [onBack] = null — екран-вкладка, без стрілки «Назад». */
internal fun TopBar(title: String, onBack: (() -> Unit)?, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад") }
        else Spacer(Modifier.width(12.dp))
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

private fun money(v: Double): String {
    val whole = v.toLong()
    val frac = ((v - whole) * 100 + 0.5).toInt()
    val grouped = whole.toString().reversed().chunked(3).joinToString(" ").reversed()
    return if (frac == 0) "$grouped ₴" else "$grouped,${frac.toString().padStart(2, '0')} ₴"
}

@Composable
internal fun PriceLine(price: Price?, big: Boolean = false) {
    if (price == null) { Text("Ціна недоступна", color = OutOfStockGrey); return }
    Row(verticalAlignment = Alignment.Bottom) {
        Text(money(price.finalPrice), style = if (big) PriceStyle else MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        if (price.regularPrice > price.finalPrice + 0.001) {
            Spacer(Modifier.width(8.dp))
            Text(money(price.regularPrice), color = OutOfStockGrey, textDecoration = TextDecoration.LineThrough)
        }
    }
}

@Composable
private fun StockBadge(stock: StockStatus) {
    val (text, color) = when (stock) {
        StockStatus.IN_STOCK -> "Є на сайті" to InStockGreen
        StockStatus.OUT_OF_STOCK -> "Немає онлайн" to OutOfStockGrey
        StockStatus.UNKNOWN -> "Невідомо" to OutOfStockGrey
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = color)
    }
}

@Composable
internal fun ProductCard(p: ProductSummary, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(p.image, null, Modifier.size(72.dp).clip(RoundedCornerShape(10.dp)).background(Color.White), contentScale = ContentScale.Fit)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(p.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                p.article?.let { Text("Арт. $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                PriceLine(p.price)
                StockBadge(p.stock)
            }
        }
    }
}

fun Throwable.uiMessage(): String = when (this) {
    is BlockedException -> "Сайт тимчасово не пускає застосунок. Спробуй пізніше або відкрий товар у браузері."
    is HttpException -> "Помилка сайту ($code). Спробуй ще раз пізніше."
    else -> authMessage()
}

@Composable
fun RegionPicker(selected: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val graph = LocalGraph.current
    var filter by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Місто для наявності") },
        text = {
            Column {
                OutlinedTextField(filter, { filter = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Пошук міста") })
                LazyColumn(Modifier.height(360.dp)) {
                    items(graph.prefs.allRegions.filter { it.name.contains(filter.trim(), ignoreCase = true) }, key = { it.code }) { r ->
                        Text(
                            r.name, Modifier.fillMaxWidth().clickable { onPick(r.code) }.padding(vertical = 12.dp, horizontal = 4.dp),
                            fontWeight = if (r.code == selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (r.code == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрити") } },
    )
}

@Composable
internal fun HistoryRow(h: HistoryItem, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(onClick = onClick).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
        AsyncImage(h.image, null, Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(Color.White), contentScale = ContentScale.Fit)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(h.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            h.article?.let { Text("Арт. $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

// ---------- Сканер ----------

@Composable
fun ScanScreen(nav: Navigator, onCode: ((String) -> Unit)? = null) {
    var error by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        BarcodeScannerView(
            Modifier.fillMaxSize(),
            onCode = { code ->
                if (!done) {
                    done = true
                    if (onCode != null) onCode(code) else nav.replace(Screen.ScanResult(code))
                }
            },
            onUnavailable = { error = it },
        )
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
            IconButton(onClick = { nav.back() }, modifier = Modifier.background(Color.Black.copy(alpha = 0.45f), CircleShape)) {
                Icon(Icons.Rounded.Close, "Закрити", tint = Color.White)
            }
            Spacer(Modifier.weight(1f))
            Text(error ?: "Наведи рамку на штрихкод", color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.align(Alignment.CenterHorizontally))
            Spacer(Modifier.height(12.dp))
            AppButton(onClick = { nav.back() }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Ввести вручну") }
        }
    }
}

// ---------- Результаты ----------

@Composable
fun ResultsScreen(query: String, nav: Navigator) {
    val graph = LocalGraph.current
    var step by remember { mutableStateOf("Шукаємо…") }
    var result by remember { mutableStateOf<LookupResult?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    // Без мережі — пошук у залишках свого магазину на телефоні.
    var offline by remember { mutableStateOf<List<ua.chudo.shared.data.OfflineItem>?>(null) }
    val employee = LocalEmployee.current
    val snapshot by graph.offlineStock.snapshot.collectAsStateWithLifecycle()
    LaunchedEffect(query, attempt) {
        result = null; error = null; offline = null
        suspend fun goOffline() {
            val snap = employee?.let { graph.offlineStock.load(it.shopId) }
            val code = query.trim()
            // Штрихкод уже прив'язали й картку бачили — відкриваємо збережену.
            graph.prefs.rememberedProduct(code)?.let { nav.replace(Screen.Product(it, null, code)); return }
            val matches = snap?.search(code).orEmpty()
            val exact = matches.singleOrNull { it.barcode == code }
            if (exact != null) nav.replace(Screen.StockItem(exact.barcode)) else offline = matches
        }
        if (!ua.chudo.shared.data.deviceOnline()) { goOffline(); return@LaunchedEffect }
        try {
            val r = graph.repo.lookup(query) { step = it }
            if (r is LookupResult.Single) {
                val bc = r.barcode.takeIf { r.via is Via.UpcArticle || r.via is Via.UpcTitle }
                nav.replace(Screen.Product(r.urlKey, bc, r.barcode))
            } else result = r
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            if (e.isNetworkFailure()) goOffline() else error = e.uiMessage()
        }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopBar(query, onBack = { nav.back() })
        offline?.let { matches ->
            OfflineResults(query, matches, snapshot, nav) { attempt++ }
            return@Column
        }
        when (val r = result) {
            null -> if (error != null) Message(Icons.Rounded.SearchOff, "Не вдалося знайти", error!!, "Спробувати ще" to { attempt++ })
            else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(16.dp))
                    Text(step, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            is LookupResult.Many -> SearchResults(r, nav)
            is LookupResult.NotFound -> Column {
                HighlightMatches(r.query, r.barcode)
                // Сайт не знає, а в залишках магазину товар є — показуємо їх.
                snapshot?.search(r.query)?.take(5)?.takeIf { it.isNotEmpty() }?.let { own ->
                    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Є в залишках вашого магазину", style = MaterialTheme.typography.titleMedium)
                        own.forEach { item -> OfflineItemRow(item) { nav.go(Screen.StockItem(item.barcode)) } }
                    }
                }
                Message(
                    Icons.Rounded.SearchOff, "Не знайшли «${r.query}»",
                    "Спробуй ввести артикул з цінника — він зазвичай у дужках у назві." +
                        if (r.triedArticles.isNotEmpty()) "\n\nПеревірили артикули: ${r.triedArticles.joinToString()}" else "",
                    "Шукати на сайті" to { openUrl(Core.siteSearchUrl(r.query)) },
                )
            }
            is LookupResult.Single -> Unit
        }
    }
}

@Composable
private fun HighlightMatches(query: String, barcode: String?) {
    val auth = LocalGraph.current.auth
    val matches by androidx.compose.runtime.produceState<List<ua.chudo.shared.auth.ProductHighlight>>(emptyList(), query, barcode) {
        if (auth.hasHighlights) {
            try {
                value = auth.productHighlights(barcode, query.takeIf { barcode == null })
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                value = emptyList()
            }
        }
    }
    matches.forEach { match ->
        Text("${match.name} · ${match.label}", Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
    }
}

@Composable
private fun SearchResults(result: LookupResult.Many, nav: Navigator) {
    var selected by rememberSaveable(result.query) { mutableStateOf<String?>(null) }
    val barcode = result.barcode.takeIf { result.via !is Via.Direct }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val split = maxWidth >= 820.dp
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LazyColumn(
                modifier = if (split) Modifier.weight(0.42f) else Modifier.fillMaxSize(),
            ) {
                // Як на Android: «12 товарів», підказка, далі рядки на всю ширину.
                item {
                    Text(goodsCount(result.items.size), Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    viaNote(result.via)?.let { note -> Text(note, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp), style = MaterialTheme.typography.bodySmall) }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                items(result.items, key = { it.id }) { product ->
                    ResultRow(product, selected = split && product.urlKey == selected) {
                        if (split) selected = product.urlKey
                        else nav.go(Screen.Product(product.urlKey, barcode))
                    }
                }
            }
            if (split) {
                val active = result.items.firstOrNull { it.urlKey == selected } ?: result.items.firstOrNull()
                if (active != null) Surface(Modifier.weight(0.58f), color = MaterialTheme.colorScheme.surface) {
                    androidx.compose.runtime.key(active.urlKey) {
                        ProductScreen(active.urlKey, barcode, nav, embedded = true)
                    }
                }
            }
        }
    }
}

private fun viaNote(via: Via): String? = when (via) {
    Via.Direct, Via.Remembered -> null
    is Via.UpcArticle -> "Штрихкод знайшли у відкритій базі → артикул ${via.article}. Обери свій товар — ми його запам'ятаємо."
    is Via.UpcTitle -> "Шукали за назвою з відкритої бази: «${via.title}». Перевір, що це саме твій товар."
}

@Composable
private fun Message(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, text: String, action: Pair<String, () -> Unit>) {
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(icon, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        AppButton(onClick = action.second) { Text(action.first) }
    }
}

// ---------- Карточка товара ----------

@Composable
fun ProductScreen(urlKey: String, barcode: String?, nav: Navigator, scanned: String? = null, embedded: Boolean = false) {
    val graph = LocalGraph.current
    val region by graph.prefs.region.collectAsStateWithLifecycle()
    var product by remember { mutableStateOf<ProductDetails?>(null) }
    var highlights by remember { mutableStateOf(emptyList<ua.chudo.shared.auth.ProductHighlight>()) }
    LaunchedEffect(urlKey, barcode, scanned, product?.id) {
        val current = product ?: return@LaunchedEffect
        if (graph.auth.hasHighlights) {
            try {
                highlights = graph.auth.productHighlights(scanned ?: barcode, current.article)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                highlights = emptyList()
            }
        }
    }
    var error by remember { mutableStateOf<String?>(null) }
    var shops by remember { mutableStateOf<List<ShopAvailability>?>(null) }
    var shopsError by remember { mutableStateOf(false) }
    var remembered by remember { mutableStateOf(barcode != null && graph.prefs.rememberedProduct(barcode) == urlKey) }
    var pickRegion by remember { mutableStateOf(false) }
    var attempt by remember { mutableStateOf(0) }

    // Збережена картка без мережі: коли саме її збережено.
    var savedAt by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(urlKey, attempt) {
        error = null
        try {
            val loaded = graph.repo.detailsLoaded(urlKey)
            val p = loaded.value
            product = p
            savedAt = loaded.savedAt
            graph.prefs.addToHistory(HistoryItem(p.urlKey, p.name, p.article, p.images.firstOrNull()))
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            error = if (e.isNetworkFailure()) "Немає мережі, а цей товар на телефоні ще не відкривали. Знайдіть його в залишках магазину або спробуйте з інтернетом." else e.uiMessage()
        }
    }
    val employee = LocalEmployee.current
    var net by remember { mutableStateOf<ua.chudo.shared.data.NetAvailability?>(null) }
    var printing by remember { mutableStateOf(false) }
    // Залишки 1С: один запит за штрихкодом (без нього — за артикулом із сайту).
    LaunchedEffect(product?.id) {
        val p = product ?: return@LaunchedEffect
        if (employee == null || !graph.stock.available) return@LaunchedEffect
        val bc = scanned ?: barcode
        net = optional { bc?.let { graph.stock.byBarcode(employee.shopId, it) } }
            ?: p.article?.let { a -> optional { graph.stock.byArticle(employee.shopId, a) } }
    }
    LaunchedEffect(product?.id, region.code, savedAt) {
        val p = product ?: return@LaunchedEffect
        shops = null; shopsError = false
        runCatching { graph.repo.shops(p.id, region.code) }.onSuccess { shops = it }.onFailure { shopsError = true }
    }

    val c = MaterialTheme.colorScheme
    val seesNetwork = employee != null && NetworkAvailability.seesNetwork(employee)
    Column(if (embedded) Modifier.fillMaxSize().background(c.background) else Modifier.fillMaxSize().background(c.background).safeDrawingPadding()) {
        // Верхня панель як на Android: «Назад», праворуч «На сайті» і «Сканувати».
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!embedded) IconButton(onClick = { nav.back() }, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(Res.drawable.ic_redesign_chevron_left), "Назад", Modifier.size(24.dp), tint = c.onSurfaceVariant)
            }
            Spacer(Modifier.weight(1f))
            product?.let { p ->
                IconButton(onClick = { openUrl(Core.productUrl(p.urlKey, p.urlSuffix)) }, modifier = Modifier.size(48.dp)) {
                    Icon(painterResource(Res.drawable.ic_redesign_external_link), "На сайті", Modifier.size(20.dp), tint = c.onSurfaceVariant)
                }
            }
            if (!embedded) IconButton(onClick = { nav.go(Screen.Scan) }, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(Res.drawable.ic_redesign_scan_barcode), "Сканувати", Modifier.size(20.dp), tint = c.onSurfaceVariant)
            }
        }
        val p = product
        when {
            error != null -> Message(Icons.Rounded.SearchOff, "Не вдалося завантажити товар", error!!, "Спробувати ще" to { attempt++ })
            p == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else -> {
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = 4.dp)) {
                    item { OfflineBanner() }
                    savedAt?.let { at ->
                        item { Text("Збережена картка від ${ua.chudo.shared.formatDateTime(at)} — ціна й наявність на сайті могли змінитися.", Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall) }
                    }
                    // Галерея на всю ширину зі знижкою й «Новинка».
                    item { ProductGallery(p.images, p.price?.discountPercent ?: 0.0, highlights.any { it.kind == "new" }) }
                    item {
                        Column(Modifier.fillMaxWidth().background(c.surface).padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 16.dp)) {
                            p.categories.lastOrNull()?.let { Text(it, Modifier.padding(bottom = 6.dp), fontSize = 12.sp, color = c.onSurfaceVariant) }
                            Text(p.name, fontSize = 18.sp, lineHeight = 23.4.sp, fontWeight = FontWeight.SemiBold)
                            ProductCodes(p.article, scanned ?: barcode ?: net?.barcode, net?.item?.code)
                            ProductPrice(p)
                            highlights.firstOrNull { it.kind == "promo" }?.let { promo -> Text(promo.label, Modifier.padding(top = 4.dp), fontSize = 13.sp, color = c.error) }
                        }
                        HorizontalDivider(color = c.outlineVariant)
                    }
                    val own = net?.own
                    if (own != null) item { OwnStockCard(own, Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) }
                    else item { SiteAvailability(p.stock) }
                    if (seesNetwork) net?.let { n -> item { Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { CityStores(n, employee!!.shop) } } }
                    if (barcode != null && !remembered) item {
                        Surface(Modifier.padding(horizontal = 16.dp).padding(top = 14.dp), shape = RoundedCornerShape(20.dp), color = c.primaryContainer) {
                            Column(Modifier.padding(16.dp)) {
                                Text("Це той товар?", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                                Text("Штрихкод $barcode знайшли через відкриту базу. Запам'ятай — наступного разу товар відкриється одразу.", Modifier.padding(top = 4.dp), fontSize = 14.sp, lineHeight = 20.sp, color = c.onSurfaceVariant)
                                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    AppButton(onClick = { graph.prefs.rememberBarcode(barcode, p.urlKey); remembered = true }) { Text("Запам'ятати") }
                                    AppOutlinedButton(onClick = { remembered = true }) { Text("Ні") }
                                }
                            }
                        }
                    }
                    // Наявність у магазинах міста — лише тим, хто бачить залишки мережі (як на Android).
                    if (seesNetwork) {
                        item {
                            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("Наявність за даними сайту", Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.onSurfaceVariant)
                                AppAssistChip(onClick = { pickRegion = true }, label = { Text(region.name) }, leadingIcon = { Icon(Icons.Rounded.LocationOn, null, Modifier.size(18.dp)) })
                            }
                        }
                        val list = shops
                        when {
                            shopsError -> item { Text(if (!ua.chudo.shared.data.deviceOnline() || savedAt != null) "Без мережі наявність у магазинах міста недоступна." else "Не вдалося завантажити наявність.", Modifier.padding(horizontal = 16.dp), color = c.error) }
                            list == null -> item { CircularProgressIndicator(Modifier.padding(16.dp).size(28.dp)) }
                            list.isEmpty() -> item { Text("У цьому місті магазинів не знайдено.", Modifier.padding(horizontal = 16.dp)) }
                            else -> items(list.sortedByDescending { it.available }) { s ->
                                Row(Modifier.fillMaxWidth().background(c.surface).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(10.dp).background(if (s.available) InStockGreen else OutOfStockGrey, CircleShape))
                                    Spacer(Modifier.width(10.dp))
                                    Text(s.address, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                    Text(if (s.available) "є" else "немає", color = if (s.available) InStockGreen else OutOfStockGrey, style = MaterialTheme.typography.bodySmall)
                                }
                                HorizontalDivider(color = c.outlineVariant)
                            }
                        }
                    }
                    if (p.description.isNotBlank()) item { ProductDescription(p.description) }
                    item {
                        Text(
                            listOfNotNull("Ціна й опис — із сайту мережі.", net?.let { graph.stock.stamp(it.updatedAt) }?.let { "$it." }).joinToString(" "),
                            Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp), fontSize = 12.sp, color = c.onSurfaceVariant,
                        )
                    }
                }
                // Дії внизу, як на Android: «У кошик» і «Друкувати цінник».
                Column(Modifier.fillMaxWidth().background(c.surface)) {
                    HorizontalDivider(color = c.outlineVariant)
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            onClick = { graph.cart.add(scanned ?: barcode ?: net?.barcode ?: "site:${p.urlKey}"); nav.go(Screen.Cart) },
                            modifier = Modifier.weight(1f).height(ButtonHeight), shape = RoundedCornerShape(50), color = c.primaryContainer, contentColor = c.onPrimaryContainer,
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                                Icon(painterResource(Res.drawable.ic_redesign_shopping_cart), null, Modifier.size(22.dp))
                                Text("У кошик", style = MaterialTheme.typography.titleMedium)
                            }
                        }
                        Surface(onClick = { printing = true }, modifier = Modifier.weight(1.4f).height(ButtonHeight), shape = RoundedCornerShape(50), color = c.primary, contentColor = c.onPrimary) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                                Icon(painterResource(Res.drawable.ic_redesign_printer), null, Modifier.size(22.dp))
                                Text("Друкувати цінник", style = MaterialTheme.typography.titleMedium, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
    if (pickRegion) RegionPicker(region.code, onPick = { graph.prefs.setRegion(it); pickRegion = false }, onDismiss = { pickRegion = false })
    val printed = product
    if (printing && printed != null) PrintSheet(listOf(productTag(printed, net, scanned ?: barcode)), onDismiss = { printing = false })
}

/** Дані цінника з картки: сайт (назва, ціна) + 1С (штрихкод, код, артикул) — як TagData на Android. */
fun productTag(p: ProductDetails, net: ua.chudo.shared.data.NetAvailability?, barcode: String?): ua.chudo.shared.print.PriceTag =
    ua.chudo.shared.print.TagData.merge(
        ua.chudo.shared.print.TagData.Site(p.name, p.article, p.price?.finalPrice, p.price?.regularPrice),
        net?.let { ua.chudo.shared.print.TagData.OneC(it.barcode, it.item.name, it.item.code, it.item.article) },
        barcode,
    )

// ---------- Профиль ----------

@Composable
fun ProfileScreen(employee: Employee, nav: Navigator) {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var changePassword by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }
    val theme by graph.prefs.theme.collectAsStateWithLifecycle()
    val c = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().background(c.background).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Профіль", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.headlineMedium)
        // Хто я — як на Android: ініціали, ім'я, посада, магазин, телефон.
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = c.surface) {
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(60.dp).background(c.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                    Text(
                        employee.name.split(" ").filter(String::isNotBlank).take(2).joinToString("") { it.take(1).uppercase() },
                        fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = c.onPrimaryContainer,
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(employee.name, fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val role = listOfNotNull(employee.jobTitle?.title, "Адмін магазину".takeIf { employee.admin }, "Адмін мережі".takeIf { employee.superAdmin }).joinToString(" · ")
                    if (role.isNotBlank()) Text(role, fontSize = 16.sp, color = c.onPrimaryContainer, fontWeight = FontWeight.Medium, maxLines = 2)
                    employee.shop.ifBlank { graph.prefs.allRegions.firstOrNull { it.code == employee.region }?.name.orEmpty() }.takeIf(String::isNotBlank)?.let {
                        Text(it, fontSize = 16.sp, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (employee.phone.isNotBlank()) Text(formatPhone(employee.phone), fontSize = 16.sp, color = c.onSurfaceVariant)
                }
            }
        }
        ProfileSection("Робота")
        ProfileGroup {
            ProfileRow(Res.drawable.ic_redesign_printer, "Принтери", "Brother магазину, тестовий цінник") { nav.go(Screen.Printers) }
            ProfileDivider()
            // Як на Android: адмін мережі — «Адміністрування мережі», адмін залишків — «Завантажити звіт 1С».
            // У вебі ці розділи — у вебадмінці (той самий вхід), відкриваємо її.
            if (employee.superAdmin) {
                ProfileRow(Res.drawable.ic_redesign_users, "Адміністрування мережі", "Магазини, співробітники, журнал") { openUrl(ADMIN_URL) }
                ProfileDivider()
            }
            if (employee.stockAdmin || employee.superAdmin) {
                ProfileRow(Res.drawable.ic_redesign_file_spreadsheet, "Завантажити звіт 1С", "«Ведомость по партиям», .xlsx") { openUrl(ADMIN_URL) }
                ProfileDivider()
            }
            if ((employee.admin || employee.superAdmin) && graph.auth.isSupabase) {
                ProfileRow(Res.drawable.ic_redesign_users, "Мій магазин", "Співробітники, запити") { nav.go(Screen.MyShop) }
                ProfileDivider()
            }
            ProfileRow(Res.drawable.ic_redesign_users, "Колектив магазину", "Хто є хто в магазині") { nav.go(Screen.Team) }
            ProfileDivider()
            ProfileRow(Res.drawable.ic_redesign_history, "Історія операцій", "Друк, замовлення, скани") { nav.go(Screen.History) }
            ProfileDivider()
            ProfileRow(Res.drawable.ic_redesign_store, "Планування магазину", "Де товар у магазині") { nav.go(Screen.Layout) }
        }
        ProfileSection("Застосунок")
        ProfileGroup {
            ProfileRow(Res.drawable.ic_redesign_settings, "Сканер і офлайн", "Звук, вібрація, залишки без інтернету") { nav.go(Screen.ScannerSettings) }
            ProfileDivider()
            ProfileRow(Res.drawable.ic_redesign_lock, "Змінити пароль", null) { changePassword = true }
        }
        ProfileSection("Тема")
        // Сегменти як на Android: висота кнопки, вибраний — тональний з галочкою.
        Row(Modifier.fillMaxWidth().height(ButtonHeight).clip(RoundedCornerShape(50)).border(1.dp, c.outline, RoundedCornerShape(50)).selectableGroup()) {
            ThemePreference.entries.forEachIndexed { i, mode ->
                val active = mode == theme
                if (i > 0) Box(Modifier.fillMaxHeight().width(1.dp).background(c.outline))
                Row(
                    Modifier.weight(1f).fillMaxHeight().background(if (active) c.primaryContainer else Color.Transparent)
                        .selectable(active, role = Role.Tab, onClick = { graph.prefs.setTheme(mode) }),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (active) Icon(painterResource(Res.drawable.ic_redesign_check), null, Modifier.padding(end = 6.dp).size(22.dp), tint = c.onPrimaryContainer)
                    Text(mode.title, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = if (active) c.onPrimaryContainer else c.onSurfaceVariant, maxLines = 1)
                }
            }
        }
        message?.let { Text(it, fontSize = 16.sp, color = c.onSurfaceVariant) }
        // «Вийти» — окремо й унизу, щоб не натиснути випадково.
        AppOutlinedButton(
            onClick = { confirmLogout = true }, modifier = Modifier.padding(top = 4.dp).fillMaxWidth(),
            shape = RoundedCornerShape(50), colors = ButtonDefaults.outlinedButtonColors(contentColor = c.error),
        ) {
            Icon(painterResource(Res.drawable.ic_redesign_log_out), null, Modifier.size(24.dp))
            Spacer(Modifier.width(8.dp))
            Text("Вийти", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
        Text("Магазин і місто змінює адміністратор.", Modifier.padding(bottom = 16.dp), fontSize = 15.sp, color = c.onSurfaceVariant)
    }
    if (changePassword) {
        var current by remember { mutableStateOf("") }
        var new by remember { mutableStateOf("") }
        var repeat by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        var busy by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!busy) changePassword = false },
            title = { Text("Змінити пароль") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PasswordField(current, "Поточний пароль") { current = it }
                    PasswordField(new, "Новий пароль") { new = it }
                    PasswordField(repeat, "Повтори пароль") { repeat = it }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    error = if (current.isEmpty()) "Введи поточний пароль." else passwordProblem(new, repeat)
                    if (error == null) {
                        busy = true
                        scope.launch {
                            try { graph.auth.changePassword(current, new); changePassword = false; message = "Пароль змінено." }
                            catch (e: CancellationException) { throw e }
                            catch (e: Exception) { error = e.authMessage() }
                            finally { busy = false }
                        }
                    }
                }) { Text("Зберегти") }
            },
            dismissButton = { TextButton(onClick = { changePassword = false }) { Text("Скасувати") } },
        )
    }
    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("Вийти з акаунта?") },
            text = { Text(formatPhone(employee.phone)) },
            confirmButton = { TextButton(onClick = { confirmLogout = false; graph.auth.signOut() }) { Text("Вийти") } },
            dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("Скасувати") } },
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun ActionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, danger: Boolean = false, onClick: () -> Unit) {
    val color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = color)
        Spacer(Modifier.width(14.dp))
        Text(label, color = color)
    }
}

@Composable
private fun ProfileSection(label: String) {
    Text(label, Modifier.padding(start = 4.dp, top = 8.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Група рядків — картка 16 dp, як на Android. */
@Composable
private fun ProfileGroup(content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) { Column { content() } }
}

@Composable
private fun ProfileDivider() = HorizontalDivider(Modifier.padding(start = 76.dp), color = MaterialTheme.colorScheme.outlineVariant)

/** Рядок профілю як на Android: від 72 dp, значок у колі 44 dp, назва 18 sp, підпис 15 sp. */
@Composable
private fun ProfileRow(icon: org.jetbrains.compose.resources.DrawableResource, label: String, value: String?, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).background(c.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(24.dp), tint = c.onPrimaryContainer)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Medium)
            value?.let { Text(it, fontSize = 15.sp, lineHeight = 20.sp, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        Icon(painterResource(Res.drawable.ic_redesign_chevron_right), null, Modifier.size(24.dp), tint = c.onSurfaceVariant)
    }
}

/** Вебадмінка (залишки мережі, співробітники, журнал) — той самий вхід, що й у застосунку. */
const val ADMIN_URL = "https://nikifor3663636.github.io/chudoskan/stock/"
