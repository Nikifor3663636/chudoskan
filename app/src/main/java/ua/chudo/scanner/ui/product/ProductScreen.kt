package ua.chudo.scanner.ui.product

import androidx.compose.foundation.lazy.itemsIndexed
import ua.chudo.scanner.ui.common.*
import android.content.ClipData
import androidx.annotation.DrawableRes
import androidx.compose.foundation.border
import androidx.compose.material3.IconButton
import androidx.compose.ui.res.painterResource
import ua.chudo.scanner.R
import ua.chudo.scanner.ui.stock.seesNetworkStock
import ua.chudo.scanner.ui.stock.qtyText
import ua.chudo.scanner.ui.theme.CodeStyle
import ua.chudo.scanner.ui.theme.PriceStyle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.launch
import ua.chudo.scanner.chudoApp
import ua.chudo.scanner.data.Backend
import ua.chudo.scanner.data.HighlightKind
import ua.chudo.scanner.data.ProductHighlight
import ua.chudo.scanner.data.ProductHighlights
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToLong
import ua.chudo.scanner.data.Employee
import ua.chudo.scanner.data.NetAvailability
import ua.chudo.scanner.data.StockItem
import ua.chudo.scanner.data.StoreQty
import ua.chudo.scanner.print.TagData
import ua.chudo.scanner.print.TagSource
import ua.chudo.scanner.ui.common.ErrorState
import ua.chudo.scanner.ui.common.MineButton
import ua.chudo.scanner.ui.common.MineTone
import ua.chudo.scanner.ui.common.ProductImage
import ua.chudo.scanner.ui.common.RefreshLine
import ua.chudo.scanner.ui.common.RegionPickerSheet
import ua.chudo.scanner.ui.common.Shimmer
import ua.chudo.scanner.ui.common.StaleNote
import ua.chudo.scanner.ui.common.openMap
import ua.chudo.scanner.ui.common.openUrl
import ua.chudo.scanner.ui.common.shopsOfCity
import ua.chudo.scanner.ui.print.PrintSheet
import ua.chudo.scanner.ui.theme.Mine
import uniffi.chudo_core.Lang
import uniffi.chudo_core.ProductDetails
import uniffi.chudo_core.ShopAvailability
import uniffi.chudo_core.StockStatus
import uniffi.chudo_core.productUrl

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductScreen(
    employee: Employee,
    onBack: () -> Unit,
    onScan: () -> Unit,
    openPrint: Boolean = false,
    onPreviousProduct: (() -> Unit)? = null,
    onNextProduct: (() -> Unit)? = null,
    tabletModel: ProductViewModel? = null,
    /** Відкрити інший товар (із «Схожі товари»); `null` — блок не показуємо. */
    onOpenProduct: ((String) -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val app = ctx.chudoApp
    val vm: ProductViewModel = tabletModel ?: viewModel(factory = viewModelFactory {
        initializer { ProductViewModel(app.repository, app.prefs, createSavedStateHandle()) }
    })
    val s by vm.state.collectAsStateWithLifecycle()
    val region by app.prefs.region.collectAsStateWithLifecycle()
    var showRegions by rememberSaveable { mutableStateOf(false) }
    var printSheet by rememberSaveable { mutableStateOf(openPrint) }
    var inlinePrinting by remember { mutableStateOf(false) }
    var own by remember { mutableStateOf<StockItem?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val p = s.product
    val url = productUrl(Lang.UA, p?.urlKey ?: vm.urlKey, p?.urlSuffix ?: ".html")

    var highlights by remember(p?.id) { mutableStateOf(emptyList<ProductHighlight>()) }
    LaunchedEffect(p?.id, s.refreshing, employee.uid) {
        if (Backend.isSupabase && p != null && !s.refreshing) {
            try {
                highlights = ProductHighlights.forProduct(vm.highlightBarcode, p.article)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                highlights = emptyList()
            }
        }
    }
    var net by remember { mutableStateOf<NetAvailability?>(null) }
    // «Схожі товари» — з тієї ж категорії сайту; не вдалось — блоку просто немає.
    var similar by remember(p?.id) { mutableStateOf<List<uniffi.chudo_core.ProductSummary>>(emptyList()) }
    // Категорію знає лише повна картка — у показаній зі списку її ще немає.
    LaunchedEffect(p?.id, p?.similarUid, onOpenProduct != null) {
        if (p != null && onOpenProduct != null) similar = runCatching { app.repository.similar(p) }.getOrDefault(emptyList())
    }
    /** Штрихкод, код 1С і артикул для цінника ще шукаємо — друк чекає, щоб цінник був повний. */
    var tagLoading by remember(p?.id) { mutableStateOf(true) }
    var storePrice by remember(p?.id) { mutableStateOf<Double?>(null) }
    var onlinePrice by remember(p?.id) { mutableStateOf<Double?>(null) }
    // Залишки мережі: ОДНЕ читання stock/{штрихкод}; без інтернету — збережені на телефоні; без скану — за артикулом.
    // Немає даних — як раніше: залишок свого магазину з shops/{shopId}/stock у списку наявності сайту.
    LaunchedEffect(p?.id) {
        if (p == null) return@LaunchedEffect
        net = TagSource.find(
            vm.highlightBarcode, p.article, NetAvailability::barcode,
            live = { app.networkLookup.byBarcode(employee.shopId, it) },
            offline = { app.offlineStock.byBarcode(employee, it) },
            // На складах немає — довідник номенклатури: цінник усе одно отримає штрихкод і код BOC.
            byArticle = { a -> app.networkLookup.byArticle(employee.shopId, a).ifEmpty { app.networkLookup.knownByArticle(employee.shopId, a) } },
        )
        if (net == null) own = runCatching { app.shopStock.find(employee.shopId, p.article, listOfNotNull(vm.barcode)) }.getOrNull()
        // Ціна магазину (роздрібна 1С) — за кодом BOC з залишків чи довідника; без інтернету — з копії на телефоні.
        // Друк чекає й на неї: на цінник іде ціна магазину, а не сайту.
        storePrice = net?.item?.code?.ifBlank { null }?.let { c ->
            try { app.networkLookup.storePrice(c) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
        }
        tagLoading = false
        // Ціна інтернет-магазину з 1С («Розничная И»); без інтернету — з копії на телефоні. Немає — ціна з сайту.
        onlinePrice = net?.item?.code?.ifBlank { null }?.let { c ->
            try { app.networkLookup.onlinePrice(c) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
        }
    }

    fun printTag(product: ProductDetails) = TagData.merge(
        TagData.Site(product.name, product.article, product.price?.finalPrice, product.price?.regularPrice),
        net?.let { TagData.OneC(it.barcode, it.item.name, it.item.code, it.item.article) },
        vm.highlightBarcode ?: own?.barcode,
        storePrice,
    )
    fun printed(product: ProductDetails, message: String) {
        app.prefs.addActivity(employee, ua.chudo.scanner.data.ActivityKind.PRINT, message, product.name)
        scope.launch { snackbar.showSnackbar(message) }
    }

    Box(Modifier.fillMaxSize().background(Mine.colors.bg)) {
        Column(Modifier.fillMaxSize()) {
            TopBar(onBack, onShare = { ctx.openUrl(url) }, onScan = onScan)
            if (p != null && s.error != null) StaleNote("Сайт не відповів — ціна й наявність на сайті могли змінитися.") { vm.load() }
            PullToRefreshBox(isRefreshing = s.refreshing, onRefresh = { vm.load(refresh = true) }, modifier = Modifier.weight(1f)) {
                when {
                    s.loading -> ProductSkeleton()
                    p == null -> s.error?.let { ErrorState(it, url, { vm.load() }, Modifier.align(Alignment.Center)) }
                    else -> ProductPage(
                        p, s.shops, employee.shop, own, region.name, vm.barcode, s.barcodeToRemember,
                        onCity = { showRegions = true },
                        onRetryShops = vm::loadShops, onMap = ctx::openMap,
                        onRemember = vm::rememberBarcode, onForget = vm::dismissRemember, net = net, highlights = highlights,
                        storePrice = storePrice,
                        onlinePrice = onlinePrice,
                        onPreviousProduct = onPreviousProduct, onNextProduct = onNextProduct, tablet = tabletModel != null,
                        showNetwork = employee.seesNetworkStock,
                        similar = similar, onOpenProduct = onOpenProduct, preview = app.repository.listedImage(p.urlKey),
                        printBusy = inlinePrinting,
                        printPanel = if (tabletModel != null) ({
                            PrintSheet(
                                listOf(printTag(p)), onDismiss = {}, inline = true, preparing = tagLoading,
                                onBusy = { inlinePrinting = it }, onDone = { printed(p, it) },
                            )
                        }) else null,
                    )
                }
                if (p != null) RefreshLine(s.updating, Modifier.align(Alignment.TopCenter))
            }
            if (p != null && !s.loading) {
                val cartCode = vm.highlightBarcode ?: net?.barcode ?: own?.barcode
                val labels by app.labels.items.collectAsStateWithLifecycle()
                val labelCopies by app.labels.copies.collectAsStateWithLifecycle()
                val av = net
                ProductActions(tag = productTagText(labels.any { it.barcode == av?.barcode }, labelCopies[av?.barcode] ?: 1, av != null, tagLoading), onTag = av?.let { { app.labels.add(it) } }, onPrint = { printSheet = true }, onCart = {
                    app.cart.addProduct(p, cartCode, net)
                    val units = app.cart.lines.value.firstOrNull { it.urlKey == p.urlKey || it.barcode == cartCode }?.qty ?: 1
                    scope.launch {
                        snackbar.currentSnackbarData?.dismiss()
                        snackbar.showSnackbar(if (units > 1) "У кошику $units шт" else "Додано до кошика")
                    }
                })
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 76.dp))
    }

    val product = p
    if (printSheet && product != null) {
        PrintSheet(
            listOf(printTag(product)), onDismiss = { printSheet = false }, preparing = tagLoading, onDone = { printed(product, it) },
        )
    }

    if (showRegions) {
        RegionPickerSheet(
            regions = app.prefs.allRegions,
            selected = region.code,
            onPick = { app.prefs.setRegion(it.code); showRegions = false },
            onDismiss = { showRegions = false },
        )
    }
}

@Composable
internal fun TabletProduct(
    employee: Employee, key: String, barcode: String?, scanned: String?,
    onClose: () -> Unit, onScan: () -> Unit,
) {
    val app = LocalContext.current.chudoApp
    val owner = remember(employee.shopId, key, barcode, scanned) {
        object : ViewModelStoreOwner { override val viewModelStore = ViewModelStore() }
    }
    DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
    val model: ProductViewModel = viewModel(viewModelStoreOwner = owner, factory = viewModelFactory {
        initializer {
            ProductViewModel(app.repository, app.prefs, key, barcode, scanned)
        }
    })
    ProductScreen(employee, onBack = onClose, onScan = onScan, tabletModel = model)
}

/** Напис кнопки списку цінників у картці товару. */
internal fun productTagText(added: Boolean, copies: Int, known: Boolean, loading: Boolean): String = when {
    known && added -> "✓ У цінниках · $copies шт  +1"
    known || loading -> "+ До цінників"
    else -> "Немає в залишках"
}

/** Сторінка товару без ViewModel — для екрана й для знімків. */
@Composable
fun ProductPage(
    p: ProductDetails,
    shops: ShopsState,
    myShop: String,
    own: StockItem?,
    city: String,
    barcode: String?,
    toRemember: String? = null,
    onCity: () -> Unit = {},
    onRetryShops: () -> Unit = {},
    onMap: (String) -> Unit = {},
    onRemember: () -> Unit = {},
    onForget: () -> Unit = {},
    /** Залишки мережі з stock/{штрихкод}; `null` — даних немає, лише наявність із сайту. */
    net: NetAvailability? = null,
    highlights: List<ProductHighlight> = emptyList(),
    /** Ціна магазину (роздрібна 1С); `null` — немає, показуємо лише ціну сайту. */
    storePrice: Double? = null,
    /** Ціна інтернет-магазину з 1С («Розничная И»); `null` — беремо ціну з сайту. */
    onlinePrice: Double? = null,
    onPreviousProduct: (() -> Unit)? = null,
    onNextProduct: (() -> Unit)? = null,
    tablet: Boolean = false,
    printPanel: (@Composable () -> Unit)? = null,
    printBusy: Boolean = false,
    /** Залишки інших магазинів — лише адміну мережі / залишків ([seesNetworkStock]). */
    showNetwork: Boolean = true,
    similar: List<uniffi.chudo_core.ProductSummary> = emptyList(),
    onOpenProduct: ((String) -> Unit)? = null,
    /** Мале фото зі списку, з якого відкрили картку: видно, поки вантажиться велике. */
    preview: String? = null,
) {
    val swipe = if (onPreviousProduct != null || onNextProduct != null) {
        Modifier.pointerInput(onPreviousProduct, onNextProduct) {
            var distance = 0f
            detectHorizontalDragGestures(
                onDragStart = { distance = 0f },
                onDragEnd = {
                    if (distance < -64.dp.toPx()) onNextProduct?.invoke()
                    if (distance > 64.dp.toPx()) onPreviousProduct?.invoke()
                },
            ) { change, amount -> change.consume(); distance += amount }
        }
    } else Modifier
    val m = Mine.colors
    val new = highlights.any { it.kind == HighlightKind.NEW.key }
    val labels = ua.chudo.scanner.data.cardLabels(p.labels, new)
    val badges = LocalSiteBadges.current
    val exclusive = badges.isExclusive(p.id)
    val preorder = badges.isPreorder(p.id)
    val brandPromo = badges.promo(p.id, p.price?.let { it.finalPrice < it.regularPrice } ?: false)
    val details: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier.padding(start = H, top = 14.dp, end = H, bottom = 4.dp)) {
            visibleCategory(p.categories)?.let {
                Text(it, Modifier.padding(bottom = 6.dp), fontSize = 13.sp, color = m.textSecondary)
            }
            Text(p.name, fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold, color = m.text)
            ProductCodes(p.article)
            val promoLine = highlights.firstOrNull { it.kind == HighlightKind.PROMO.key }
            val hidden = pricesHidden(net?.own ?: own?.qty, p.stock)
            val online = onlinePrice?.takeIf { it > 0 } ?: p.price?.finalPrice?.takeIf { it > 0 }
            // Немає в наявності — ціни не пишемо (рішення власника 07.12); саме «немає» — один раз, у блоці наявності нижче.
            if (!hidden && (storePrice != null || online != null || promoLine != null)) GroupCard(Modifier.padding(top = 12.dp)) { Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                // Ціна магазину (як на касі) і ціна інтернет-магазину (рішення власника 09.12; до того — лише магазину).
                BothPrices(storePrice, online, regular = p.price?.regularPrice)
                promoLine?.let { promo ->
                    promo.endsOn?.let { end ->
                        Text("Акція діє до $end включно", Modifier.padding(top = 4.dp), fontSize = 13.sp, color = m.textSecondary)
                    }
                    val promoPrice = promo.promoPrice
                    if (promoPrice != null && promoPrice != p.price?.finalPrice) {
                        Text("Акція · ${productPrice(promoPrice)}", Modifier.padding(top = 4.dp), fontSize = 13.sp, color = SiteColors.salePrice)
                    }
                }
            } }
        }
    }
    val ownStock: @Composable (Double) -> Unit = { qty ->
        OwnStock(qty, p.stock == StockStatus.IN_STOCK, onlinePrice?.takeIf { it > 0 } ?: p.price?.finalPrice?.takeIf { it > 0 }, p.price?.regularPrice)
    }
    LazyColumn(
        Modifier.fillMaxSize().background(m.bg),
        userScrollEnabled = !printBusy,
        contentPadding = if (tablet) PaddingValues(horizontal = 24.dp, vertical = 12.dp) else PaddingValues(bottom = 4.dp),
    ) {
        if (tablet) item {
            val shape = RoundedCornerShape(16.dp)
            BoxWithConstraints(Modifier.fillMaxWidth().clip(shape).border(1.dp, m.line, shape).background(m.card)) {
                if (maxWidth >= 490.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(150.dp).background(m.surface)) {
                            Gallery(p.images, p.price?.discountPercent ?: 0.0, labels, compact = true, exclusive = exclusive, promo = brandPromo, preorder = preorder, preview = preview)
                        }
                        details(Modifier.weight(1f))
                    }
                } else {
                    Column {
                        Gallery(p.images, p.price?.discountPercent ?: 0.0, labels, compact = true, exclusive = exclusive, promo = brandPromo, preorder = preorder, preview = preview)
                        details(Modifier.fillMaxWidth())
                    }
                }
            }
        } else {
            item { Gallery(p.images, p.price?.discountPercent ?: 0.0, labels, exclusive = exclusive, promo = brandPromo, preorder = preorder, preview = preview) }
            item { details(Modifier.fillMaxWidth().then(swipe)) }
        }
        if (printPanel != null) {
            item {
                val availability: @Composable () -> Unit = {
                    when {
                        net?.own != null -> ownStock(net.own)
                        own != null -> ownStock(own.qty)
                        else -> Availability(p.stock)
                    }
                    if (showNetwork) net?.let { NetworkStores(it, myShop) }
                }
                BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 16.dp)) {
                    if (maxWidth >= 608.dp) {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Column(Modifier.weight(1f)) { availability() }
                            Box(Modifier.width(300.dp)) { printPanel() }
                        }
                    } else Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column { availability() }
                        printPanel()
                    }
                }
            }
        } else {
            net?.own?.let { qty -> item { ownStock(qty) } }
                ?: own?.let { stock -> item { ownStock(stock.qty) } }
                ?: item { Availability(p.stock) }
            if (showNetwork) net?.let { av -> item { NetworkStores(av, myShop) } }
        }
        toRemember?.let { bc -> item { RememberCard(bc, onRemember, onForget) } }
        // Наявність у магазинах міста за даними сайту (✓/✗) — усім, як на сайті; кількості з 1С — окремо, лише свій магазин.
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = H, end = H, top = 20.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Наявність за даними сайту", Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = m.textSecondary)
                CityField(city, onCity)
            }
        }
        shopsSection(shops, myShop, own.takeUnless { net?.own != null }, onRetry = onRetryShops, onMap = onMap)
        if (p.description.isNotBlank()) item { Description(p.description) }
        if (p.specs.isNotEmpty()) item { SpecsSection(p.specs, H) }
        if (onOpenProduct != null && similar.isNotEmpty()) item { SimilarSection(similar, H, onOpenProduct) }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

