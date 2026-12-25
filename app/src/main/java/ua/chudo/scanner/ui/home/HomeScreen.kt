package ua.chudo.scanner.ui.home

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import ua.chudo.scanner.R
import ua.chudo.scanner.chudoApp
import ua.chudo.scanner.data.Cart
import ua.chudo.scanner.data.Employee
import ua.chudo.scanner.data.HighlightKind
import ua.chudo.scanner.data.HistoryItem
import ua.chudo.scanner.data.OrderStage
import ua.chudo.scanner.ui.common.MineSearchField
import ua.chudo.scanner.ui.common.ProductImage
import ua.chudo.scanner.ui.common.StatusDot
import ua.chudo.scanner.ui.theme.Mine
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
    employee: Employee,
    /** Пошук прямо на головній: набрали й натиснули «Пошук» на клавіатурі — результати за запитом. */
    onSearch: (String) -> Unit,
    onLabels: () -> Unit,
    onOpenProduct: (String) -> Unit,
    onHistory: () -> Unit,
    onNotifications: () -> Unit,
    onOrders: () -> Unit,
    onCart: () -> Unit,
    onHighlights: ((HighlightKind) -> Unit)?,
) {
    val app = LocalContext.current.chudoApp
    val prefs = app.prefs
    val cart by app.cart.lines.collectAsStateWithLifecycle()
    val region by prefs.region.collectAsStateWithLifecycle()
    val history by prefs.history.collectAsStateWithLifecycle()
    val orders by app.orders.orders.collectAsStateWithLifecycle()
    ua.chudo.scanner.ui.orders.RefreshOrders(app.orders, employee.shopId, everyMs = 120_000)
    var newCount by remember(employee.uid) { mutableStateOf<Long?>(null) }
    var promoCount by remember(employee.uid) { mutableStateOf<Long?>(null) }
    LaunchedEffect(employee.uid, onHighlights != null) {
        if (onHighlights != null) kotlinx.coroutines.supervisorScope {
            launch {
                newCount = highlightCount(HighlightKind.NEW)
            }
            launch {
                while (true) {
                    try {
                        val code = runCatching { app.networkLookup.storeCode(employee.shopId) }.getOrNull()
                        promoCount = app.promoSheet.read().count { it.isActive() && it.appliesTo(code) }.toLong()
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        if (promoCount == null) promoCount = highlightCount(HighlightKind.PROMO)
                    }
                    kotlinx.coroutines.delay(ua.chudo.scanner.data.PromoSheet.REFRESH_MS)
                }
            }
        }
    }
    LaunchedEffect(Unit) { app.repository.fillHistoryBadges() }
    var query by rememberSaveable { mutableStateOf("") }
    var stockAt by remember(employee.shopId) { mutableStateOf<Date?>(null) }

    LaunchedEffect(employee.shopId) {
        stockAt = runCatching { app.networkLookup.lastUpdated() }.getOrNull()
            ?: runCatching { app.shopStock.info(employee.shopId)?.updatedAt }.getOrNull()
        stockAt?.let { app.prefs.addActivity(employee, ua.chudo.scanner.data.ActivityKind.STOCK, "Залишки оновлено", employee.shop, it.time) }
    }

    val activityRevision by app.prefs.activityRevision.collectAsStateWithLifecycle()
    // Кошики від продавців (касиру) — з сервера, раз на 30 с, поки відкрита головна.
    val handoffs by app.handoffs.list.collectAsStateWithLifecycle()
    ua.chudo.scanner.ui.profile.PollHandoffs(employee)
    val unread = remember(employee, activityRevision, stockAt, handoffs) {
        handoffs.any { !it.read } ||
            ua.chudo.scanner.ui.profile.hasUnreadNotifications(app.prefs.activities(employee), app.prefs.notificationsReadAt(employee))
    }
    HomeContent(
        HomeUi(
            region = region.name,
            unreadNotifications = unread,
            shop = employee.shop,
            stockAt = stockAt,
            query = query,
            history = history,
            own = ua.chudo.scanner.ui.common.rememberShopStock(employee.shopId, history.take(3).map { it.article }),
            newOrders = orders.count { it.stage == OrderStage.NEW },
            cartUnits = Cart.units(cart),
            labels = app.labels.items.collectAsStateWithLifecycle().value.size,
            // Кількість на плитках — лише кому ввімкнув адмін мережі («Бачить кількість новинок і акцій»).
            newCount = newCount?.takeIf { employee.seesHighlightCounts },
            promoCount = promoCount?.takeIf { employee.seesHighlightCounts },
            ordersDemo = app.orders.demo,
            cartTotal = Cart.total(cart).takeIf { cart.all { line -> line.priceKop != null } },
            greeting = remember(employee.name) {
                greeting(employee.name, java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY))
            },
        ),
        onQuery = { query = it },
        onSubmit = { homeQuery(query)?.let { q -> onSearch(q); query = "" } },
        onLabels = onLabels,
        onHistory = onHistory,
        onNotifications = onNotifications,
        onOrders = onOrders,
        onCart = onCart,
        onHighlights = onHighlights,
        onOpenProduct = onOpenProduct,
        banner = {
            val update by app.updater.state.collectAsStateWithLifecycle()
            val scope = rememberCoroutineScope()
            UpdateBanner(update) { scope.launch { app.updater.download() } }
        },
    )
}

