package ua.chudo.shared.ui

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import ua.chudo.shared.keyboardTarget
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.auth.ProductHighlight
import ua.chudo.shared.core.BlockKind
import ua.chudo.shared.core.Core
import ua.chudo.shared.core.CoreException
import ua.chudo.shared.core.ProductSummary
import ua.chudo.shared.core.StockStatus
import ua.chudo.shared.data.BlockedException
import ua.chudo.shared.data.HttpException
import ua.chudo.shared.data.LookupResult
import ua.chudo.shared.data.NetAvailability
import ua.chudo.shared.data.NetworkAvailability
import ua.chudo.shared.data.OfflineItem
import ua.chudo.shared.data.Via
import ua.chudo.shared.data.deviceOnline
import ua.chudo.shared.data.isNetworkFailure
import ua.chudo.shared.data.stockArticleKey
import ua.chudo.shared.formatDateTime
import ua.chudo.shared.openUrl
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_arrow_up_down
import ua.chudo.shared.res.ic_redesign_chevron_left
import ua.chudo.shared.res.ic_redesign_history
import ua.chudo.shared.res.ic_redesign_package
import ua.chudo.shared.res.ic_redesign_package_search
import ua.chudo.shared.res.ic_redesign_search
import ua.chudo.shared.res.ic_redesign_triangle_alert
import ua.chudo.shared.res.ic_redesign_x

// Пошук і результати — 1:1 з Android 3.3.28 (ui/results/ResultsScreen.kt).

/** Що показує екран результатів. */
internal sealed interface ResultsState {
    data object Empty : ResultsState
    data class Loading(val step: String) : ResultsState
    data class Done(val result: LookupResult) : ResultsState
    data class Stock(val availability: NetAvailability) : ResultsState
    data class Failed(val error: UiError) : ResultsState
    /** [searchingSite] — офлайн-збіги показано одразу, а звичайний пошук на сайті ще йде. */
    data class Offline(val updatedAt: Long?, val matches: List<OfflineItem>, val searchingSite: Boolean = false) : ResultsState
}

/**
 * Звичайний пошук і офлайн разом: є відповідь сайту — показуємо її; немає інтернету, сайт не відповів
 * або нічого не знайшов — товари сайту, які вже відкривали з інтернетом ([saved]), інакше збіги з офлайн-копії
 * залишків свого магазину.
 */
internal fun searchWithOffline(
    online: ResultsState?,
    matches: List<OfflineItem>,
    updatedAt: Long?,
    query: String = "",
    saved: List<ua.chudo.shared.core.ProductSummary> = emptyList(),
): ResultsState = when {
    online != null && !siteMissed(online) -> online
    saved.isNotEmpty() -> ResultsState.Done(
        if (saved.size == 1) LookupResult.Single(query, null, saved.single().urlKey, Via.Direct)
        else LookupResult.Many(query, null, saved, Via.Direct),
    )
    online == null -> ResultsState.Offline(updatedAt, matches)
    matches.isNotEmpty() -> ResultsState.Offline(updatedAt, matches)
    else -> online
}

/** Сайт не відповів (немає інтернету чи помилка) або нічого не знайшов. */
internal fun siteMissed(online: ResultsState?): Boolean =
    online == null || online is ResultsState.Failed || online is ResultsState.Done && online.result is LookupResult.NotFound

/** Останні запити: новий — першим, без повторів (без урахування регістру), до 12. */
fun withQuery(history: List<String>, query: String): List<String> =
    (listOf(query) + history.filterNot { it.equals(query, ignoreCase = true) }).take(12)

/** «12 товарів»: число й слово в потрібній формі. */
internal fun goodsWord(n: Int) = when {
    n % 100 in 11..14 -> "товарів"
    n % 10 == 1 -> "товар"
    n % 10 in 2..4 -> "товари"
    else -> "товарів"
}

/** Помилка для людини: що сталося й що зробити. */
data class UiError(val title: String, val hint: String, val openSite: Boolean = false)