private val H = 16.dp

@Composable
private fun TopBar(onBack: () -> Unit, onShare: () -> Unit, onScan: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Mine.colors.bg).statusBarsPadding().height(64.dp).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProductIconButton(R.drawable.ic_redesign_arrow_left, "Назад", onBack)
        Spacer(Modifier.weight(1f))
        ProductIconButton(R.drawable.ic_redesign_external_link, "Відкрити на сайті", onShare)
        ProductIconButton(R.drawable.ic_redesign_scan_barcode, "Сканувати", onScan)
    }
}

@Composable
private fun ProductIconButton(@DrawableRes icon: Int, label: String, onClick: () -> Unit, iconSize: Int = 20) {
    RoundButton(icon, label, onClick)
}

@Composable
private fun Gallery(
    images: List<String>, discount: Double, labels: List<ua.chudo.scanner.data.CardLabel>, compact: Boolean = false,
    exclusive: Boolean = false, promo: ua.chudo.scanner.data.BrandPromo? = null, preorder: Boolean = false,
    preview: String? = null,
) {
    val m = Mine.colors
    Box(
        if (compact) Modifier.fillMaxWidth().height(150.dp).background(m.surface)
        else Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(260.dp).clip(RoundedCornerShape(20.dp)).background(Color.White),
    ) {
        if (images.isEmpty()) {
            Icon(painterResource(R.drawable.ic_redesign_image), null, Modifier.align(Alignment.Center).size(28.dp), tint = m.textTertiary)
        } else {
            val pager = rememberPagerState { images.size }
            var fullScreenPage by rememberSaveable { mutableStateOf<Int?>(null) }
            fullScreenPage?.takeIf { it in images.indices }?.let { index ->
                PhotoViewer(images, index) { fullScreenPage = null }
            }
            HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                Box(Modifier.fillMaxSize().clickable(onClickLabel = "Відкрити фото") { fullScreenPage = page }, contentAlignment = Alignment.Center) {
                    ProductImage(images[page], Modifier.size(if (compact) 120.dp else 230.dp), preview = preview.takeIf { page == 0 })
                }
            }
            if (images.size > 1) {
                Row(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    repeat(images.size) { i ->
                        Box(Modifier.size(6.dp).background(if (i == pager.currentPage) m.text else m.outline, CircleShape))
                    }
                }
            }
        }
        // Мітки як на сайті («Новинка», «Хіт», «Акція») і відсоток знижки.
        Column(Modifier.padding(horizontal = 12.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            CardLabels(labels, small = compact, discount = discount, exclusive = exclusive, promo = promo, preorder = preorder)
        }
    }
}