data class HomeUi(
    val region: String,
    val shop: String,
    val stockAt: Date?,
    val query: String,
    val history: List<HistoryItem>,
    val newOrders: Int,
    val cartUnits: Int = 0,
    /** Товарів у списку «Друк цінників», ще не надрукованих. */
    val labels: Int = 0,
    val newCount: Long? = null,
    val promoCount: Long? = null,
    val ordersDemo: Boolean = false,
    val cartTotal: Long? = null,
    /** «Доброго ранку, Олено» — вітання продавця на головній. */
    val greeting: String = "",
    /** Червона точка на дзвіночку. */
    val unreadNotifications: Boolean = false,
    /** Наявність «Нещодавніх» у своєму магазині за артикулом. */
    val own: Map<String, Double> = emptyMap(),
)

/** «Цінники до друку · 3» — набраний у сканері список чекає; дотик — «Друк цінників». */
@Composable
private fun LabelsWaiting(count: Int, onClick: () -> Unit) {
    val m = Mine.colors
    Row(
        Modifier.padding(top = 8.dp).fillMaxWidth().heightIn(min = 48.dp).clip(Mine.pillShape).background(m.card)
            .clickable(onClickLabel = "Відкрити список цінників", onClick = onClick).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        HomeIcon(R.drawable.ic_redesign_printer, 20, m.link)
        Text("Цінники до друку · $count", Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = m.text)
        HomeIcon(R.drawable.ic_redesign_chevron_right, 18, m.textTertiary)
    }
}

/** «Доступна нова версія 3.2.0 · Оновити» → завантаження з прогресом → системне встановлення. */
@Composable
fun UpdateBanner(state: ua.chudo.scanner.data.UpdateState, onUpdate: () -> Unit) {
    val m = Mine.colors
    val (title, note, button, progress) = when (state) {
        is ua.chudo.scanner.data.UpdateState.Available -> Quad("Доступна нова версія ${state.info.version}", "Оновлення займе хвилину", "Оновити", null)
        is ua.chudo.scanner.data.UpdateState.Downloading -> Quad("Завантажую ${state.info.version}…", "${(state.progress * 100).toInt()}%", null, state.progress)
        is ua.chudo.scanner.data.UpdateState.NeedPermission -> Quad(
            "Дозволь встановлення", "У налаштуваннях увімкни «Дозволити з цього джерела» для ЧудоСкан і повернись", "Встановити", null,
        )
        is ua.chudo.scanner.data.UpdateState.Ready -> Quad("Версія ${state.info.version} завантажена", "Натисни «Встановити» у вікні Android", "Встановити", null)
        is ua.chudo.scanner.data.UpdateState.Failed -> Quad("Оновлення не завантажилось", state.message, "Ще раз", null)
        ua.chudo.scanner.data.UpdateState.None -> return
    }
    Surface(Modifier.padding(top = 14.dp).fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = m.accentTone, contentColor = m.text) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(note, fontSize = 14.sp, lineHeight = 19.sp, color = m.textSecondary)
                }
                if (button != null) {
                    Spacer(Modifier.width(10.dp))
                    ua.chudo.scanner.ui.common.MineButton(button, onUpdate, tone = ua.chudo.scanner.ui.common.MineTone.ACCENT)
                }
            }
            if (progress != null) androidx.compose.material3.LinearProgressIndicator(
                progress = { progress }, modifier = Modifier.padding(top = 10.dp).fillMaxWidth(), color = m.accent, trackColor = m.line,
            )
        }
    }
}