fun Throwable.toUiError(): UiError = when {
    isNetworkFailure() -> UiError("Немає інтернету", "Перевір підключення і спробуй ще раз.")
    this is BlockedException -> if (kind == BlockKind.RATE_LIMITED) {
        UiError("Забагато запитів", "Зачекай трохи. Відкрита база штрихкодів дає близько 100 запитів на добу.")
    } else {
        UiError("Сайт не пускає застосунок", "Спрацював захист сайту. Відкрий товар у браузері.", openSite = true)
    }
    this is HttpException -> UiError("Помилка сайту ($code)", "Спробуй ще раз пізніше.", openSite = true)
    this is CoreException -> UiError("Сайт змінив формат даних", "Потрібно оновити парсер у застосунку. ($message)")
    else -> UiError("Щось пішло не так", message ?: "Невідома помилка")
}

private fun viaNote(via: Via): String? = when (via) {
    Via.Direct, Via.Remembered -> null
    is Via.UpcArticle -> "Штрихкод знайшли у відкритій базі, артикул ${via.article}. Обери свій товар — ми його запам'ятаємо."
    is Via.UpcTitle -> "Шукали за назвою з відкритої бази: «${via.title}». Перевір, що це саме твій товар."
    is Via.StockArticle -> "Штрихкод є в залишках, артикул ${via.article}. Обери свій товар — ми його запам'ятаємо."
    is Via.StockName -> "Знайшли за назвою в залишках: «${via.name}». Перевір, що це саме твій товар."
}

