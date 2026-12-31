package ua.chudo.scanner.ui.scan

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.graphics.Color
import ua.chudo.scanner.ui.common.*
import androidx.compose.ui.text.withStyle
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.layout.offset
import kotlin.math.roundToInt
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextDecoration
import ua.chudo.scanner.R
import ua.chudo.scanner.ui.stock.seesNetworkStock
import ua.chudo.scanner.ui.common.ProductImage
import ua.chudo.scanner.ui.theme.CodeStyle
import ua.chudo.scanner.ui.theme.Mine
import ua.chudo.scanner.ui.theme.PriceStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import ua.chudo.scanner.chudoApp
import ua.chudo.scanner.data.Backend
import ua.chudo.scanner.data.Employee
import ua.chudo.scanner.data.HighlightKind
import ua.chudo.scanner.data.LookupResult
import ua.chudo.scanner.data.ProductHighlights
import ua.chudo.scanner.data.search
import ua.chudo.scanner.ui.home.updatedText
import ua.chudo.scanner.ui.stock.highlightPrice
import java.text.NumberFormat
import java.util.Locale

internal data class ScanSummary(
    val title: String,
    val urlKey: String?,
    val price: Double?,
    val oldPrice: Double?,
    /** Ціна магазину (роздрібна 1С); `null` — немає або співробітнику її не показують. */
    val storePrice: Double? = null,
    val article: String?,
    val image: String?,
    val own: Double?,
    val otherStore: String?,
    val stockTime: String?,
    val flags: List<String>,
    /** Попередня картка (з даних на телефоні) — ще догружаємо сайт і залишки. */
    val loading: Boolean = false,
)

/** Останні повні картки скану в пам'яті (ключ — «магазин|код»): повторний скан — миттєво. */
internal object ScanSummaryCache {
    private const val MAX = 60
    private val map = LinkedHashMap<String, ScanSummary>()
    @Synchronized fun get(key: String): ScanSummary? = map[key]
    @Synchronized fun put(key: String, s: ScanSummary) {
        map.remove(key)
        map[key] = s.copy(loading = false)
        while (map.size > MAX) map.remove(map.keys.first())
    }
    @Synchronized fun clear() = map.clear()
}

/** Миттєва картка: недавня повна, інакше збережені залишки свого магазину й фото з «Останніх»; нічого — `null`. */
internal fun quickScanSummary(
    barcode: String, cached: ScanSummary?, offline: ua.chudo.scanner.data.NetAvailability?, recent: ua.chudo.scanner.data.RecentScan?,
): ScanSummary? {
    if (cached != null) return cached.copy(loading = true)
    if (offline == null && recent?.name.isNullOrBlank()) return null
    return ScanSummary(
        title = offline?.item?.name?.ifBlank { null } ?: recent?.name?.ifBlank { null } ?: "Товар за кодом $barcode",
        urlKey = null, price = null, oldPrice = null,
        article = offline?.item?.article?.ifBlank { null }?.let { ua.chudo.scanner.data.cleanArticle(it) } ?: recent?.article?.ifBlank { null },
        image = recent?.image, own = offline?.own, otherStore = null, stockTime = null, flags = emptyList(), loading = true,
    )
}

/**
 * Як відкрили сканер: з головної — «Товар» (картка з «Кошик / Цінник / Картка»),
 * з кошика чи цінників — скан підряд саме туди. Вкладок на сканері немає.
 */
enum class ScanTab(val title: String) { PRODUCT("Товар"), CART("Кошик"), PRICE("Цінник") }

/** Що сказати після скану в режимі «Цінник». */
internal fun tagScanStatus(name: String?, barcode: String, already: Boolean, copies: Int = 1): String = when {
    name == null -> "Немає в залишках: $barcode"
    already -> "Ще один цінник: $name · $copies шт"
    else -> "До цінників: $name"
}

/** Кнопка «До цінників» на картці сканера. */
internal data class TagButton(val label: String, val added: Boolean, val enabled: Boolean)