@Composable
private fun Availability(stock: StockStatus) {
    val m = Mine.colors
    val label = when (stock) {
        StockStatus.IN_STOCK -> "В наявності"
        StockStatus.OUT_OF_STOCK -> "Немає в наявності"
        StockStatus.UNKNOWN -> "Наявність уточнюйте"
    }
    val (tone, ink) = when (stock) {
        StockStatus.IN_STOCK -> m.successTint to m.success
        StockStatus.OUT_OF_STOCK -> m.surface to m.textTertiary
        StockStatus.UNKNOWN -> m.warningTint to m.warningText
    }
    StockCard {
        Box(Modifier.size(56.dp).background(tone, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_redesign_package), null, Modifier.size(26.dp), tint = ink)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("За даними сайту", fontSize = 13.sp, color = m.textTertiary)
            Text(label, style = androidx.compose.material3.MaterialTheme.typography.titleMedium, color = m.text)
        }
    }
}

private fun productPrice(price: Double): String =
    NumberFormat.getCurrencyInstance(Locale.forLanguageTag("uk-UA")).apply {
        minimumFractionDigits = if ((price * 100).roundToLong() % 100 == 0L) 0 else 2
    }.format(price)

@Composable
private fun PriceBox(p: ProductDetails, siteLabel: Boolean = false) {
    val m = Mine.colors
    val price = p.price
    // Є ціна магазину — підписуємо, що велика ціна з інтернет-магазину.
    if (siteLabel) Text("Інтернет-магазин", Modifier.padding(top = 14.dp), fontSize = 12.sp, color = m.textTertiary)
    if (price == null) {
        Text("Ціна недоступна", Modifier.padding(top = if (siteLabel) 2.dp else 14.dp), fontSize = 16.sp, color = m.textSecondary)
        return
    }
    Row(
        Modifier.fillMaxWidth().padding(top = if (siteLabel) 2.dp else 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(productPrice(price.finalPrice), Modifier.alignByBaseline(), style = PriceStyle, color = m.text)
        if (price.regularPrice > price.finalPrice) {
            Text(productPrice(price.regularPrice), Modifier.alignByBaseline(), fontSize = 16.sp, color = m.textTertiary, textDecoration = TextDecoration.LineThrough)
            Text("−${productPrice(price.regularPrice - price.finalPrice)}", Modifier.alignByBaseline(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = m.onDanger)
        }
    }
}

/**
 * Ціни в картці ховаємо, коли товару немає в наявності: у своєму магазині за 1С,
 * а без залишків 1С — за даними сайту.
 */
internal fun pricesHidden(own: Double?, site: StockStatus): Boolean =
    if (own != null) own <= 0 else site == StockStatus.OUT_OF_STOCK

/** Розмір двох цін поруч: однаковий для обох, довша ціна — дрібніше, щоб вмістилась у половину картки. */
internal fun pairPriceSize(store: String, online: String): Int = when (maxOf(store.length, online.length)) {
    in 0..8 -> 28
    in 9..10 -> 24
    else -> 20
}

/** Дві ціни поруч (рішення власника 23.12): ліворуч — магазин, праворуч — інтернет-магазин; одна — на всю ширину. */
@Composable
internal fun BothPrices(store: Double?, online: Double?, modifier: Modifier = Modifier, regular: Double? = null) {
    val m = Mine.colors
    // Звичайна ціна сайту вища — акція: ціна червона, звичайна закреслена, як на сайті.
    val old = regular?.takeIf { online != null && it > online + 0.001 }?.let(::productPrice)
    if (store != null && online != null) {
        val left = productPrice(store)
        val right = productPrice(online)
        val size = pairPriceSize(left, right)
        Row(modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), verticalAlignment = Alignment.Top) {
            PriceCell("Ціна в магазині", left, size, FontWeight.ExtraBold, Modifier.weight(1f).padding(end = 12.dp))
            Box(Modifier.width(1.dp).fillMaxHeight().background(m.line))
            PriceCell("Інтернет-магазин", right, size, FontWeight.Bold, Modifier.weight(1f).padding(start = 16.dp), old)
        }
    } else if (store != null) PriceCell("Ціна в магазині", productPrice(store), 34, FontWeight.ExtraBold, modifier)
    else if (online != null) PriceCell("Інтернет-магазин", productPrice(online), 34, FontWeight.ExtraBold, modifier, old)
}

@Composable
private fun PriceCell(label: String, price: String, size: Int, weight: FontWeight, modifier: Modifier, old: String? = null) {
    Column(modifier) {
        Text(label, fontSize = 13.sp, color = Mine.colors.textSecondary)
        Text(price, Modifier.padding(top = 2.dp), fontSize = size.sp, lineHeight = (size + 6).sp, fontWeight = weight, color = if (old != null) SiteColors.salePrice else Mine.colors.text)
        if (old != null) Text(old, fontSize = 14.sp, lineHeight = 18.sp, color = Mine.colors.textTertiary, textDecoration = TextDecoration.LineThrough)
    }
}

@Composable
internal fun ProductActions(
    onPrint: () -> Unit, onCart: () -> Unit,
    /** «+ До цінників»: у список для друку разом; `null` у [onTag] — товару немає в залишках. */
    tag: String? = null, onTag: (() -> Unit)? = null,
) {
    val m = Mine.colors
    Surface(color = m.card, contentColor = m.text) {
        Column(Modifier.navigationBarsPadding()) {
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(m.outline))
            if (tag != null) Text(
                tag,
                Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 44.dp).clickable(enabled = onTag != null, role = androidx.compose.ui.semantics.Role.Button) { onTag?.invoke() }
                    .padding(vertical = 11.dp),
                fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (onTag != null) m.link else m.textTertiary,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Row(Modifier.fillMaxWidth().padding(start = H, end = H, top = if (tag != null) 2.dp else 10.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ProtoButton("У кошик", onCart, Modifier.weight(1f), icon = R.drawable.ic_redesign_shopping_cart, bg = m.fill, color = m.text)
                ProtoButton("Цінник", onPrint, Modifier.weight(1f), icon = R.drawable.ic_redesign_printer)
            }
        }
    }
}

/** Колір залишку: є — зелений, 1–2 — бурштиновий, 0 — сірий. */
internal enum class StockLevel { NONE, LOW, OK }

/** Підпис у картці «У вашому магазині»: просто «Є в наявності» або «Немає в наявності». */
internal fun ownStockText(level: StockLevel): String = if (level == StockLevel.NONE) "Немає в наявності" else "Є в наявності"

private fun stockLevel(quantity: Double) = when {
    quantity <= 0 -> StockLevel.NONE
    quantity <= 2 -> StockLevel.LOW
    else -> StockLevel.OK
}

/** Немає у своєму магазині, але є на сайті — дві колонки, як у цін: ліворуч магазин, праворуч інтернет-магазин. */
@Composable
private fun OnlyOnlineCard(online: Double?, regular: Double?) {
    val m = Mine.colors
    val old = regular?.takeIf { online != null && it > online + 0.001 }?.let(::productPrice)
    StockCard {
        Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("У вашому магазині", fontSize = 13.sp, color = m.textSecondary)
                Text(ownStockText(StockLevel.NONE), Modifier.padding(top = 2.dp), fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = m.textSecondary)
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(m.line))
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                if (online != null) PriceCell("Інтернет-магазин", productPrice(online), pairPriceSize("", productPrice(online)), FontWeight.Bold, Modifier, old)
                else Text("Інтернет-магазин", fontSize = 13.sp, color = m.textSecondary)
                Text(ownStockText(StockLevel.OK), Modifier.padding(top = 2.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = m.success)
            }
        }
    }
}