@Composable
fun ResultsScreen(query: String, nav: Navigator) {
    val graph = LocalGraph.current
    val employee = LocalEmployee.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    var draft by rememberSaveable(query) { mutableStateOf(query) }
    var attempt by remember { mutableStateOf(0) }
    var state by remember(query) { mutableStateOf<ResultsState>(if (query.isBlank()) ResultsState.Empty else ResultsState.Loading("Шукаємо…")) }
    // Кількість у своєму магазині для рядків результатів — за артикулом (залишки 1С).
    val own = remember(query) { mutableStateMapOf<String, Double>() }
    // Скільки всього знайшов сайт, поки догружаємо решту сторінок («Перші N з M»).
    var total by remember(query) { mutableStateOf<Int?>(null) }

    LaunchedEffect(query, attempt) {
        if (query.isBlank()) return@LaunchedEffect
        state = ResultsState.Loading("Шукаємо…")
        val connected = deviceOnline()
        val snapshot = employee?.let { graph.offlineStock.load(it.shopId) }
        // Штрихкод уже прив'язали й картку бачили — без мережі відкриваємо збережену.
        if (!connected) graph.prefs.rememberedProduct(query.trim())?.let { nav.replace(Screen.Product(it, null, query.trim())); return@LaunchedEffect }
        val matches = snapshot?.search(query).orEmpty()
        // Офлайн-збіги — одразу, поки звичайний пошук на сайті ще йде; потім — відповідь сайту.
        if (connected && matches.isNotEmpty()) state = ResultsState.Offline(snapshot?.updatedAt, matches, searchingSite = true)
        val online = when {
            !connected -> null
            snapshot == null -> lookupOnline(graph, employee, query) { state = ResultsState.Loading(it) }
            // Мережа без інтернету може «висіти» довго — тоді лишаємо офлайн.
            else -> withTimeoutOrNull(20_000L) { lookupOnline(graph, employee, query) { state = ResultsState.Loading(it) } }
        }
        // Сайт недоступний або нічого не знайшов — товари сайту, які вже відкривали з інтернетом.
        val saved = if (siteMissed(online)) graph.repo.savedSearch(query) else emptyList()
        state = searchWithOffline(online, matches, snapshot?.updatedAt, query, saved)
        // Сайт знайшов більше, ніж прийшло першою відповіддю: догружаємо всі товари сторінками.
        val first = (state as? ResultsState.Done)?.result as? LookupResult.Many ?: return@LaunchedEffect
        if (first.via !is Via.Direct || !ua.chudo.shared.data.SearchPages.hasMore(first.items.size)) return@LaunchedEffect
        var items = first.items
        try {
            val (page1, found) = graph.repo.searchPage(query, 1)
            total = found
            items = ua.chudo.shared.data.SearchPages.merge(items, page1) { it.id }
            state = ResultsState.Done(first.copy(items = items))
            for (chunk in (2..ua.chudo.shared.data.SearchPages.pages(found ?: 0)).chunked(ua.chudo.shared.data.SearchPages.PARALLEL)) {
                val more = kotlinx.coroutines.coroutineScope {
                    chunk.map { p -> async { optional { graph.repo.searchPage(query, p).first }.orEmpty() } }.awaitAll()
                }
                items = ua.chudo.shared.data.SearchPages.merge(items, more.flatten()) { it.id }
                state = ResultsState.Done(first.copy(items = items))
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            // Не догрузили — лишаємо те, що вже є.
        } finally {
            total = null
        }
    }
    // Назву запиту — в історію пошуку.
    LaunchedEffect(query) { if (query.isNotBlank()) nav.searchHistory = withQuery(nav.searchHistory, query) }
    // Порожній пошук — курсор у полі й клавіатура одразу.
    LaunchedEffect(Unit) { if (query.isBlank()) runCatching { focus.requestFocus(); keyboard?.show() } }
    // Один товар — одразу відкриваємо картку замість результатів.
    LaunchedEffect(state) {
        val r = (state as? ResultsState.Done)?.result
        if (r is LookupResult.Single) {
            val bc = r.barcode.takeIf { r.via is Via.UpcArticle || r.via is Via.UpcTitle || r.via is Via.StockArticle || r.via is Via.StockName }
            nav.replace(Screen.Product(r.urlKey, bc, r.barcode))
        }
    }
    LaunchedEffect(state) {
        val many = (state as? ResultsState.Done)?.result as? LookupResult.Many ?: return@LaunchedEffect
        val shopId = employee?.shopId ?: return@LaunchedEffect
        // Один запит на весь список: кількість у своєму магазині за артикулом (залишки 1С).
        val articles = many.items.mapNotNull { it.article?.takeIf(String::isNotBlank) }
            .filter { stockArticleKey(it) !in own }.distinct()
        if (articles.isEmpty() || !graph.stock.available) return@LaunchedEffect
        try {
            own.putAll(graph.stock.ownByArticles(shopId, articles))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Немає зв’язку з базою залишків — лишаємо наявність із сайту.
        }
    }
    fun submit() {
        val clean = draft.trim()
        if (clean.isNotEmpty()) {
            keyboard?.hide()
            if (clean != query) nav.replace(Screen.Results(clean))
        }
    }

    val m = Mine.colors
    Column(Modifier.fillMaxSize().background(m.bg).safeDrawingPadding().imePadding()) {
        ResultsHeader(draft, { draft = it }, { nav.back() }, ::submit, focus) {
            if (query.isNotEmpty()) nav.replace(Screen.Results("")) else draft = ""
        }
        Box(Modifier.fillMaxSize()) {
            AnimatedContent(targetState = state, label = "results", contentKey = { it::class }) { s ->
                when (s) {
                    ResultsState.Empty -> SearchHistory(
                        nav.searchHistory, onSearch = { nav.replace(Screen.Results(it)) }, onClear = { nav.searchHistory = emptyList() },
                    )
                    is ResultsState.Loading -> SearchLoading(s.step)
                    is ResultsState.Failed -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        ErrorState(s.error, Core.siteSearchUrl(query)) { attempt++ }
                    }
                    is ResultsState.Stock -> StockResult(s.availability, employee?.let(NetworkAvailability::seesNetwork) == true)
                    is ResultsState.Offline -> OfflineResults(s, nav) { attempt++ }
                    is ResultsState.Done -> when (val r = s.result) {
                        is LookupResult.Single -> SearchLoading("Відкриваємо товар…")
                        is LookupResult.Many -> ManyList(r, own, nav, total)
                        is LookupResult.NotFound -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                            HighlightMatches(r.query, r.barcode)
                            SearchEmptyState(
                                Res.drawable.ic_redesign_package_search,
                                title = "Нічого не знайшли",
                                message = "Перевірте цифри або шукайте за артикулом. Товар може бути відсутній на сайті мережі.",
                                top = 48,
                            ) {
                                SearchChip("Ввести штрихкод вручну") {
                                    draft = ""
                                    runCatching { focus.requestFocus(); keyboard?.show() }
                                }
                                Text(
                                    "Шукати на сайті",
                                    Modifier.clickable { openUrl(Core.siteSearchUrl(r.query)) }.padding(8.dp),
                                    fontSize = 14.sp, color = m.link,
                                )
                                if (r.triedArticles.isNotEmpty()) Text(
                                    "Перевірили артикули: ${r.triedArticles.joinToString()}",
                                    fontSize = 13.sp, color = m.textTertiary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Пошук на сайті; штрихкод, якого немає на сайті, але є в 1С, — залишки з 1С. */
private suspend fun lookupOnline(graph: AppGraph, employee: Employee?, query: String, onStep: (String) -> Unit): ResultsState {
    val classified = Core.classifyQuery(query)
    // Код 1С (BOC…) — товар із залишків чи довідника, далі шукаємо його на сайті за штрихкодом і артикулом.
    val code1C = query.trim().takeIf { ua.chudo.shared.data.StockSearch.isCode(it) }
    val stock = if ((Core.isBarcode(classified.kind) || code1C != null) && employee != null && graph.stock.available) {
        try {
            if (code1C != null) graph.stock.byCodeOrKnown(employee.shopId, code1C)
            else graph.stock.byBarcode(employee.shopId, classified.normalized)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    } else null
    val siteQuery = if (code1C != null) stock?.barcode?.takeIf(String::isNotBlank) ?: query else query
    return try {
        // Штрихкод є в 1С — артикул звідти йде на сайт раніше за UPCitemdb (точніше й без ліміту запитів).
        val result = graph.repo.lookup(siteQuery, onStep, articles = listOfNotNull(stock?.item?.article), names = listOfNotNull(stock?.item?.name))
        if (result is LookupResult.NotFound && stock != null) ResultsState.Stock(stock) else ResultsState.Done(result)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        stock?.let { ResultsState.Stock(it) } ?: ResultsState.Failed(e.toUiError())
    }
}

@Composable
private fun OfflineResults(result: ResultsState.Offline, nav: Navigator, onRetry: () -> Unit) {
    val m = Mine.colors
    val matches = result.matches
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            val date = result.updatedAt?.let(::formatDateTime)
            Row(
                Modifier.padding(horizontal = 16.dp).fillMaxWidth()
                    .background(m.warningTint, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(painterResource(Res.drawable.ic_redesign_triangle_alert), null, Modifier.padding(top = 1.dp).size(18.dp), tint = m.warningText)
                Text(
                    date?.let { if (result.searchingSite) "Шукаємо на сайті… Поки — залишки вашого магазину" else "Офлайн · залишки вашого магазину" }
                        ?: "Офлайн-каталог недоступний. Завантажте залишки в налаштуваннях сканера, коли з’явиться інтернет.",
                    fontSize = 14.sp, lineHeight = 19.6.sp, color = m.warningText,
                )
            }
        }
        if (matches.isEmpty()) item {
            SearchEmptyState(
                Res.drawable.ic_redesign_package_search,
                title = if (result.updatedAt == null) "Немає з’єднання" else "Нічого не знайшли",
                message = if (result.updatedAt == null) "Підключіться до інтернету, щоб завантажити каталог." else "Спробуйте іншу назву, артикул або штрихкод.",
                top = 48,
            ) { SearchChip("Повторити пошук", onClick = onRetry) }
        } else item {
            SearchSection("${matches.size} ${goodsWord(matches.size)}")
            HorizontalDivider(color = m.line)
        }
        items(matches.take(200), key = { it.barcode }) { item ->
            Row(
                Modifier.fillMaxWidth().background(m.card).clickable { nav.go(Screen.StockItem(item.barcode)) }
                    .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(48.dp).background(m.surface, RoundedCornerShape(12.dp)).border(1.dp, m.line, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) { SearchIcon(Res.drawable.ic_redesign_package, 22) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(item.name.ifBlank { item.barcode }, fontSize = 15.sp, lineHeight = 19.5.sp, fontWeight = FontWeight.Medium, color = m.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOf(item.article.takeIf(String::isNotBlank)?.let { "арт. $it" }, item.code, item.barcode)
                            .filterNotNull().filter(String::isNotBlank).distinct().joinToString(" · "),
                        fontSize = 13.sp, color = m.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    ua.chudo.shared.data.stockLabel(item.qty, ua.chudo.shared.data.StockCounts.visible, ::qtyText),
                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    color = when {
                        item.qty <= 0 -> m.textTertiary
                        item.qty <= 2 -> m.warningText
                        else -> m.success
                    },
                )
            }
            HorizontalDivider(color = m.line)
        }
    }
}

/** Товару немає на сайті, але він є в 1С: назва, коди й залишки. */
@Composable
private fun StockResult(stock: NetAvailability, showNetwork: Boolean) {
    val m = Mine.colors
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stock.item.name.ifBlank { stock.barcode }, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, color = m.text)
            ProductCodes(stock.item.article, stock.barcode, stock.item.code)
            Text("Товару немає на сайті мережі — показуємо залишки магазинів.", Modifier.padding(top = 4.dp), fontSize = 13.sp, color = m.textSecondary)
            val graph = LocalGraph.current
            val shopPrice by androidx.compose.runtime.produceState<Double?>(null, stock.item.code) {
                value = stock.item.code.trim().ifEmpty { null }?.let { c -> optional { graph.stock.storePrice(c) } }
            }
            shopPrice?.let { StorePrice(it, null) }
        }
        NetworkStockCard(stock, Modifier.padding(horizontal = 16.dp).fillMaxWidth(), showNetwork = showNetwork)
        StockPrintButton(stock)
    }
}

/**
 * «Друкувати цінник» для товару, якого немає на сайті, але він є в 1С:
 * ціна магазину (роздрібна 1С), назва й коди — з 1С. Немає ціни магазину — не друкуємо.
 */
@Composable
private fun StockPrintButton(stock: NetAvailability) {
    val graph = LocalGraph.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var busy by remember(stock.barcode) { mutableStateOf(false) }
    var note by remember(stock.barcode) { mutableStateOf<String?>(null) }
    var tag by remember(stock.barcode) { mutableStateOf<ua.chudo.shared.print.PriceTag?>(null) }
    Column(Modifier.padding(16.dp)) {
        AppButton(
            onClick = {
                busy = true; note = null
                scope.launch {
                    val price = stock.item.code.trim().ifEmpty { null }?.let { c -> optional { graph.stock.storePrice(c) } }
                    val t = ua.chudo.shared.print.TagData.merge(
                        null, ua.chudo.shared.print.TagData.OneC(stock.barcode, stock.item.name, stock.item.code, stock.item.article), stock.barcode, price,
                    )
                    busy = false
                    if (t.price.isBlank()) note = "Немає ціни магазину — цінник не друкується" else tag = t
                }
            },
            modifier = Modifier.fillMaxWidth(), enabled = !busy,
        ) { Text(if (busy) "Шукаю ціну…" else "Друкувати цінник", fontSize = 17.sp) }
        note?.let { Text(it, Modifier.padding(top = 6.dp), fontSize = 14.sp, color = Mine.colors.warningText) }
    }
    tag?.let { t -> PrintSheet(listOf(t), onDismiss = { tag = null }, onDone = { tag = null }) }
}

/** Залишки мережі з 1С: свій магазин великим шрифтом, магазини міста з кількостями, дата оновлення. */
@Composable
internal fun NetworkStockCard(av: NetAvailability, modifier: Modifier = Modifier, showNetwork: Boolean = true) {
    val graph = LocalGraph.current
    val m = Mine.colors
    Surface(modifier, shape = RoundedCornerShape(20.dp), color = m.card, contentColor = m.text, border = BorderStroke(1.dp, m.line)) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Text("У вашому магазині", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = m.textSecondary)
            val own = av.own
            if (own != null) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        ua.chudo.shared.data.stockBig(own, ua.chudo.shared.data.StockCounts.visible, ::qtyText), style = PriceStyle, fontWeight = FontWeight.ExtraBold, fontSize = 48.sp, lineHeight = 52.sp,
                        color = if (own > 0) m.success else m.logout,
                    )
                    if (ua.chudo.shared.data.StockCounts.visible) Text(" шт", Modifier.padding(bottom = 8.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Text(
                    "Магазин ще не прив'язано до складу — це робить адмін залишків.",
                    Modifier.padding(top = 6.dp), fontSize = 15.sp, lineHeight = 20.sp, color = m.warningText,
                )
            }
            if (showNetwork && av.cityName != null) {
                Text(
                    "У магазинах міста · ${av.cityName}",
                    Modifier.padding(top = 14.dp, bottom = 4.dp), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = m.textSecondary,
                )
                if (av.city.isEmpty()) {
                    Text("В інших магазинах міста немає.", fontSize = 15.sp, color = m.textSecondary)
                } else {
                    av.city.forEachIndexed { i, s ->
                        if (i > 0) HorizontalDivider(color = m.line)
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(s.name, Modifier.weight(1f), fontSize = 15.sp, lineHeight = 20.sp)
                            Text("${qtyText(s.qty)} шт", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            graph.stock.stamp(av.updatedAt)?.let {
                Text(it, Modifier.padding(top = 12.dp), fontSize = 13.sp, color = m.textSecondary)
            }
        }
    }
}

@Composable
private fun HighlightMatches(query: String, barcode: String?) {
    val auth = LocalGraph.current.auth
    val m = Mine.colors
    val matches by produceState<List<ProductHighlight>>(emptyList(), query, barcode) {
        if (auth.hasHighlights) {
            value = try {
                auth.productHighlights(barcode, query.takeIf { barcode == null })
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
    if (matches.isNotEmpty()) {
        SearchSection("Є в акціях і новинках")
        HorizontalDivider(color = m.line)
    }
    matches.forEach { HighlightProductRow(it) }
}

/** Рядок акції чи новинки: значок товару, назва, коди; праворуч — «Новинка» або ціна й дата акції. */
@Composable
private fun HighlightProductRow(product: ProductHighlight) {
    val m = Mine.colors
    val codes = listOfNotNull(
        product.article.takeIf { it.isNotBlank() }?.let { "арт. $it" },
        product.barcode.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().background(m.card).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        val shape = RoundedCornerShape(12.dp)
        Box(Modifier.size(48.dp).background(m.surface, shape).border(1.dp, m.line, shape), contentAlignment = Alignment.Center) {
            SearchIcon(Res.drawable.ic_redesign_package, 22)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(product.name, fontSize = 15.sp, lineHeight = 19.5.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, color = m.text)
            if (codes.isNotBlank()) Text(codes, fontSize = 13.sp, color = m.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (product.kind == "new") Badge("Новинка", m.infoTint, m.info)
        else Column(horizontalAlignment = Alignment.End) {
            product.promoPrice?.let { Text(productPrice(it), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = m.text) }
            product.endsOn?.takeIf(String::isNotBlank)?.let { Text("До $it", fontSize = 13.sp, color = m.textTertiary) }
            if (product.promoPrice == null && product.endsOn.isNullOrBlank()) Badge("Акція", m.danger, m.onDanger)
        }
    }
    HorizontalDivider(color = m.line)
}

@Composable
private fun Badge(label: String, background: Color, color: Color) {
    Box(Modifier.height(22.dp).background(background, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ResultsHeader(
    query: String,
    onQuery: (String) -> Unit,
    onBack: () -> Unit,
    onSubmit: () -> Unit,
    focus: FocusRequester,
    onClear: () -> Unit,
) {
    val m = Mine.colors
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().height(64.dp).padding(start = 4.dp, end = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
            Icon(painterResource(Res.drawable.ic_redesign_chevron_left), "Назад", Modifier.size(24.dp), tint = m.textSecondary)
        }
        Row(
            Modifier.weight(1f).height(42.dp).clip(shape).background(m.card).border(1.dp, m.outline, shape).padding(start = 12.dp, end = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            SearchIcon(Res.drawable.ic_redesign_search, 18)
            BasicTextField(
                query, onQuery, modifier = Modifier.weight(1f).typing(query, onQuery, ImeAction.Search, onSubmit, m.text, m.accent).focusRequester(focus).semantics { contentDescription = "Пошук" },
                singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(color = typedColor(m.text)),
                cursorBrush = SolidColor(m.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                decorationBox = { field ->
                    if (query.isEmpty()) Text(
                        "Штрихкод, артикул, назва", color = m.textTertiary,
                        style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    field()
                },
            )
            if (query.isNotEmpty()) IconButton(onClick = onClear, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(Res.drawable.ic_redesign_x), "Очистити", Modifier.size(16.dp), tint = m.textTertiary)
            }
        }
    }
}

/** Assist chip M3: висота чипів застосунку, 8 dp, рамка. */
@Composable
private fun SearchChip(label: String, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier.height(ChipHeight).clip(shape).border(1.dp, c.outlineVariant, shape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
    }
}

@Composable
private fun SearchHistory(history: List<String>, onSearch: (String) -> Unit, onClear: () -> Unit) {
    val m = Mine.colors
    LazyColumn {
        item { SearchSection("Ви шукали", if (history.isNotEmpty()) onClear else null) }
        if (history.isEmpty()) item { SearchEmptyState(Res.drawable.ic_redesign_history, message = "Тут з’являться останні запити") }
        else {
            item { HorizontalDivider(color = m.line) }
            items(history) { query ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).background(m.card)
                        .clickable { onSearch(query) }.padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(Res.drawable.ic_redesign_history), null, Modifier.size(18.dp), tint = m.text)
                    Text(query, Modifier.weight(1f), fontSize = 15.sp, color = m.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    SearchIcon(Res.drawable.ic_redesign_arrow_up_down, 16)
                }
                HorizontalDivider(color = m.line)
            }
        }
        item {
            SearchSection("Шукати можна за")
            Text(
                "штрихкодом (13 цифр), артикулом, кодом товару (BOC…) або словами з назви.",
                Modifier.padding(horizontal = 16.dp), fontSize = 14.sp, color = m.textTertiary,
            )
        }
    }
}

@Composable
private fun SearchSection(title: String, onClear: (() -> Unit)? = null) {
    val m = Mine.colors
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = m.textSecondary)
        if (onClear != null) Text("Очистити", Modifier.clickable(onClick = onClear), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = m.link)
    }
}

@Composable
private fun SearchIcon(icon: DrawableResource, size: Int) {
    Icon(painterResource(icon), null, Modifier.size(size.dp), tint = Mine.colors.textTertiary)
}

@Composable
private fun SearchEmptyState(
    icon: DrawableResource,
    message: String,
    title: String? = null,
    top: Int = 32,
    actions: @Composable () -> Unit = {},
) {
    val m = Mine.colors
    Column(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = top.dp, bottom = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(48.dp).background(m.surface, CircleShape).border(1.dp, m.line, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(20.dp), tint = m.textSecondary)
        }
        if (title != null) Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = m.text)
        Text(message, Modifier.padding(horizontal = 18.dp), fontSize = 14.sp, color = m.textSecondary, textAlign = TextAlign.Center)
        actions()
    }
}

@Composable
private fun SearchLoading(step: String) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(Modifier.size(48.dp), strokeWidth = 4.dp, color = Mine.colors.accent)
        Spacer(Modifier.height(20.dp))
        AnimatedContent(step, label = "step") { Text(it, fontSize = 16.sp, color = Mine.colors.textSecondary) }
    }
}

/** Порожній екран або помилка: кругла іконка, що сталося й кнопки. */
@Composable
internal fun MessageState(
    icon: ImageVector,
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    primary: Pair<String, () -> Unit>? = null,
    secondary: Pair<String, () -> Unit>? = null,
) {
    val m = Mine.colors
    Column(modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(80.dp).clip(CircleShape).background(m.accentTone), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(36.dp), tint = m.accent)
        }
        Spacer(Modifier.height(20.dp))
        Text(title, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, color = m.text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(text, fontSize = 15.sp, lineHeight = 22.sp, color = m.textSecondary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        primary?.let { (label, action) -> AuthPrimaryButton(label, busy = false, onClick = action) }
        secondary?.let { (label, action) ->
            Spacer(Modifier.height(10.dp))
            AppOutlinedButton(onClick = action, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text(label) }
        }
    }
}

@Composable
internal fun ErrorState(error: UiError, siteUrl: String?, onRetry: () -> Unit) {
    MessageState(
        icon = Icons.Rounded.CloudOff,
        title = error.title,
        text = error.hint,
        primary = "Спробувати ще раз" to onRetry,
        secondary = if (error.openSite && siteUrl != null) "Відкрити сайт" to { openUrl(siteUrl) } else null,
    )
}

@Composable
private fun ManyList(r: LookupResult.Many, own: Map<String, Double>, nav: Navigator, total: Int? = null) {
    val m = Mine.colors
    var selected by rememberSaveable(r.query) { mutableStateOf<String?>(null) }
    val barcode = r.barcode.takeIf { r.via !is Via.Direct }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Широкий екран (iPad, комп'ютер): список ліворуч, картка праворуч.
        val split = maxWidth >= 820.dp
        Row(Modifier.fillMaxSize()) {
            LazyColumn(if (split) Modifier.weight(0.42f) else Modifier.fillMaxSize()) {
                item {
                    // Поки догружаємо — «Перші 120 з 1 162», потім — «1162 товари».
                    SearchSection(total?.takeIf { it > r.items.size }?.let { "Перші ${r.items.size} з ${ua.chudo.shared.data.groupThousands(it)}" } ?: "${r.items.size} ${goodsWord(r.items.size)}")
                    viaNote(r.via)?.let { ViaNote(it) }
                    if (r.items.isNotEmpty()) HorizontalDivider(color = m.line)
                }
                if (r.items.isEmpty()) item { SearchEmptyState(Res.drawable.ic_redesign_package_search, message = "Нічого не знайшли") }
                items(r.items, key = { it.id }) { item ->
                    ManyRow(item, split && item.urlKey == (selected ?: r.items.firstOrNull()?.urlKey), own) {
                        if (split) selected = item.urlKey else { ProductBrowse.ofKeys(r.items.map { it.urlKey }); nav.go(Screen.Product(item.urlKey, barcode)) }
                    }
                }
            }
            if (split) {
                val active = r.items.firstOrNull { it.urlKey == selected } ?: r.items.firstOrNull()
                if (active != null) Surface(Modifier.weight(0.58f), color = m.card) {
                    androidx.compose.runtime.key(active.urlKey) { ProductScreen(active.urlKey, barcode, nav, embedded = true) }
                }
            }
        }
    }
}

@Composable
private fun ManyRow(item: ProductSummary, selected: Boolean, own: Map<String, Double>, onClick: () -> Unit) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().background(if (selected) m.surface else m.card).clickable(onClick = onClick)
            .then(if (selected) Modifier.drawBehind { drawRect(m.accent, size = androidx.compose.ui.geometry.Size(3.dp.toPx(), size.height)) } else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        val shape = RoundedCornerShape(12.dp)
        Box(Modifier.size(48.dp).clip(shape).background(m.surface).border(1.dp, m.line, shape), contentAlignment = Alignment.Center) {
            if (item.image.isNullOrBlank()) SearchIcon(Res.drawable.ic_redesign_package, 22)
            else AsyncImage(item.image, null, Modifier.fillMaxSize().background(Color.White).padding(4.dp), contentScale = ContentScale.Fit)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.name, fontSize = 15.sp, lineHeight = 19.5.sp, fontWeight = FontWeight.Medium, color = m.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            item.article?.takeIf { it.isNotBlank() }?.let { Text("арт. $it", fontSize = 13.sp, color = m.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val price = item.price
            price?.let { Text(productPrice(it.finalPrice), style = PriceStyle.copy(fontSize = 16.sp), color = m.text) }
            if (price != null && price.regularPrice > price.finalPrice + 0.001) {
                Text(productPrice(price.regularPrice), fontSize = 13.sp, color = m.textTertiary, textDecoration = TextDecoration.LineThrough)
            }
            // Залишок свого магазину — кольоровою пігулкою; немає даних 1С — наявність із сайту.
            own[stockArticleKey(item.article)]?.let { ShopQtyPill(it) } ?: run {
                val available = item.stock == StockStatus.IN_STOCK
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(8.dp).background(if (available) m.success else m.outline, CircleShape))
                    Text(
                        when (item.stock) {
                            StockStatus.IN_STOCK -> "Є на сайті"
                            StockStatus.OUT_OF_STOCK -> "Немає на сайті"
                            StockStatus.UNKNOWN -> "Невідомо"
                        },
                        fontSize = 13.sp, color = if (available) m.success else m.textTertiary,
                    )
                }
            }
        }
    }
    HorizontalDivider(color = m.line)
}

/** «4 шт» зеленим, «1 шт» бурштиновим, «немає» сірим — залишок свого магазину з 1С. */
@Composable
internal fun ShopQtyPill(qty: Double) {
    val m = Mine.colors
    val (tone, ink) = when {
        qty <= 0 -> m.surface to m.textTertiary
        qty <= 2 -> m.warningTint to m.warningText
        else -> m.successTint to m.success
    }
    Box(Modifier.padding(top = 2.dp).height(24.dp).background(tone, RoundedCornerShape(50)).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
        Text(ua.chudo.shared.data.stockLabel(qty, ua.chudo.shared.data.StockCounts.visible, ::qtyText), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = ink, maxLines = 1)
    }
}

@Composable
private fun ViaNote(text: String) {
    Surface(Modifier.padding(horizontal = 16.dp), shape = RoundedCornerShape(14.dp), color = Mine.colors.accentTone, contentColor = Mine.colors.text) {
        Text(text, Modifier.padding(12.dp), fontSize = 14.sp, lineHeight = 20.sp)
    }
}