internal fun tagButtonState(barcode: String, tagCodes: Set<String>, adding: Boolean, missing: Boolean, copies: Int = 1): TagButton = when {
    // Уже в цінниках — натискання додає ще один цінник цього товару.
    barcode in tagCodes -> TagButton("✓ У цінниках · $copies шт  +1", added = true, enabled = true)
    adding -> TagButton("Додаю…", added = false, enabled = false)
    missing -> TagButton("Немає в залишках", added = false, enabled = true)
    else -> TagButton("+ До цінників", added = false, enabled = true)
}

@Composable
fun ProductScanScreen(
    employee: Employee,
    onClose: () -> Unit,
    onSearch: (String) -> Unit,
    onProduct: (String, String) -> Unit,
    onPrint: (String, String) -> Unit,
    onCart: (String?) -> Unit,
    onOpenSearch: () -> Unit,
    initialTab: ScanTab = ScanTab.PRODUCT,
    /** «Цінник»: товари, набрані для друку (пакет «Друк цінників»). */
    tags: List<ua.chudo.scanner.data.NetAvailability> = emptyList(),
    onTagScanned: (ua.chudo.scanner.data.NetAvailability) -> Unit = {},
    /** Скільки цінників кожного товару в пакеті (штрихкод → кількість; немає — 1). */
    tagCopies: Map<String, Int> = emptyMap(),
    /** Повторний скан чи «+1»: ще один цінник товару, який уже в пакеті. */
    onTagAgain: (String) -> Unit = {},
    onOpenTags: () -> Unit = {},
    onTagCopies: (String, Int) -> Unit = { _, _ -> },
    onTagsRemove: (Set<String>) -> Unit = {},
    /** Друк усього списку прямо зі сканера. */
    onPrintTags: () -> Unit = {},
    /** «Ціни: 2 з 5…», поки готуємо цінники. */
    tagsProgress: String? = null,
    /** Підсумок підготовки чи друку: «Без ціни магазину: 1…», «Надруковано». */
    tagsNote: String? = null,
    /** Відкрите вікно друку — камера не сканує. */
    printing: Boolean = false,
) {
    val tagCodes = remember(tags) { tags.map { it.barcode }.toSet() }
    val app = LocalContext.current.chudoApp
    val options by app.prefs.scanner.collectAsStateWithLifecycle()
    var code by rememberSaveable { mutableStateOf<String?>(null) }
    var summary by remember(code) { mutableStateOf<ScanSummary?>(null) }
    var loading by remember(code) { mutableStateOf(code != null) }
    // Картка після скану: тягнеться вниз за пальцем; відпустили нижче порогу — зникає (видно камеру).
    var drag by remember(code) { mutableStateOf(0f) }
    val hold = remember { HiddenCodeHold() }
    // Режим — перемикачем угорі сканера, як у прототипі: «Товар / У цінники / У кошик».
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    // Поле внизу: штрихкод, артикул або назва; набрали — знайдене в залишках магазину замість камери.
    var query by rememberSaveable { mutableStateOf("") }
    val searching = query.isNotBlank()
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val cartLast by app.cart.last.collectAsStateWithLifecycle()
    val cartLines by app.cart.lines.collectAsStateWithLifecycle()
    var tagStatus by remember { mutableStateOf<String?>(null) }
    var settings by rememberSaveable { mutableStateOf(false) }
    val recent by app.recentScans.items.collectAsStateWithLifecycle()
    val lastCartBarcode by app.cart.lastBarcode.collectAsStateWithLifecycle()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val currentTags by androidx.compose.runtime.rememberUpdatedState(tagCodes)
    val currentCopies by androidx.compose.runtime.rememberUpdatedState(tagCopies)
    fun hideSheet() {
        code?.let { hold.hide(it, android.os.SystemClock.elapsedRealtime()) }
        code = null
    }
    // Список цінників («Друк»): товар з 1С — з копії на телефоні, інакше з мережі.
    var tagAdding by remember { mutableStateOf<String?>(null) }
    var tagMissing by remember { mutableStateOf<Set<String>>(emptySet()) }
    fun addTag(barcode: String) {
        if (barcode in currentTags) {
            onTagAgain(barcode)
            tagStatus = tagScanStatus(barcode, barcode, already = true, copies = (currentCopies[barcode] ?: 1) + 1)
            return
        }
        if (tagAdding == barcode) return
        tagStatus = "Шукаю $barcode…"
        tagAdding = barcode
        scope.launch {
            val net = optional { app.offlineStock.byBarcode(employee, barcode) }
                ?: optional { app.networkLookup.byBarcode(employee.shopId, barcode) }
            net?.let(onTagScanned)
            if (net == null) tagMissing = tagMissing + barcode
            tagStatus = tagScanStatus(net?.item?.name?.ifBlank { barcode }, barcode, already = false)
            if (tagAdding == barcode) tagAdding = null
        }
    }
    fun accept(barcode: String, fromCamera: Boolean = true) {
        when (tab) {
            ScanTab.PRODUCT -> {
                // Щойно сховану картку той самий код у кадрі не відкриває знову.
                if (fromCamera && hold.blocks(barcode, android.os.SystemClock.elapsedRealtime())) return
                code = barcode; app.recentScans.push(barcode)
            }
            ScanTab.CART -> app.cart.add(barcode)
            ScanTab.PRICE -> addTag(barcode)
        }
    }
    // Пошук у полі: копія залишків магазину на телефоні; пауза 200 мс між літерами.
    val find by androidx.compose.runtime.produceState<ScanFind?>(null, query) {
        val q = query.trim()
        if (q.length < 2 || typedBarcode(q)) { value = null; return@produceState }
        kotlinx.coroutines.delay(200)
        val snapshot = optional { app.offlineStock.load(employee) }
        value = ScanFind(q, snapshot?.let { s -> kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { s.search(q) } })
    }
    fun pick(barcode: String) {
        query = ""
        keyboard?.hide(); focus.clearFocus()
        accept(barcode, fromCamera = false)
    }
    /** «Пошук» на клавіатурі: штрихкод — як скан; один товар — його картка; нічого — пошук на сайті. */
    fun submit() {
        val q = query.trim().ifEmpty { return }
        val items = find?.takeIf { it.query == q }?.items
        when {
            typedBarcode(q) -> pick(q)
            items != null && items.size == 1 -> pick(items.single().barcode)
            items == null && find?.query == q || items?.isEmpty() == true -> { keyboard?.hide(); onSearch(q) }
            else -> { keyboard?.hide(); focus.clearFocus() }
        }
    }

    LaunchedEffect(code, employee.shopId) {
        val barcode = code ?: return@LaunchedEffect
        val cacheKey = "${employee.shopId}|$barcode"
        // Одразу — з того, що вже є на телефоні (недавня картка, збережені залишки, «Останні»); далі догружаємо.
        val cached = optional { app.offlineStock.byBarcode(employee, barcode) }
        val recentItem = app.recentScans.items.value.firstOrNull { it.barcode == barcode }
        quickScanSummary(barcode, ScanSummaryCache.get(cacheKey), cached, recentItem)?.let { summary = it }
        summary = kotlinx.coroutines.coroutineScope {
            val liveJob = async {
                if (cached == null) optional { app.networkLookup.byBarcode(employee.shopId, barcode) }
                else optional { kotlinx.coroutines.withTimeoutOrNull(2500) { app.networkLookup.byBarcode(employee.shopId, barcode) } }
            }
            // Сайт шукаємо паралельно із залишками: артикул і назва з 1С уже є на телефоні — не чекаємо мережу.
            val lookupJob = async {
                val stock = cached ?: liveJob.await()
                optional { app.repository.lookup(barcode, stock) } as? LookupResult.Single
            }
            val live = liveJob.await()
            val offline = cached != null && live == null
            val net = if (offline) cached else live
            // Товар знайшли — ціна й фото з відповіді пошуку вже є, повна картка доповнить їх.
            lookupJob.await()?.let { l -> optional { app.repository.savedDetails(l.urlKey) } }?.let { found ->
                val shown = summary?.takeIf { it.loading }
                summary = ScanSummary(
                    title = found.name, urlKey = found.urlKey, price = found.price?.finalPrice, oldPrice = found.price?.regularPrice,
                    storePrice = shown?.storePrice, article = found.article ?: net?.item?.article?.let { ua.chudo.scanner.data.cleanArticle(it) },
                    image = found.images.firstOrNull() ?: recentItem?.image, own = net?.own ?: shown?.own, otherStore = shown?.otherStore,
                    stockTime = shown?.stockTime, flags = shown?.flags.orEmpty(), loading = true,
                )
            }
            val product = lookupJob.await()?.let { l -> optional { app.repository.details(l.urlKey) }?.let { l to it } }
            val lookup = product?.first ?: lookupJob.await()
            val details = product?.second
            val flags = if (Backend.isSupabase && !offline) {
                optional { ProductHighlights.forProduct(barcode, details?.article ?: net?.item?.article) }.orEmpty()
            } else emptyList()
            ScanSummary(
                title = details?.name ?: net?.item?.name ?: flags.firstOrNull()?.name ?: "Товар за кодом $barcode",
                urlKey = lookup?.urlKey,
                price = flags.firstNotNullOfOrNull { it.promoPrice } ?: details?.price?.finalPrice,
                oldPrice = details?.price?.regularPrice,
                storePrice = net?.item?.code?.let { c -> optional { app.networkLookup.storePrice(c) } },
                article = details?.article ?: net?.item?.article?.let { ua.chudo.scanner.data.cleanArticle(it) },
                // Фото: з картки сайту, а для товару лише з 1С — пошуком на сайті (як у «Залишках»).
                image = details?.images?.firstOrNull()
                    ?: net?.let { optional { app.siteImages.image(it.barcode, it.item.article, it.item.name) } }
                    ?: recentItem?.image,
                own = net?.own,
                otherStore = net?.city?.firstOrNull()?.takeIf { employee.seesNetworkStock }?.let { store -> "${store.name} · ${formatQuantity(store.qty)} шт" },
                stockTime = updatedText(net?.updatedAt)?.let { if (offline) "Офлайн · $it" else it },
                flags = flags.mapNotNull { flag -> HighlightKind.entries.firstOrNull { it.key == flag.kind }?.badge },
            ).also { if (!offline) ScanSummaryCache.put(cacheKey, it) }
        }
        loading = false
        // «Останні»: назва, артикул і фото для смужки під камерою.
        summary?.let { app.recentScans.push(barcode, it.title, it.article.orEmpty(), it.image) }
    }

    val barcode = code
    val result: (@Composable () -> Unit)? = if (barcode == null) null else {
        {
            val m = Mine.colors
            val threshold = with(androidx.compose.ui.platform.LocalDensity.current) { SHEET_HIDE_DRAG.toPx() }
            val dragState = androidx.compose.foundation.gestures.rememberDraggableState { d -> drag = (drag + d).coerceAtLeast(0f) }
            val swipe = Modifier.draggable(
                dragState, androidx.compose.foundation.gestures.Orientation.Vertical,
                onDragStopped = { v -> if (sheetShouldHide(drag, v, threshold)) hideSheet() else drag = 0f },
            )
            Surface(
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                modifier = Modifier.fillMaxWidth().offset { androidx.compose.ui.unit.IntOffset(0, drag.roundToInt()) }, color = m.card, contentColor = m.text, shadowElevation = 10.dp,
            ) {
                Column(Modifier.navigationBarsPadding().padding(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 20.dp)) {
                    // Ручка: потягнути вниз або торкнутися — сховати картку.
                    Box(
                        Modifier.fillMaxWidth().height(44.dp).then(swipe)
                            .clickable(onClickLabel = "Сховати картку", onClick = ::hideSheet),
                        contentAlignment = Alignment.Center,
                    ) { Box(Modifier.size(width = 40.dp, height = 5.dp).background(m.outline, Mine.pillShape)) }
                    Spacer(Modifier.height(4.dp))
                    if (loading && summary == null) {
                        Text("Шукаємо товар…", fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp))
                    } else {
                        val found = summary
                        val key = found?.urlKey
                        val open = { if (key != null) onProduct(key, barcode) else onSearch(barcode) }
                        // Як у прототипі: фото й назва; дотик — повна картка (без сайту — пошук).
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).then(swipe)
                                .clickable(onClickLabel = "Відкрити картку", onClick = open),
                            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                modifier = Modifier.size(72.dp), shape = RoundedCornerShape(14.dp),
                                color = m.surface, border = BorderStroke(1.dp, m.line),
                            ) {
                                if (found?.image != null) ProductImage(found.image, Modifier.fillMaxWidth())
                                else Box(contentAlignment = Alignment.Center) {
                                    Icon(painterResource(R.drawable.ic_redesign_package), null, Modifier.size(30.dp), tint = m.textTertiary)
                                }
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(found?.title ?: barcode, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                val article = found?.article?.takeIf { it.isNotBlank() }?.let { "арт. $it · " }.orEmpty()
                                Text(article + barcode, fontSize = 15.sp, color = m.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                found?.flags?.takeIf { it.isNotEmpty() }?.let {
                                    Text(it.joinToString(" · "), fontSize = 15.sp, fontWeight = FontWeight.Medium, color = m.link)
                                }
                            }
                        }
                        // Картку показали одразу з даних на телефоні — тонка смужка, поки догружаємо сайт.
                        if (found?.loading == true) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 10.dp))
                        // Ціна ліворуч, залишок праворуч — великими, як у прототипі.
                        ScanPriceStock(found, Modifier.padding(top = 14.dp))
                        // Три кнопки в ряд: «Цінник · У кошик · Детальніше»; вузький екран чи великий шрифт — «Детальніше» нижче.
                        if (found?.loading != true || key != null) {
                            val inCart = cartLines.firstOrNull { it.barcode == barcode }?.qty ?: 0
                            ScanCardButtons(
                                tag = if (key != null) ({ onPrint(key, barcode) }) else null,
                                cartLabel = if (inCart > 0) "У кошику · $inCart" else "У кошик",
                                inCart = inCart > 0,
                                onCart = { app.cart.add(barcode) },
                                detailsLabel = if (key != null) "Детальніше" else "Шукати",
                                onDetails = open,
                                modifier = Modifier.padding(top = 16.dp),
                            )
                        }
                        // Без «скан підряд» камера чекає: кнопка, щоб сканувати наступний.
                        if (!options.continuous) {
                            Spacer(Modifier.height(10.dp))
                            ScanSheetButton("Сканувати далі", R.drawable.ic_redesign_scan_line, Modifier.fillMaxWidth()) { code = null }
                        }
                        val note = found?.stockTime ?: if (options.continuous) "Наведіть на наступний код — картка оновиться" else null
                        if (note != null) Text(
                            note, Modifier.fillMaxWidth().padding(top = 10.dp),
                            fontSize = 15.sp, color = m.textTertiary, textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
    val cartLine = lastCartBarcode?.let { b -> cartLines.firstOrNull { it.barcode == b } }
    ScannerScreen(
        onBarcode = {
            if (tab == ScanTab.PRODUCT) app.prefs.addActivity(employee, ua.chudo.scanner.data.ActivityKind.SCAN, "Штрихкод відскановано", it)
            // Товар — картка з залишком прямо на сканері; кошик і цінники — підряд, камера не закривається.
            accept(it)
        },
        onClose = onClose,
        continuous = tab != ScanTab.PRODUCT || options.continuous,
        status = when (tab) {
            ScanTab.CART -> if (cartLine == null) cartLast?.let { "Додано: $it" } ?: "Скануйте товари підряд" else null
            ScanTab.PRICE -> tagsProgress ?: tagStatus ?: tagsNote ?: if (tags.isEmpty()) "Скануйте товари підряд — список з'явиться тут" else null
            ScanTab.PRODUCT -> "Наведіть на штрихкод — скан спрацює сам"
        },
        result = if (tab == ScanTab.PRODUCT) result else null,
        // Набирають у полі — камера не перебиває список знайденого.
        acceptingScans = !settings && !searching && !printing,
        topPill = when (tab) {
            ScanTab.CART -> "У кошику ${ua.chudo.scanner.data.Cart.units(cartLines)} шт"
            else -> null
        },
        extra = when (tab) {
            // Кошик: останній доданий із −/+ і «Скасувати» — без переходу в кошик.
            ScanTab.CART -> cartLine?.let { l ->
                { LastCartCard(l, onQty = { app.cart.setQty(l.barcode, it) }, onUndo = { app.cart.setQty(l.barcode, l.qty - 1) }) }
            }
            ScanTab.PRODUCT -> {
                val units = ua.chudo.scanner.data.Cart.units(cartLines)
                if (recent.isEmpty() && units == 0 && tagCodes.isEmpty()) null else ({
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (recent.isNotEmpty()) RecentStrip(recent) { accept(it, fromCamera = false) }
                        // Додали з картки в кошик чи цінники — звідси туди й перейти.
                        if (units > 0 || tagCodes.isNotEmpty()) Row(Modifier.align(Alignment.CenterHorizontally), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (units > 0) CameraChip("Кошик · $units") { onCart(null) }
                            if (tagCodes.isNotEmpty()) CameraChip("Цінники · ${tagCodes.size}", onClick = onOpenTags)
                        }
                    }
                })
            }
            // Цінники: усе відскановане з кількістю — видно й правиться прямо на сканері.
            ScanTab.PRICE -> if (tags.isEmpty()) null else ({
                TagScanList(
                    tags, tagCopies, enabled = tagsProgress == null,
                    onCopies = onTagCopies, onRemove = { onTagsRemove(it); tagStatus = null }, onOpen = onOpenTags,
                )
            })
        },
        action = when (tab) {
            ScanTab.CART -> ScanAction("Кошик · ${ua.chudo.scanner.data.Cart.units(cartLines)}", null, light = true) { onCart(null) }
            ScanTab.PRICE -> if (tags.isEmpty()) ScanAction("Список цінників", R.drawable.ic_redesign_printer, light = true, onClick = onOpenTags)
            else ScanAction("Друкувати · ${ua.chudo.scanner.ui.stock.tagsWord(ua.chudo.scanner.data.labelTotal(tags.map { it.barcode }, tagCopies))}", R.drawable.ic_redesign_printer, light = true) {
                tagStatus = null
                onPrintTags()
            }
            ScanTab.PRODUCT -> null
        },
        onSettings = { settings = true },
        field = { ScanSearchField(query, { query = it }, ::submit) },
        panel = if (searching) ({ ScanFindPanel(find, query.trim(), onPick = ::pick, onSite = { keyboard?.hide(); onSearch(it) }) }) else null,
        title = scanTitle(tab),
        header = { ScanModeChips(tab) { tab = it; tagStatus = null } },
    )
    if (settings) ScannerOptionsDialog(options, onChange = app.prefs::setScanner, onClose = { settings = false })
}

/** Заголовок сканера за режимом, як у прототипі. */
internal fun scanTitle(tab: ScanTab): String = when (tab) {
    ScanTab.PRODUCT -> "Наведіть на штрихкод"
    ScanTab.PRICE -> "Скан → у цінники"
    ScanTab.CART -> "Скан → у кошик"
}

/** Порядок і назви режимів на перемикачі, як у прототипі. */
internal val SCAN_MODES = listOf(ScanTab.PRODUCT to "Товар", ScanTab.PRICE to "У цінники", ScanTab.CART to "У кошик")

/** Перемикач режимів сканера: помаранчева пігулка — поточний. Не вміщається (вузький екран, великий шрифт) — гортається. */
@Composable
internal fun ScanModeChips(tab: ScanTab, onPick: (ScanTab) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        SCAN_MODES.forEach { (mode, label) ->
            val on = mode == tab
            Surface(
                onClick = { if (!on) onPick(mode) },
                modifier = Modifier.heightIn(min = 44.dp).semantics { selected = on },
                shape = Mine.pillShape,
                color = if (on) Color(0xFFFF7500) else Color.White.copy(alpha = 0.16f),
                contentColor = if (on) Color(0xFF1C0D00) else Color.White,
            ) {
                Box(Modifier.padding(horizontal = 18.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                    Text(label, fontSize = 16.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

/**
 * Ціна магазину ліворуч і залишок у своєму магазині праворуч — великими, як у прототипі.
 * Немає в магазині — ціни не пишемо (рішення власника 07.12); лише ціна магазину, без сайту.
 */
@Composable
internal fun ScanPriceStock(found: ScanSummary?, modifier: Modifier = Modifier) {
    val m = Mine.colors
    val own = found?.own
    val counts = ua.chudo.scanner.data.StockCounts.visible
    val noStock = own?.let { it <= 0.0 } == true
    val price = found?.storePrice?.takeIf { !noStock }
    val fg = when (scanStockTone(own)) {
        ScanStockTone.PLENTY -> m.success
        ScanStockTone.FEW -> if (counts) m.warningText else m.success
        ScanStockTone.NONE, ScanStockTone.UNKNOWN -> m.textSecondary
    }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            if (price != null) {
                Text(highlightPrice(price), style = PriceStyle.copy(fontSize = 34.sp, lineHeight = 38.sp), maxLines = 1)
                Text("Ціна магазину", fontSize = 14.sp, color = m.textTertiary)
            } else if (own == 0.0 && found.otherStore != null) {
                Text("Є: ${found.otherStore}", fontSize = 15.sp, color = m.textSecondary, maxLines = 2)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            if (own != null) Row(verticalAlignment = Alignment.Bottom) {
                Text(scanStockMark(own, counts), fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.ExtraBold, color = fg)
                if (counts) Text(" шт", Modifier.padding(bottom = 4.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = fg)
            } else Text("—", fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.ExtraBold, color = m.textTertiary)
            Text(if (own == null) "залишок невідомий" else "у вашому магазині", fontSize = 14.sp, color = m.textTertiary)
        }
    }
}

/** Кнопки картки скану: у ряд три; не вміщаються (вузький екран чи великий системний шрифт) — дві й одна під ними. */
@Composable
internal fun ScanCardButtons(
    tag: (() -> Unit)?, cartLabel: String, inCart: Boolean, onCart: () -> Unit,
    detailsLabel: String, onDetails: () -> Unit, modifier: Modifier = Modifier,
) {
    val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxWidth()) {
        val oneRow = scanButtonsInOneRow(maxWidth.value, fontScale)
        val tagBtn: @Composable (Modifier) -> Unit = { mod ->
            if (tag != null) ScanSheetButton("Цінник", R.drawable.ic_redesign_tag, mod, primary = true, onClick = tag)
        }
        val cartBtn: @Composable (Modifier) -> Unit = { mod -> ScanSheetButton(cartLabel, null, mod, marked = inCart, onClick = onCart) }
        val moreBtn: @Composable (Modifier) -> Unit = { mod -> ScanSheetButton(detailsLabel, null, mod, primary = tag == null, onClick = onDetails) }
        if (oneRow) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (tag != null) tagBtn(Modifier.weight(1f))
            cartBtn(Modifier.weight(1f))
            moreBtn(Modifier.weight(1f))
        } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (tag != null) tagBtn(Modifier.weight(1f))
                cartBtn(Modifier.weight(1f))
            }
            moreBtn(Modifier.fillMaxWidth())
        }
    }
}

/** Три кнопки в ряд — коли на кожну лишається щонайменше ~108 dp на звичайному шрифті (більше — пропорційно шрифту). */
internal fun scanButtonsInOneRow(widthDp: Float, fontScale: Float): Boolean = (widthDp - 16f) / 3f >= 108f * fontScale

/** Блок залишку на сканері: «У вашому магазині 12 шт»; немає — де є поруч. */
@Composable
private fun ScanStock(found: ScanSummary?, modifier: Modifier = Modifier) {
    val m = Mine.colors
    val own = found?.own
    val counts = ua.chudo.scanner.data.StockCounts.visible
    val tone = scanStockTone(own)
    val (bg, fg) = when (tone) {
        ScanStockTone.PLENTY -> m.success.copy(alpha = 0.12f) to m.success
        ScanStockTone.FEW -> if (counts) m.warning.copy(alpha = 0.16f) to m.warningText else m.success.copy(alpha = 0.12f) to m.success
        ScanStockTone.NONE, ScanStockTone.UNKNOWN -> m.surface to m.textSecondary
    }
    Row(
        modifier.fillMaxWidth().background(bg, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text("У вашому магазині", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = m.textSecondary)
            if (own == 0.0) found.otherStore?.let { Text("Є: $it", fontSize = 15.sp, color = m.textSecondary, maxLines = 2) }
            if (own == null) Text("Залишок невідомий", fontSize = 15.sp, color = m.textTertiary)
        }
        // Кому кількість дозволено — число й «шт»; іншим — «Є» / «Ні».
        if (own != null) Row(verticalAlignment = Alignment.Bottom) {
            Text(scanStockMark(own, counts), fontSize = 40.sp, lineHeight = 42.sp, fontWeight = FontWeight.Bold, color = fg)
            if (counts) Text(" шт", Modifier.padding(bottom = 5.dp), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = fg)
        }
    }
}

/** Залишок на картці сканера: кількість (кому дозволено, [counts]) або «Є» / «Ні». */
internal fun scanStockMark(own: Double, counts: Boolean): String = ua.chudo.scanner.data.stockBig(own, counts, ::formatQuantity)

internal enum class ScanStockTone { PLENTY, FEW, NONE, UNKNOWN }

/** Колір залишку: немає / мало (1–2) / є. */
internal fun scanStockTone(own: Double?): ScanStockTone = when {
    own == null -> ScanStockTone.UNKNOWN
    own <= 0.0 -> ScanStockTone.NONE
    own <= 2.0 -> ScanStockTone.FEW
    else -> ScanStockTone.PLENTY
}

@Composable
private fun ScanSheetButton(
    label: String,
    @DrawableRes icon: Int?,
    modifier: Modifier,
    primary: Boolean = false,
    /** Помаранчева рамка: «Цінник» і «Кошик», коли товар уже в кошику. */
    marked: Boolean = false,
    onClick: () -> Unit,
) {
    // Як у прототипі: помаранчева головна, решта — сірі капсули без рамки (позначена — тональна).
    val m = Mine.colors
    Surface(
        onClick = onClick, modifier = modifier.heightIn(min = 54.dp), shape = RoundedCornerShape(50),
        color = when { primary -> m.accent; marked -> m.accentTone; else -> m.fill },
        contentColor = when { primary -> m.onAccent; marked -> m.link; else -> m.text },
    ) {
        Row(
            Modifier.padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) Icon(painterResource(icon), null, Modifier.size(22.dp))
            Text(label, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun formatQuantity(quantity: Double): String =
    NumberFormat.getNumberInstance(Locale.forLanguageTag("uk")).format(quantity)

private suspend fun <T> optional(read: suspend () -> T): T? = try {
    read()
} catch (error: CancellationException) {
    throw error
} catch (_: Exception) {
    null
}