private suspend fun highlightCount(kind: HighlightKind): Long? = try {
    ua.chudo.scanner.data.ProductHighlights.count(kind)
} catch (e: kotlinx.coroutines.CancellationException) {
    throw e
} catch (_: Exception) {
    null
}

private data class Quad(val a: String, val b: String, val c: String?, val d: Float?)

/** «Залишки оновлено» — без дати, часу й «1С» (рішення власника 04.12, 05.12); не завантажували — null. */
fun updatedText(at: Date?): String? = at?.let { "Залишки оновлено" }

@Composable
fun HomeContent(
    ui: HomeUi,
    onQuery: (String) -> Unit = {},
    onSubmit: () -> Unit = {},
    onOpenSearch: (() -> Unit)? = null,
    onLabels: () -> Unit = {},
    onHistory: () -> Unit = {},
    onNotifications: () -> Unit = {},
    onOrders: () -> Unit = {},
    onCart: () -> Unit = {},
    onHighlights: ((HighlightKind) -> Unit)? = null,
    onOpenProduct: (String) -> Unit = {},
    banner: @Composable () -> Unit = {},
) {
    val m = Mine.colors
    // Пошук — унизу, над навігацією: туди дістає великий палець однією рукою.
    Column(Modifier.fillMaxSize().background(m.bg).statusBarsPadding().imePadding()) {
    // Вміст займає всю висоту над пошуком: вільне місце дістається плиткам, на малому екрані — прокрутка.
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
    val viewport = maxHeight
    // Невисокий екран — компактні плитки (іконка ліворуч), щоб над ними вмістились «Нещодавні».
    val compact = viewport < HOME_COMPACT_BELOW
    // Скільки рядків «Нещодавніх» уміщається (рахує Layout; читається лише під час малювання).
    val shownRecent = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    androidx.compose.ui.layout.Layout(
        modifier = Modifier.fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState()),
        content = {
        Column {
            if (ui.greeting.isNotBlank()) Text(
                ui.greeting, Modifier.padding(start = Mine.spacing16, end = Mine.spacing16, top = Mine.spacing16),
                fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp, color = m.text,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            // Свій магазин — біла пігулка (лише підпис, без вибору), поруч кругла кнопка «Сповіщення».
            Row(
                Modifier.fillMaxWidth().padding(start = Mine.spacing16, end = Mine.spacing16, top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    Modifier.weight(1f).heightIn(min = 52.dp).clip(Mine.pillShape).background(m.card)
                        .padding(start = 8.dp, end = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(32.dp).background(m.accentTone, CircleShape), contentAlignment = Alignment.Center) {
                        HomeIcon(R.drawable.ic_redesign_store, 18, m.link)
                    }
                    Text(
                        ui.shop.ifBlank { ui.region }, Modifier.weight(1f),
                        fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    Modifier.size(52.dp).clip(CircleShape).background(m.card).clickable(onClickLabel = "Відкрити сповіщення", onClick = onNotifications),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_redesign_bell),
                        if (ui.unreadNotifications) "Сповіщення, є нові" else "Сповіщення",
                        Modifier.size(22.dp), tint = m.text,
                    )
                    if (ui.unreadNotifications) Box(
                        Modifier.align(Alignment.TopEnd).padding(top = 11.dp, end = 12.dp).size(10.dp)
                            .background(m.onDanger, CircleShape).border(2.dp, m.card, CircleShape),
                    )
                }
            }
            Column(Modifier.padding(start = Mine.spacing16, end = Mine.spacing16, top = 10.dp)) {
                // Час невідомий — без напису; висота рядка та сама, щоб екран не стрибав, коли час завантажиться.
                Row(
                    Modifier.heightIn(min = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Зелена крапка з ореолом — залишки свіжі.
                    if (ui.stockAt != null) Box(Modifier.size(14.dp).background(m.success.copy(alpha = 0.22f), CircleShape), contentAlignment = Alignment.Center) {
                        StatusDot(m.success, Modifier.size(8.dp))
                    }
                    Text(
                        updatedText(ui.stockAt).orEmpty(),
                        fontSize = 14.sp, color = m.textSecondary,
                    )
                }
                banner()
                if (ui.labels > 0) LabelsWaiting(ui.labels, onLabels)
            }
        }
        // «Нещодавні»: заголовок і кожен рядок — окремо, щоб Layout узяв лише ті, що вміщаються над плитками.
        if (ui.history.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(start = Mine.spacing16, end = Mine.spacing8, top = Mine.spacing12, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Нещодавні", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = m.text)
                androidx.compose.material3.TextButton(onClick = onHistory, modifier = Modifier.heightIn(min = 44.dp)) {
                    Text("Історія", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = m.info)
                }
            }
            // Рядки — одна біла картка з кутами 16. Скільки рядків уміститься, знає лише Layout нижче
            // ([shownRecent]), тому картку малюємо під час малювання: нижні кути — в останнього показаного.
            val card = m.card
            val line = m.line
            ui.history.take(3).forEachIndexed { i, product ->
                androidx.compose.runtime.key(product.urlKey) {
                    Box(
                        Modifier.padding(horizontal = Mine.spacing16).drawBehind {
                            val r = 16.dp.toPx()
                            val last = i == shownRecent.intValue - 1
                            val shape = RoundedCornerShape(
                                topStart = if (i == 0) r else 0f, topEnd = if (i == 0) r else 0f,
                                bottomStart = if (last) r else 0f, bottomEnd = if (last) r else 0f,
                            )
                            drawOutline(shape.createOutline(size, layoutDirection, this), card)
                            if (i > 0) drawLine(line, Offset(66.dp.toPx(), 0f), Offset(size.width, 0f), 1.dp.toPx())
                        },
                    ) {
                        RecentProductRow(product, onOpenProduct, ui.own[ua.chudo.scanner.data.stockArticleKey(product.article)], compact = true)
                    }
                }
            }
        }
            val cartDetail = if (ui.cartUnits == 0) "Порожній" else buildString {
                append("${ui.cartUnits} шт")
                ui.cartTotal?.let { append(" · ${Cart.money(it)}") }
            }
            // Плитки забирають усе вільне місце до пошуку (висоту задає Layout нижче).
            Column(
                Modifier.fillMaxSize()
                    .padding(start = Mine.spacing16, end = Mine.spacing16, top = Mine.spacing16, bottom = Mine.spacing12),
                verticalArrangement = Arrangement.spacedBy(Mine.spacing12),
            ) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Mine.spacing12)) {
                    QuickAction(
                        R.drawable.ic_redesign_clipboard_list, "Замовлення", orderDetail(ui), onOrders,
                        Modifier.weight(1f), accent = ui.newOrders > 0, badge = ui.newOrders, compact = compact,
                    )
                    QuickAction(R.drawable.ic_redesign_shopping_cart, "Кошик", cartDetail, onCart, Modifier.weight(1f), badge = ui.cartUnits, compact = compact)
                }
                onHighlights?.let { open ->
                    // «Новинки» відкривають лише новинки, «Акції» — лише акції свого магазину (окремі екрани, без перемикача).
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Mine.spacing12)) {
                        QuickAction(
                            R.drawable.ic_redesign_sparkles, "Новинки", ui.newCount?.let { "$it товарів" },
                            { open(HighlightKind.NEW) }, Modifier.weight(1f), compact = compact, iconBg = m.infoTint, iconTint = m.info,
                        )
                        QuickAction(
                            R.drawable.ic_redesign_badge_percent, "Акції", ui.promoCount?.let { "$it акцій" },
                            { open(HighlightKind.PROMO) }, Modifier.weight(1f), compact = compact, iconBg = m.danger, iconTint = m.onDanger,
                        )
                    }
                }
            }
        },
    ) { measurables, constraints ->
        // Плитки завжди видно повністю, без прокрутки: спершу шапка й мінімум плиток,
        // а «Нещодавні» — стільки рядків, скільки вміщається між ними (жодного — і заголовка немає).
        val loose = constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
        val tilesM = measurables.last()
        val header = measurables[0].measure(loose)
        // Мінімум — за вмістом плиток (крупний системний шрифт робить їх вищими), але не менше макетного.
        val minTiles = maxOf(
            homeTilesMin(onHighlights != null, compact).roundToPx(),
            tilesM.minIntrinsicHeight(constraints.maxWidth),
        )
        val history = fitHistory(measurables.subList(1, measurables.size - 1).map { it.measure(loose) }, viewport.roundToPx() - header.height - minTiles)
        shownRecent.intValue = (history.size - 1).coerceAtLeast(0)
        val top = header.height + history.sumOf { it.height }
        val tilesHeight = maxOf(minTiles, viewport.roundToPx() - top)
        val tiles = tilesM.measure(Constraints.fixed(constraints.maxWidth, tilesHeight))
        layout(constraints.maxWidth, top + tilesHeight) {
            header.place(0, 0)
            var y = header.height
            history.forEach { it.place(0, y); y += it.height }
            tiles.place(0, y)
        }
    }
    }
        // Відступ знизу — щоб піднята кнопка «Скан» не торкалась поля.
        Box(Modifier.fillMaxWidth().background(m.bg).padding(start = Mine.spacing16, end = Mine.spacing16, top = Mine.spacing8, bottom = ua.chudo.scanner.ui.common.ScanRaise + 10.dp)) {
            MineSearchField(
                ui.query, onQuery, "Штрихкод, артикул або назва", onSubmit,
                homeStyle = true, onOpenSearch = onOpenSearch,
            )
        }
    }
}