@Composable
private fun OwnStock(quantity: Double, onSite: Boolean = false, online: Double? = null, regular: Double? = null) {
    val m = Mine.colors
    val counts = ua.chudo.scanner.data.StockCounts.visible
    // Без кількості «мало» не показуємо — воно видає, скільки лишилося.
    val level = stockLevel(quantity).let { if (!counts && it == StockLevel.LOW) StockLevel.OK else it }
    // Немає — один напис, без «Ні» чи «0» поруч.
    if (level == StockLevel.NONE && onSite) return OnlyOnlineCard(online, regular)
    if (level == StockLevel.NONE) return StockCard {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(ownStockText(level), fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = m.textSecondary)
            Text("у вашому магазині", fontSize = 15.sp, color = m.textSecondary)
        }
    }
    val ink = if (level == StockLevel.LOW) m.warningText else m.success
    StockCard {
        // Як у прототипі: велике число кольором стану, під ним підпис і стан.
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(ua.chudo.scanner.data.stockBig(quantity, counts, ::qtyText), Modifier.alignByBaseline(), fontSize = 40.sp, lineHeight = 44.sp, fontWeight = FontWeight.ExtraBold, color = ink, maxLines = 1)
                Text(if (counts) "шт у вашому магазині" else "у вашому магазині", Modifier.alignByBaseline(), fontSize = 15.sp, color = m.textSecondary)
            }
            Text(ownStockText(level), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = ink)
        }
    }
}

