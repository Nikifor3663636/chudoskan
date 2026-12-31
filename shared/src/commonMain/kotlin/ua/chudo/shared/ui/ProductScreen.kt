package ua.chudo.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.auth.ProductHighlight
import ua.chudo.shared.core.Core
import ua.chudo.shared.core.ProductDetails
import ua.chudo.shared.core.ShopAvailability
import ua.chudo.shared.data.HistoryItem
import ua.chudo.shared.data.Loaded
import ua.chudo.shared.data.NetAvailability
import ua.chudo.shared.data.NetworkAvailability
import ua.chudo.shared.data.instantThenFresh
import ua.chudo.shared.data.isNetworkFailure
import ua.chudo.shared.formatDateTime
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_chevron_left
import ua.chudo.shared.res.ic_redesign_external_link
import ua.chudo.shared.res.ic_redesign_scan_barcode
import ua.chudo.shared.openUrl

// Картка товару — 1:1 з Android 3.3.28 (ui/product/ProductScreen.kt).

/** Скільки цього товару вже в кошику: «Додано до кошика» або «У кошику N шт». */
fun cartMessage(units: Int): String = if (units > 1) "У кошику $units шт" else "Додано до кошика"

@Composable
fun ProductScreen(urlKey: String, barcode: String?, nav: Navigator, scanned: String? = null, embedded: Boolean = false) {
    val graph = LocalGraph.current
    val employee = LocalEmployee.current
    val region by graph.prefs.region.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var product by remember { mutableStateOf<ProductDetails?>(null) }
    var error by remember { mutableStateOf<UiError?>(null) }
    var attempt by remember { mutableStateOf(0) }
    // Збережена картка без мережі: коли саме її збережено.
    var savedAt by remember { mutableStateOf<Long?>(null) }
    var highlights by remember { mutableStateOf(emptyList<ProductHighlight>()) }
    var net by remember { mutableStateOf<NetAvailability?>(null) }
    var shops by remember { mutableStateOf<List<ShopAvailability>?>(null) }
    var shopsError by remember { mutableStateOf<UiError?>(null) }
    var shopsAttempt by remember { mutableStateOf(0) }
    var remembered by remember { mutableStateOf(barcode != null && graph.prefs.rememberedProduct(barcode) == urlKey) }
    var pickRegion by remember { mutableStateOf(false) }
    var similar by remember(urlKey) { mutableStateOf(emptyList<ua.chudo.shared.core.ProductSummary>()) }
    var printing by remember { mutableStateOf(false) }

    var refreshing by remember { mutableStateOf(true) }
    LaunchedEffect(urlKey, attempt) {
        error = null
        refreshing = true
        try {
            // Картка — одразу з того, що вже є на телефоні; залишки, ціни й магазини питаємо одночасно з сайтом, а не після нього.
            val loaded = instantThenFresh(
                saved = { if (product == null) graph.repo.savedDetails(urlKey)?.let { Loaded(it) } else null },
                show = { product = it.value },
            ) { graph.repo.detailsLoaded(urlKey) }
            product = loaded.value
            savedAt = loaded.savedAt
            loaded.value.let { p -> graph.prefs.addToHistory(HistoryItem(p.urlKey, p.name, p.article, p.images.firstOrNull(), ua.chudo.shared.data.Cart.kop(p.price?.finalPrice), p.id, p.labels, p.price?.discountPercent ?: 0.0)) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Товару на сайті вже немає — збереженої картки не лишаємо.
            if (e is ua.chudo.shared.core.CoreException && "не найден" in e.message.orEmpty()) product = null
            error = if (e.isNetworkFailure()) {
                UiError("Немає інтернету", "Немає мережі, а цей товар на телефоні ще не відкривали. Знайдіть його в залишках магазину або спробуйте з інтернетом.")
            } else e.toUiError()
        }
        refreshing = false
    }
    LaunchedEffect(product?.id) {
        val p = product ?: return@LaunchedEffect
        if (graph.auth.hasHighlights) highlights = optional { graph.auth.productHighlights(scanned ?: barcode, p.article) }.orEmpty()
    }
    var stockLoading by remember(urlKey) { mutableStateOf(true) }
    // Залишки 1С: один запит за штрихкодом (без нього — за артикулом із сайту).
    LaunchedEffect(product?.id) {
        val p = product ?: return@LaunchedEffect
        if (employee == null || !graph.stock.available) return@LaunchedEffect
        val bc = scanned ?: barcode
        net = optional { bc?.let { graph.stock.byBarcode(employee.shopId, it) } }
            ?: p.article?.let { a -> optional { graph.stock.byArticle(employee.shopId, a) } }
            // На складах немає — довідник номенклатури: цінник і кошик усе одно отримають штрихкод і код BOC.
            ?: p.article?.let { a -> optional { graph.stock.knownByArticle(employee.shopId, a) } }
        stockLoading = false
    }
    // Ціна магазину (роздрібна 1С) — за кодом BOC із залишків чи довідника.
    var storePrice by remember(urlKey) { mutableStateOf<Double?>(null) }
    val code1C = net?.item?.code?.ifBlank { null }
    LaunchedEffect(code1C) { storePrice = code1C?.let { c -> optional { graph.stock.storePrice(c) } } }
    // Ціна інтернет-магазину з 1С («Розничная И»); немає — ціна з сайту.
    var onlinePrice by remember(urlKey) { mutableStateOf<Double?>(null) }
    LaunchedEffect(code1C) { onlinePrice = code1C?.let { c -> optional { graph.stock.onlinePrice(c) } } }
    // «Схожі товари» — з тієї ж категорії сайту; не вдалось — блоку просто немає.
    // Категорію знає лише повна картка — у показаній зі списку її ще немає.
    LaunchedEffect(product?.id, product?.similarUid) {
        val p = product ?: return@LaunchedEffect
        if (!embedded) similar = optional { graph.repo.similar(p) }.orEmpty()
    }
    LaunchedEffect(product?.id, region.code, shopsAttempt) {
        val p = product ?: return@LaunchedEffect
        shops = null; shopsError = null
        try {
            shops = graph.repo.shops(p.id, region.code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            shopsError = e.toUiError()
        }
    }

    val m = Mine.colors
    val p = product
    val url = Core.productUrl(p?.urlKey ?: urlKey, p?.urlSuffix ?: ".html")
    val seesNetwork = employee != null && NetworkAvailability.seesNetwork(employee)
    // Гортання сусідніх товарів того списку, з якого відкрили картку (свайп, як на Android).
    val browseAt = remember(urlKey, barcode, scanned) { if (embedded) -1 else ProductBrowse.indexOf(urlKey, listOf(barcode, scanned)) }
    fun go(offset: Int): (() -> Unit)? = ProductBrowse.neighbor(browseAt, offset)?.let { ref -> { scope.launch { nav.openNeighbor(graph, ref) } } }
    val previous = go(-1)
    val next = go(1)
    Box(Modifier.fillMaxSize().background(m.bg)) {
        Column(if (embedded) Modifier.fillMaxSize() else Modifier.fillMaxSize().safeDrawingPadding()) {
            // Верхня панель: «Назад», праворуч «Відкрити на сайті» і «Сканувати».
            Row(Modifier.fillMaxWidth().background(m.bg).height(64.dp).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!embedded) ProductIconButton(Res.drawable.ic_redesign_chevron_left, "Назад", { nav.back() }, 24)
                Spacer(Modifier.weight(1f))
                ProductIconButton(Res.drawable.ic_redesign_external_link, "Відкрити на сайті", { openUrl(url) })
                if (!embedded) ProductIconButton(Res.drawable.ic_redesign_scan_barcode, "Сканувати", { nav.go(Screen.Scan) })
            }
            Box(Modifier.weight(1f)) {
                when {
                    p == null && error != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        ErrorState(error!!, url) { attempt++ }
                    }
                    p == null -> ProductSkeleton()
                    else -> LazyColumn(Modifier.fillMaxSize().background(m.bg).swipeProducts(previous, next), contentPadding = PaddingValues(bottom = 4.dp)) {
                        item { OfflineBanner() }
                        if (error != null) item { StaleNote("Сайт не відповів — ціна й наявність на сайті могли змінитися.") { attempt++ } }
                        savedAt?.let { at ->
                            item { Text("Збережена картка від ${formatDateTime(at)} — ціна й наявність на сайті могли змінитися.", Modifier.padding(16.dp), fontSize = 13.sp, color = m.textSecondary) }
                        }
                        item {
                            val badges = LocalSiteBadges.current
                            ProductGallery(
                                p.images, p.price?.discountPercent ?: 0.0, ua.chudo.shared.data.cardLabels(p.labels, highlights.any { it.kind == "new" }),
                                exclusive = badges.isExclusive(p.id), promo = badges.promo(p.id, p.price?.let { it.finalPrice < it.regularPrice } ?: false),
                                preorder = badges.isPreorder(p.id), preview = graph.repo.listedImage(p.urlKey),
                            )
                        }
                        item {
                            Column(Modifier.fillMaxWidth().padding(start = 16.dp, top = 14.dp, end = 16.dp)) {
                                visibleCategory(p.categories)?.let { Text(it, Modifier.padding(bottom = 4.dp), fontSize = 13.sp, color = m.textSecondary) }
                                Text(p.name, fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold, color = m.text)
                                ProductCodes(p.article)
                            }
                            val online = onlinePrice?.takeIf { it > 0 } ?: p.price?.finalPrice?.takeIf { it > 0 }
                            // Немає в наявності — ціни не пишемо (рішення власника 07.12); саме «немає» — один раз, у блоці наявності нижче.
                            if (!pricesHidden(net?.own, p.stock) && (storePrice != null || online != null || highlights.any { it.kind == "promo" })) GroupCard(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) { Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 16.dp)) {
                                // Ціна магазину (як на касі) і ціна інтернет-магазину (рішення власника 09.12; до того — лише магазину).
                                BothPrices(storePrice, online, Modifier.padding(top = 10.dp), p.price?.regularPrice)
                                highlights.firstOrNull { it.kind == "promo" }?.let { promo ->
                                    promoLines(promo.endsOn, promo.promoPrice, p.price?.finalPrice).forEach { line ->
                                        Text(line, Modifier.padding(top = 4.dp), fontSize = 13.sp, color = if (line.startsWith("Акція ·")) SiteColors.salePrice else m.textSecondary)
                                    }
                                }
                            }
                            }
                        }
                        net?.own?.let { qty -> item { ProductOwnStock(qty, p.stock == ua.chudo.shared.core.StockStatus.IN_STOCK, onlinePrice?.takeIf { it > 0 } ?: p.price?.finalPrice?.takeIf { it > 0 }, p.price?.regularPrice) } } ?: item { SiteAvailability(p.stock) }
                        if (seesNetwork) net?.let { av -> item { NetworkStores(av, employee!!.shop) } }
                        if (barcode != null && !remembered) item {
                            RememberCard(barcode, onYes = { graph.prefs.rememberBarcode(barcode, p.urlKey); remembered = true }, onNo = { remembered = true })
                        }
                        // Наявність у магазинах міста за даними сайту (✓/✗) — усім, як на сайті; кількості з 1С — лише свій магазин.
                        run {
                            item {
                                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("Наявність за даними сайту", Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = m.textSecondary)
                                    CityField(region.name) { pickRegion = true }
                                }
                            }
                            shopsSection(shops, shopsError, employee?.shop.orEmpty()) { shopsAttempt++ }
                        }
                        if (p.description.isNotBlank()) item { ProductDescription(p.description) }
                        if (p.specs.isNotEmpty()) item { SpecsSection(p.specs) }
                        if (similar.isNotEmpty()) item { SimilarSection(similar) { nav.go(Screen.Product(it, null)) } }
                        item { Spacer(Modifier.height(16.dp)) }
                    }
                }
                if (p != null) RefreshLine(refreshing, Modifier.align(Alignment.TopCenter))
            }
            if (p != null) {
                val cartCode = scanned ?: barcode ?: net?.barcode
                val labels by graph.tags.items.collectAsState()
                val labelCopies by graph.tags.copies.collectAsState()
                val av = net
                ProductActions(tag = productTagText(labels.any { it.barcode == av?.barcode }, labelCopies[av?.barcode] ?: 1, av != null, stockLoading), onTag = av?.let { {
                    if (!graph.tags.add(TagCandidate(it.barcode, it.item.name, it.item.code, it.item.article))) graph.tags.addCopy(it.barcode)
                } }, onPrint = {
                    // Цінник — з ціною магазину: якщо її ще не дочитали, дочитуємо (вона в кеші — миттєво).
                    scope.launch {
                        if (storePrice == null) code1C?.let { c -> storePrice = optional { graph.stock.storePrice(c) } }
                        printing = true
                    }
                }, onCart = {
                    graph.cart.addProduct(p, cartCode, net)
                    val units = graph.cart.lines.value.firstOrNull { it.urlKey == p.urlKey || it.barcode == cartCode }?.qty ?: 1
                    scope.launch {
                        snackbar.currentSnackbarData?.dismiss()
                        snackbar.showSnackbar(cartMessage(units))
                    }
                })
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 16.dp, bottom = 76.dp))
    }
    if (pickRegion) RegionPicker(region.code, onPick = { graph.prefs.setRegion(it); pickRegion = false }, onDismiss = { pickRegion = false })
    val printed = product
    if (printing && printed != null) {
        PrintSheet(listOf(productTag(printed, net, scanned ?: barcode, storePrice)), onDismiss = { printing = false }, onDone = { msg ->
            scope.launch { snackbar.showSnackbar(msg) }
        })
    }
}

@Composable
private fun ProductIconButton(icon: DrawableResource, label: String, onClick: () -> Unit, @Suppress("UNUSED_PARAMETER") iconSize: Int = 20) = RoundButton(icon, label, onClick)