/**
 * «Нещодавні» над плитками: [parts] — заголовок і рядки; беремо заголовок і стільки рядків,
 * скільки вміщається в [budget]. Не вміщається жоден рядок — блоку немає зовсім.
 */
internal fun <T> fitHeights(parts: List<T>, height: (T) -> Int, budget: Int): List<T> {
    if (parts.size < 2) return emptyList()
    var used = height(parts[0])
    val rows = parts.drop(1).takeWhile { used += height(it); used <= budget }
    return if (rows.isEmpty()) emptyList() else listOf(parts[0]) + rows
}

private fun fitHistory(parts: List<androidx.compose.ui.layout.Placeable>, budget: Int) = fitHeights(parts, { it.height }, budget)

/** Плитка: звичайна 142 dp, компактна 76 dp; висота над пошуком менша за [HOME_COMPACT_BELOW] — компактні. */
private val HOME_TILE = 142.dp
private val HOME_TILE_COMPACT = 76.dp
private val HOME_COMPACT_BELOW = 704.dp

/** Мінімум блоку плиток: відступи 16 + 12, плитки, між рядами 12. */
private fun homeTilesMin(twoRows: Boolean, compact: Boolean) =
    (if (compact) HOME_TILE_COMPACT else HOME_TILE) * (if (twoRows) 2 else 1) + (if (twoRows) 40.dp else 28.dp)