/** Картка блоку наявності: 16 dp, відступи з боків — як у решти карток. */
@Composable
private fun StockCard(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    val m = Mine.colors
    Surface(
        Modifier.fillMaxWidth().padding(start = H, end = H, top = 12.dp), shape = RoundedCornerShape(16.dp),
        color = m.card, contentColor = m.text,
    ) {
        Row(
            Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically, content = content,
        )
    }
}

@Composable
private fun NetworkStores(net: NetAvailability, myShop: String) {
    val m = Mine.colors
    val total = qtyText(net.item.q.values.sum())
    var all by rememberSaveable(net.barcode) { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(start = H, end = H, top = 20.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(net.cityName?.let { shopsOfCity(it) } ?: "Залишки мережі", Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = m.textSecondary)
        Text(
            "Усі $total шт у мережі",
            Modifier.then(if (net.item.q.isNotEmpty()) Modifier.clickable { all = true } else Modifier),
            fontSize = 14.sp, fontWeight = FontWeight.Medium, color = m.link,
        )
    }
    if (all) ua.chudo.scanner.ui.stock.NetworkAvailabilityDialog(
        net.item, net.ownCode, myShop, net.item.name.ifBlank { net.barcode }, net.updatedAt,
    ) { all = false }
    val visible = net.city.take(3)
    if (visible.isEmpty()) return
    Surface(Modifier.fillMaxWidth().padding(horizontal = H), shape = RoundedCornerShape(16.dp), color = m.card, contentColor = m.text) {
        Column {
            visible.forEachIndexed { i, shop ->
                if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = m.line)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(shop.name, Modifier.weight(1f), fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = m.text)
                    val (tone, ink) = when (stockLevel(shop.qty)) {
                        StockLevel.OK -> m.successTint to m.success
                        StockLevel.LOW -> m.warningTint to m.warningText
                        StockLevel.NONE -> m.surface to m.textTertiary
                    }
                    Box(Modifier.height(28.dp).background(tone, RoundedCornerShape(50)).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                        Text(
                            if (shop.qty > 0) "${qtyText(shop.qty)} шт" else "немає",
                            fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = ink,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PhotoViewer(images: List<String>, index: Int, onClose: () -> Unit) {
    val pager = rememberPagerState(initialPage = index) { images.size }
    val scope = rememberCoroutineScope()
    var zoom by rememberSaveable(pager.currentPage) { mutableStateOf(false) }
    val background = Color(0xFF0C0D0F)
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(background).statusBarsPadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GalleryButton(R.drawable.ic_redesign_x, "Закрити фото", onClose)
                Text("${pager.currentPage + 1} з ${images.size}", color = Color.White, fontSize = 14.sp)
                GalleryButton(R.drawable.ic_redesign_zoom_in, if (zoom) "Зменшити" else "Збільшити", { zoom = !zoom }, zoom)
            }
            HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f)) { page ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ProductImage(images[page], Modifier.size(if (zoom) 380.dp else 300.dp))
                }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 34.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                images.forEachIndexed { page, url ->
                    val shape = RoundedCornerShape(12.dp)
                    Box(
                        Modifier.size(56.dp).clip(shape).clickable(onClickLabel = "Фото ${page + 1}") {
                            scope.launch { pager.animateScrollToPage(page) }
                        }.border(2.dp, if (page == pager.currentPage) Color.White else Color.Transparent, shape),
                    ) { ProductImage(url, Modifier.fillMaxSize()) }
                }
            }
        }
    }
}

@Composable
private fun GalleryButton(@DrawableRes icon: Int, label: String, onClick: () -> Unit, active: Boolean = false) {
    Surface(
        onClick = onClick, modifier = Modifier.size(44.dp), shape = CircleShape,
        color = if (active) Color.White else Color(0x9914161A),
        contentColor = if (active) Color(0xFF111111) else Color.White,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
    ) { Box(contentAlignment = Alignment.Center) { Icon(painterResource(icon), label, Modifier.size(20.dp)) } }
}

@Composable
private fun CityField(city: String, onClick: () -> Unit) {
    val m = Mine.colors
    Row(
        Modifier.clickable(onClickLabel = "Змінити місто", onClick = onClick),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(city, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = m.link)
        Icon(painterResource(R.drawable.ic_redesign_chevron_down), null, Modifier.size(16.dp), tint = m.link)
    }
}

/** Магазины города: зелёная галочка «є», серый крестик «немає». Свой магазин — первым и с количеством из 1С. */
private fun androidx.compose.foundation.lazy.LazyListScope.shopsSection(
    state: ShopsState,
    myShop: String,
    own: StockItem?,
    onRetry: () -> Unit,
    onMap: (String) -> Unit,
) {
    when (state) {
        ShopsState.Loading -> items(3) { Shimmer(Modifier.padding(horizontal = H, vertical = 6.dp).fillMaxWidth().height(36.dp)) }
        is ShopsState.Failed -> item {
            val m = Mine.colors
            Column(Modifier.padding(horizontal = H, vertical = 8.dp)) {
                Text(state.error.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = m.text)
                Text(state.error.hint, fontSize = 14.sp, color = m.textSecondary)
                MineButton("Оновити наявність", onRetry, Modifier.padding(top = 8.dp))
            }
        }
        is ShopsState.Loaded -> {
            val mine = state.shops.filter { it.address.equals(myShop, ignoreCase = true) }
            val shops = mine + state.shops.filterNot { it in mine }.sortedByDescending { it.available }
            if (shops.isEmpty()) {
                item { Text("У цьому місті немає даних про магазини.", Modifier.padding(horizontal = H, vertical = 8.dp), fontSize = 15.sp, color = Mine.colors.textSecondary) }
            } else {
                itemsIndexed(shops, key = { _, it -> it.address }) { i, shop ->
                    GroupItem(i, shops.size) { ShopRow(shop, mineQty = if (shop in mine) own?.qty?.toInt() else null, isMine = shop in mine) { onMap(shop.address) } }
                }
            }
        }
    }
}