private fun orderDetail(ui: HomeUi): String {
    if (ui.ordersDemo) return "Демо · ${ui.newOrders}"
    val count = ui.newOrders
    if (count == 0) return "Немає нових"
    val word = when {
        count % 100 in 11..14 -> "нових"
        count % 10 == 1 -> "нове"
        count % 10 in 2..4 -> "нові"
        else -> "нових"
    }
    return "$count $word на збір"
}

@Composable
private fun HomeIcon(@DrawableRes icon: Int, size: Int, tint: Color = Mine.colors.text) {
    Icon(painterResource(icon), null, Modifier.size(size.dp), tint = tint)
}

/**
 * Плитка швидкої дії як у прототипі: біла картка з кутами 22, іконка в колі 54 угорі, назва 21 жирним і підпис унизу.
 * [accent] — помаранчева плитка (є нові замовлення); лічильник [badge] — у куті (у компактній — на іконці).
 */
@Composable
private fun QuickAction(
    @DrawableRes icon: Int,
    title: String,
    detail: String?,
    onClick: () -> Unit,
    modifier: Modifier,
    accent: Boolean = false,
    badge: Int = 0,
    compact: Boolean = false,
    iconBg: Color = Mine.colors.accentTone,
    iconTint: Color = Mine.colors.link,
) {
    val m = Mine.colors
    val sub = if (accent) m.onAccent else m.textSecondary
    val circleBg = if (accent) Color.White.copy(alpha = 0.3f) else iconBg
    val circleTint = if (accent) m.onAccent else iconTint
    val counter: @Composable (Modifier) -> Unit = { mod ->
        Box(
            mod.heightIn(min = if (compact) 20.dp else 26.dp).widthIn(min = if (compact) 20.dp else 26.dp)
                .background(if (accent) Color(0xFF1C1C1E) else m.text, Mine.pillShape).padding(horizontal = if (compact) 5.dp else 7.dp),
            contentAlignment = Alignment.Center,
        ) { Text("$badge", fontSize = if (compact) 12.sp else 14.sp, fontWeight = FontWeight.Bold, color = if (accent) Color.White else m.bg) }
    }
    Surface(
        onClick = onClick, modifier = modifier.fillMaxHeight().heightIn(min = if (compact) HOME_TILE_COMPACT else HOME_TILE),
        shape = RoundedCornerShape(22.dp), color = if (accent) m.accent else m.card, contentColor = if (accent) m.onAccent else m.text,
    ) {
        Box {
            // Компактна: іконка ліворуч, назва й підпис праворуч — плитка вдвічі нижча.
            if (compact) Row(Modifier.fillMaxHeight().padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box {
                    Box(Modifier.size(44.dp).background(circleBg, CircleShape), contentAlignment = Alignment.Center) {
                        HomeIcon(icon, 22, circleTint)
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (detail != null) Text(detail, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Normal, color = sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            } else Column(Modifier.fillMaxHeight().padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Box(Modifier.size(54.dp).background(circleBg, CircleShape), contentAlignment = Alignment.Center) {
                    HomeIcon(icon, 24, circleTint)
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (detail != null) Text(detail, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Normal, color = sub, maxLines = 2)
                }
            }
            // Лічильник — у правому верхньому куті плитки, як у прототипі (і в компактній теж).
            if (badge > 0) counter(Modifier.align(Alignment.TopEnd).padding(if (compact) 8.dp else 12.dp))
        }
    }
}

/** Рядок нещодавнього товару; [compact] — для головної: назва в один рядок, щоб плиткам лишилось місце. */
@Composable
private fun RecentProductRow(product: HistoryItem, onOpenProduct: (String) -> Unit, own: Double? = null, compact: Boolean = false) {
    val m = Mine.colors
    Row(
        // На головній картку малює блок «Нещодавні» (заокруглена), тут — лише вміст рядка.
        Modifier.fillMaxWidth().then(if (compact) Modifier else Modifier.background(m.card)).clickable { onOpenProduct(product.urlKey) }
            .padding(horizontal = if (compact) 12.dp else Mine.spacing16, vertical = if (compact) 9.dp else 10.dp),
        horizontalArrangement = Arrangement.spacedBy(Mine.spacing12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            Modifier.size(if (compact) 42.dp else 48.dp), shape = RoundedCornerShape(10.dp),
            color = m.surface, border = BorderStroke(1.dp, m.line),
        ) {
            if (product.image.isNullOrBlank()) {
                Box(contentAlignment = Alignment.Center) {
                    HomeIcon(R.drawable.ic_redesign_package, 22, m.textTertiary)
                }
            } else {
                ProductImage(product.image, Modifier.fillMaxSize())
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                product.name,
                fontSize = if (compact) 15.sp else 17.sp, lineHeight = if (compact) 20.sp else 22.sp,
                fontWeight = FontWeight.Medium, maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                // На головній місця на один рядок: наявність важливіша за артикул, інакше стискались мітки.
                product.article?.takeIf { !compact || own == null }?.let {
                    Text(
                        "арт. $it", fontSize = if (compact) 13.sp else 15.sp, color = m.textTertiary,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (compact) ua.chudo.scanner.ui.common.ShopMark(own)
                ua.chudo.scanner.ui.product.HistoryBadgesRow(product, Modifier.weight(1f))
            }
            if (!compact) ua.chudo.scanner.ui.common.ShopMark(own)
        }
        product.priceKop?.let {
            Text(
                Cart.money(it), fontSize = if (compact) 15.sp else 16.sp,
                fontWeight = FontWeight.Bold, letterSpacing = (-0.16).sp,
            )
        }
    }
}

@Composable
fun HistoryScreen(shopId: String, onBack: () -> Unit, onOpenProduct: (String) -> Unit) {
    val prefs = LocalContext.current.chudoApp.prefs
    val history by prefs.history.collectAsStateWithLifecycle()
    val own = ua.chudo.scanner.ui.common.rememberShopStock(shopId, history.map { it.article })
    HistoryContent(history, onBack, prefs::clearHistory, onOpenProduct, own)
}

@Composable
internal fun HistoryContent(
    history: List<HistoryItem>,
    onBack: () -> Unit,
    onClear: () -> Unit,
    onOpenProduct: (String) -> Unit,
    /** Наявність у своєму магазині за артикулом. */
    own: Map<String, Double> = emptyMap(),
) {
    val m = Mine.colors
    Column(Modifier.fillMaxSize().background(m.bg).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().height(64.dp).padding(horizontal = Mine.spacing4),
            horizontalArrangement = Arrangement.spacedBy(Mine.spacing4),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(
                    painterResource(R.drawable.ic_redesign_chevron_left), "Назад",
                    Modifier.size(24.dp), tint = m.textSecondary,
                )
            }
            Text(
                "Нещодавні", Modifier.weight(1f).padding(start = Mine.spacing4),
                fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = m.text,
            )
            if (history.isNotEmpty()) {
                Box(
                    Modifier.height(44.dp).clickable(onClick = onClear).padding(horizontal = Mine.spacing8),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Очистити", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = m.link)
                }
            }
        }
        if (history.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = Mine.spacing20, vertical = Mine.spacing32),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    modifier = Modifier.size(48.dp), shape = CircleShape, color = m.surface,
                    border = BorderStroke(1.dp, m.line),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        HomeIcon(R.drawable.ic_redesign_history, 20, m.textSecondary)
                    }
                }
                Text(
                    "Тут з’являться переглянуті товари",
                    fontSize = 14.sp, color = m.textSecondary, textAlign = TextAlign.Center,
                )
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = Mine.spacing16)) {
                item { HorizontalDivider(color = m.line) }
                items(history, key = { it.urlKey }) { product ->
                    RecentProductRow(product, onOpenProduct, own[ua.chudo.scanner.data.stockArticleKey(product.article)])
                    HorizontalDivider(color = m.line)
                }
            }
        }
    }
}

/** Що шукати з поля на головній: без пробілів по краях; порожнє — нічого. */
internal fun homeQuery(raw: String): String? = raw.trim().takeIf { it.isNotEmpty() }