@Composable
private fun ShopRow(shop: ShopAvailability, mineQty: Int?, isMine: Boolean, onClick: () -> Unit) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(shop.address, fontSize = 15.sp, color = m.text)
            if (isMine) Text("Ваш магазин", fontSize = 13.sp, color = m.link)
        }
        val available = mineQty?.let { it > 0 } ?: shop.available
        Text(
            mineQty?.takeIf { ua.chudo.scanner.data.StockCounts.visible }?.let { "$it шт" } ?: if (available) "Є" else "Немає",
            fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (available) m.success else m.textTertiary,
        )
    }
}

@Composable
private fun Description(text: String) {
    val m = Mine.colors
    var expanded by rememberSaveable(text) { mutableStateOf(false) }
    val long = text.length > 320
    GroupLabel("Опис", Modifier.padding(start = H, top = 6.dp))
    Surface(Modifier.fillMaxWidth().padding(horizontal = H), shape = RoundedCornerShape(16.dp), color = m.card, contentColor = m.text) {
        Column(Modifier.padding(16.dp)) {
            Text(
                text, fontSize = 15.sp, lineHeight = 23.sp, color = m.textSecondary,
                maxLines = if (long && !expanded) 8 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis,
            )
            if (long) androidx.compose.material3.TextButton(onClick = { expanded = !expanded }, modifier = Modifier.padding(top = 4.dp)) {
                Text(if (expanded) "Згорнути" else "Показати повністю", color = m.link, style = androidx.compose.material3.MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** Категорія над назвою товару: службові сайту («новинки склад», «хіти склад») не показуємо. */
internal fun visibleCategory(categories: List<String>): String? =
    categories.lastOrNull { it.isNotBlank() && !it.trim().endsWith(" склад", ignoreCase = true) }

/** Підпис коду на пігулці, як у прототипі: «арт. 10954», «BOC022446», «5702016911541». */
internal fun codeChipText(label: String, value: String): String = if (label == "Арт.") "арт. $value" else value

/** Коди для звірки товару. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun ProductCodes(article: String?) {
    // Лише артикул: штрихкод і код 1С (BOC…) на картці не показуємо (рішення власника 23.12); дотик копіює.
    val values = listOfNotNull(
        article?.let { ua.chudo.scanner.data.cleanArticle(it) }?.takeIf(String::isNotBlank)?.let { "Арт." to it },
    )
    if (values.isEmpty()) return
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    // Як у прототипі: пігулки з кодом і значком «копіювати»; великі — під палець, переносяться на новий рядок.
    androidx.compose.foundation.layout.FlowRow(
        Modifier.padding(top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        values.forEach { (label, value) ->
            Row(
                Modifier.heightIn(min = 44.dp).clip(Mine.pillShape).background(Mine.colors.card).clickable(onClickLabel = "Скопіювати $label") {
                    scope.launch { clipboard.setClipEntry(ClipData.newPlainText(label, value).toClipEntry()) }
                }.padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(codeChipText(label, value), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Mine.colors.text)
                Icon(painterResource(R.drawable.ic_redesign_copy), null, Modifier.size(18.dp), tint = Mine.colors.textTertiary)
            }
        }
    }
}

@Composable
private fun RememberCard(barcode: String, onYes: () -> Unit, onNo: () -> Unit) {
    val m = Mine.colors
    Surface(Modifier.padding(horizontal = H).padding(top = 14.dp), shape = RoundedCornerShape(20.dp), color = m.accentTone, contentColor = m.text) {
        Column(Modifier.padding(16.dp)) {
            Text("Це той товар?", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(
                "Штрихкод $barcode знайшли через відкриту базу. Запам'ятай — наступного разу товар відкриється одразу.",
                Modifier.padding(top = 4.dp), fontSize = 14.sp, lineHeight = 20.sp, color = m.textSecondary,
            )
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MineButton("Запам'ятати", onYes, tone = MineTone.ACCENT)
                MineButton("Ні", onNo)
            }
        }
    }
}

@Composable
private fun ProductSkeleton() {
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Shimmer(Modifier.fillMaxWidth().height(30.dp))
        Shimmer(Modifier.fillMaxWidth(0.4f).height(14.dp))
        Shimmer(Modifier.fillMaxWidth().aspectRatio(1.3f), 16.dp)
        Shimmer(Modifier.fillMaxWidth().height(150.dp), 20.dp)
    }
}
