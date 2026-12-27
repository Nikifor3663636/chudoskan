package ua.chudo.shared.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.data.Cart
import ua.chudo.shared.data.HistoryItem
import ua.chudo.shared.localOffsetMinutes
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_badge_percent
import ua.chudo.shared.res.ic_redesign_bell
import ua.chudo.shared.res.ic_redesign_chevron_left
import ua.chudo.shared.res.ic_redesign_chevron_right
import ua.chudo.shared.res.ic_redesign_clipboard_list
import ua.chudo.shared.res.ic_redesign_history
import ua.chudo.shared.res.ic_redesign_package
import ua.chudo.shared.res.ic_redesign_printer
import ua.chudo.shared.res.ic_redesign_search
import ua.chudo.shared.res.ic_redesign_shopping_cart
import ua.chudo.shared.res.ic_redesign_sparkles
import ua.chudo.shared.res.ic_redesign_store
import ua.chudo.shared.todayYmd
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

// Головна — 1:1 з Android 3.3.28 (ui/home/HomeScreen.kt).

/** Година за місцевим часом (0–23) для привітання. */
@OptIn(ExperimentalTime::class)
internal fun localHour(epochMs: Long = Clock.System.now().toEpochMilliseconds(), offsetMinutes: Int = localOffsetMinutes()): Int =
    ((epochMs / 60_000 + offsetMinutes).mod(24 * 60L) / 60).toInt()

/** «Демо · 3», «2 нові на збір» — як на Android. */
fun orderDetail(count: Int, demo: Boolean): String {
    if (demo) return "Демо · $count"
    if (count == 0) return "Немає нових"
    val word = when {
        count % 100 in 11..14 -> "нових"
        count % 10 == 1 -> "нове"
        count % 10 in 2..4 -> "нові"
        else -> "нових"
    }
    return "$count $word на збір"
}

/** Що шукати з поля на головній: без пробілів по краях; порожнє — нічого. */
fun homeQuery(raw: String): String? = raw.trim().takeIf { it.isNotEmpty() }

/** Як часто касир перевіряє, чи не переслали йому кошик (поки відкрита головна чи «Сповіщення»). */
const val HANDOFF_POLL_MS = 30_000L

/** Кошики для мене з сервера, одразу й далі раз на [HANDOFF_POLL_MS]: касиру — завжди, іншим — коли колеги можуть обрати отримувача. */
@Composable
fun PollHandoffs(employee: ua.chudo.shared.auth.Employee?) {
    val graph = LocalGraph.current
    val cashier = employee?.jobTitle == ua.chudo.shared.auth.JobTitle.CASHIER && graph.auth.isSupabase
    LaunchedEffect(employee?.uid, cashier) {
        if (employee == null || !graph.auth.isSupabase) { graph.handoffs.clear(); return@LaunchedEffect }
        val inbox = graph.handoffs.loadPick(employee.uid)?.inbox == true
        if (!cashier && !inbox) return@LaunchedEffect
        while (true) {
            graph.handoffs.refresh()
            kotlinx.coroutines.delay(HANDOFF_POLL_MS)
        }
    }
}

/** Плитка «Кошик»: «Порожній» або «3 шт · 1 299 грн». */
fun cartDetail(units: Int, total: Long?): String =
    if (units == 0) "Порожній" else "$units шт" + (total?.let { " · ${Cart.money(it)}" } ?: "")

/**
 * Головна: привітання на ім'я, свій магазин (тап — місто пошуку), коли оновлено залишки,
 * нещодавні товари, великі плитки й пошук унизу — під великий палець.
 */
/** «Цінники до друку · 3» — набраний у сканері список чекає; дотик — «Друк цінників». */
@Composable
private fun LabelsWaiting(count: Int, onClick: () -> Unit) {
    val m = Mine.colors
    Row(
        Modifier.padding(top = 8.dp).fillMaxWidth().heightIn(min = 48.dp).clip(Mine.pillShape).background(m.card)
            .clickable(onClickLabel = "Відкрити список цінників", onClick = onClick).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        HomeIcon(Res.drawable.ic_redesign_printer, 20, m.link)
        Text("Цінники до друку · $count", Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = m.text)
        HomeIcon(Res.drawable.ic_redesign_chevron_right, 18, m.textTertiary)
    }
}

@Composable
fun HomeScreen(nav: Navigator) {
    val graph = LocalGraph.current
    val employee = LocalEmployee.current
    val m = Mine.colors
    val region by graph.prefs.region.collectAsStateWithLifecycle()
    val history by graph.prefs.history.collectAsStateWithLifecycle()
    val online = rememberOnline()
    LaunchedEffect(online) { if (online) graph.repo.fillHistoryBadges() }
    var query by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val stamp by produceState<String?>(null, online) {
        if (!online || !graph.stock.available) return@produceState
        val at = optional { graph.stock.lastUpdated() }
        value = graph.stock.homeStamp(at)
        // Як на Android: «Залишки оновлено» — у сповіщення (повтор того самого часу не додається).
        stockEpoch(at)?.let { graph.activity.add(employee?.uid ?: return@produceState, employee.shopId, ua.chudo.shared.data.ActivityKind.STOCK, "Залишки оновлено", employee.shop, it) }
    }
    val newCount by produceState<Int?>(null, online) {
        // Без інтернету — кількість зі збереженого списку.
        if (graph.auth.hasHighlights) value = optional { graph.auth.highlightCount("new") }
    }
    val promoCount by produceState<Int?>(null, online, employee?.shopId) {
        val code = employee?.let { e -> optional { graph.stock.storeCode(e.shopId) } }
        value = optional { graph.promoSheet.read().value.count { it.isActive(todayYmd()) && it.appliesTo(code) } }
            ?: if (graph.auth.hasHighlights) optional { graph.auth.highlightCount("promo") } else null
    }
    val greet = remember(employee?.name) { greeting(employee?.name.orEmpty(), localHour()) }
    val cartLines by graph.cart.lines.collectAsStateWithLifecycle()
    val cartTotal = Cart.total(cartLines).takeIf { cartLines.all { it.priceKop != null } }

    Column(Modifier.fillMaxSize().background(m.bg).imePadding()) {
        // Вміст над пошуком без прокрутки: плитки видно завжди, «Нещодавні» — скільки рядків вміщається
        // (прокрутка лишається лише на зовсім малому екрані, де не влазять навіть шапка й плитки).
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
        val viewport = maxHeight
        // Невисокий екран — компактні плитки (іконка ліворуч), щоб над ними вмістились «Нещодавні».
        val compact = viewport < HOME_COMPACT_BELOW
        val withHighlights = graph.auth.hasHighlights
        // Скільки рядків «Нещодавніх» уміщається (рахує Layout; читається лише під час малювання).
        val shownRecent = remember { androidx.compose.runtime.mutableIntStateOf(0) }
        androidx.compose.ui.layout.Layout(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            content = {
        Column {
            if (greet.isNotBlank()) Text(
                greet, Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
                fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp, color = m.text, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            val activityRevision by graph.activity.revision.collectAsState()
            // Кошики від продавців (касиру) — з сервера, раз на 30 с, поки відкрита головна.
            val handoffs by graph.handoffs.list.collectAsState()
            PollHandoffs(employee)
            val unread = remember(employee?.uid, activityRevision, handoffs) {
                handoffs.any { !it.read } ||
                    employee?.let { e -> ua.chudo.shared.data.hasUnreadNotifications(graph.activity.list(e.uid, e.shopId), graph.activity.readAt(e.uid, e.shopId)) } ?: false
            }
            // Свій магазин — біла пігулка (лише підпис, без вибору), поруч кругла кнопка «Сповіщення».
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).heightIn(min = 52.dp).clip(Mine.pillShape).background(m.card)
                        .padding(start = 8.dp, end = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(32.dp).background(m.accentTone, CircleShape), contentAlignment = Alignment.Center) {
                        HomeIcon(Res.drawable.ic_redesign_store, 18, m.link)
                    }
                    Text(
                        employee?.shop?.ifBlank { null } ?: region.name, Modifier.weight(1f),
                        fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = m.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    Modifier.size(52.dp).clip(CircleShape).background(m.card).clickable(onClickLabel = "Відкрити сповіщення") { nav.go(Screen.Notifications) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(Res.drawable.ic_redesign_bell), if (unread) "Сповіщення, є нові" else "Сповіщення", Modifier.size(22.dp), tint = m.text)
                    if (unread) Box(Modifier.align(Alignment.TopEnd).padding(top = 11.dp, end = 12.dp).size(10.dp).background(m.onDanger, CircleShape).border(2.dp, m.card, CircleShape))
                }
            }
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp)) {
                // Час невідомий — без напису; висота рядка та сама, щоб екран не стрибав, коли час завантажиться.
                Row(Modifier.heightIn(min = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    // Зелена крапка з ореолом — залишки свіжі.
                    if (stamp != null) Box(Modifier.size(14.dp).background(m.success.copy(alpha = 0.22f), CircleShape), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(8.dp).background(m.success, CircleShape))
                    }
                    Text(stamp.orEmpty(), fontSize = 14.sp, color = m.textSecondary)
                }
                OfflineBanner(Modifier.padding(vertical = 8.dp))
                val labels by graph.tags.items.collectAsState()
                if (labels.isNotEmpty()) LabelsWaiting(labels.size) { nav.go(Screen.Labels) }
            }
        }
            // «Нещодавні»: заголовок і кожен рядок — окремо, щоб Layout узяв лише ті, що вміщаються над плитками.
            if (history.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Нещодавні", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = m.text)
                    TextButton(onClick = { nav.go(Screen.Recent) }, modifier = Modifier.heightIn(min = 44.dp)) {
                        Text("Історія", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = m.info)
                    }
                }
                // Рядки — одна біла картка з кутами 16. Скільки рядків уміститься, знає лише Layout нижче
                // ([shownRecent]), тому картку малюємо під час малювання: нижні кути — в останнього показаного.
                val recent = history.take(3)
                val own = rememberShopStock(recent.map { it.article })
                val card = m.card
                val line = m.line
                recent.forEachIndexed { i, h ->
                    androidx.compose.runtime.key(h.urlKey) {
                        Box(
                            Modifier.padding(horizontal = 16.dp).drawBehind {
                                val r = 16.dp.toPx()
                                val last = i == shownRecent.intValue - 1
                                val shape = RoundedCornerShape(
                                    topStart = if (i == 0) r else 0f, topEnd = if (i == 0) r else 0f,
                                    bottomStart = if (last) r else 0f, bottomEnd = if (last) r else 0f,
                                )
                                drawOutline(shape.createOutline(size, layoutDirection, this), card)
                                if (i > 0) drawLine(line, androidx.compose.ui.geometry.Offset(66.dp.toPx(), 0f), androidx.compose.ui.geometry.Offset(size.width, 0f), 1.dp.toPx())
                            },
                        ) {
                            RecentProductRow(h, own[ua.chudo.shared.data.stockArticleKey(h.article)], compact = true, home = true) { ProductBrowse.ofKeys(recent.map { it.urlKey }); nav.go(Screen.Product(h.urlKey, null)) }
                        }
                    }
                }
            }
            // «Замовлення / Кошик», під ними «Новинки / Акції».
            val orders by graph.orders.orders.collectAsState()
            employee?.shopId?.let { RefreshOrders(graph.orders, it, everyMs = 120_000) }
            val newOrders = orders.count { it.stage == ua.chudo.shared.data.OrderStage.NEW }
            // Плитки забирають усе вільне місце до пошуку (висоту задає Layout нижче).
            Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TileRow(Modifier.weight(1f)) {
                    QuickAction(Res.drawable.ic_redesign_clipboard_list, "Замовлення", orderDetail(newOrders, graph.orders.demo), Modifier.weight(1f), accent = newOrders > 0, badge = newOrders, compact = compact) { nav.go(Screen.Orders) }
                    QuickAction(Res.drawable.ic_redesign_shopping_cart, "Кошик", cartDetail(Cart.units(cartLines), cartTotal), Modifier.weight(1f), badge = Cart.units(cartLines), compact = compact) { nav.go(Screen.Cart) }
                }
                if (withHighlights) TileRow(Modifier.weight(1f)) {
                    // Кількість — лише кому ввімкнув адмін мережі («Бачить кількість новинок і акцій»).
                    val counts = employee?.seesHighlightCounts == true
                    // «Новинки» відкривають лише новинки, «Акції» — лише акції свого магазину (окремі екрани, без перемикача).
                    QuickAction(Res.drawable.ic_redesign_sparkles, "Новинки", newCount?.takeIf { counts }?.let { "$it товарів" }, Modifier.weight(1f), compact = compact, iconBg = m.infoTint, iconTint = m.info) { nav.go(Screen.Highlights("new")) }
                    QuickAction(Res.drawable.ic_redesign_badge_percent, "Акції", promoCount?.takeIf { counts }?.let { "$it акцій" }, Modifier.weight(1f), compact = compact, iconBg = m.danger, iconTint = m.onDanger) { nav.go(Screen.Highlights("promo")) }
                }
            }
            },
        ) { measurables, constraints ->
            // Плитки завжди видно повністю: спершу шапка й мінімум плиток, а «Нещодавні» — стільки рядків,
            // скільки вміщається між ними (жодного — і заголовка немає).
            val loose = constraints.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity)
            val tilesM = measurables.last()
            val header = measurables[0].measure(loose)
            val minTiles = maxOf(
                homeTilesMin(withHighlights, compact).roundToPx(),
                tilesM.minIntrinsicHeight(constraints.maxWidth),
            )
            val history = fitHeights(measurables.subList(1, measurables.size - 1).map { it.measure(loose) }, { it.height }, viewport.roundToPx() - header.height - minTiles)
            shownRecent.intValue = (history.size - 1).coerceAtLeast(0)
            val top = header.height + history.sumOf { it.height }
            val tilesHeight = maxOf(minTiles, viewport.roundToPx() - top)
            val tiles = tilesM.measure(androidx.compose.ui.unit.Constraints.fixed(constraints.maxWidth, tilesHeight))
            layout(constraints.maxWidth, top + tilesHeight) {
                header.place(0, 0)
                var y = header.height
                history.forEach { it.place(0, y); y += it.height }
                tiles.place(0, y)
            }
        }
        }
        fun searchHome() { homeQuery(query)?.let { q -> nav.go(Screen.Results(q)); query = "" } }
        // Пошук — унизу, над навігацією: туди дістає великий палець однією рукою. Тап — екран пошуку.
        // Відступ знизу — щоб піднята кнопка «Скан» не торкалась поля.
        Box(Modifier.fillMaxWidth().background(m.bg).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = ScanRaise + 10.dp)) {
            Row(
                // Як у прототипі: біла пігулка 62 dp з рамкою (сканер — у нижній панелі).
                Modifier.fillMaxWidth().height(62.dp).clip(Mine.pillShape).background(m.card)
                    .border(1.5.dp, m.outline, Mine.pillShape).padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(Res.drawable.ic_redesign_search), null, Modifier.size(20.dp), tint = m.textSecondary)
                Spacer(Modifier.width(10.dp))
                androidx.compose.foundation.text.BasicTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    textStyle = fieldTextStyle(16.sp, typedColor(m.text)),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(m.accent),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { searchHome() }),
                    // iPhone у браузері: справжнє HTML-поле — клавіатура з першого дотику (як на екрані входу).
                    modifier = Modifier.weight(1f).typing(query, { query = it }, androidx.compose.ui.text.input.ImeAction.Search, ::searchHome, m.text, m.accent),
                    decorationBox = { inner ->
                        if (query.isEmpty()) Text("Штрихкод, артикул або назва", style = MaterialTheme.typography.bodyLarge, color = m.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        inner()
                    },
                )
            }
        }
    }
}

@Composable
private fun TileRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), content = content)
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

/** Плитка: звичайна 142 dp, компактна 76 dp; висота над пошуком менша за [HOME_COMPACT_BELOW] — компактні. */
private val HOME_TILE = 142.dp
private val HOME_TILE_COMPACT = 76.dp
private val HOME_COMPACT_BELOW = 704.dp

/** Мінімум блоку плиток: відступи 16 + 12, плитки, між рядами 12. */
private fun homeTilesMin(twoRows: Boolean, compact: Boolean) =
    (if (compact) HOME_TILE_COMPACT else HOME_TILE) * (if (twoRows) 2 else 1) + (if (twoRows) 40.dp else 28.dp)

@Composable
private fun HomeIcon(icon: DrawableResource, size: Int, tint: Color = Mine.colors.text) {
    Icon(painterResource(icon), null, Modifier.size(size.dp), tint = tint)
}

/**
 * Плитка швидкої дії як у прототипі: біла картка з кутами 22, іконка в колі 54 угорі, назва 21 жирним і підпис унизу.
 * [accent] — помаранчева плитка (є нові замовлення) з чорним лічильником [badge] у куті.
 */
@Composable
private fun QuickAction(
    icon: DrawableResource, title: String, detail: String?, modifier: Modifier,
    accent: Boolean = false, badge: Int = 0, compact: Boolean = false,
    iconBg: Color = Mine.colors.accentTone, iconTint: Color = Mine.colors.link, onClick: () -> Unit,
) {
    val m = Mine.colors
    val bg = if (accent) m.accent else m.card
    val fg = if (accent) m.onAccent else m.text
    val sub = if (accent) m.onAccent else m.textSecondary
    val circleBg = if (accent) Color.White.copy(alpha = 0.3f) else iconBg
    val circleTint = if (accent) m.onAccent else iconTint
    Surface(onClick = onClick, modifier = modifier.fillMaxHeight().heightIn(min = if (compact) HOME_TILE_COMPACT else HOME_TILE), shape = RoundedCornerShape(22.dp), color = bg, contentColor = fg) {
        val counter: @Composable (Modifier) -> Unit = { mod ->
            Box(
                mod.heightIn(min = if (compact) 20.dp else 26.dp).widthIn(min = if (compact) 20.dp else 26.dp)
                    .background(if (accent) Color(0xFF1C1C1E) else m.text, Mine.pillShape).padding(horizontal = if (compact) 5.dp else 7.dp),
                contentAlignment = Alignment.Center,
            ) { Text("$badge", fontSize = if (compact) 12.sp else 14.sp, fontWeight = FontWeight.Bold, color = if (accent) Color.White else m.bg) }
        }
        Box {
            // Компактна: іконка ліворуч, назва й підпис праворуч — плитка вдвічі нижча; лічильник — на іконці.
            if (compact) Row(Modifier.fillMaxHeight().padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box {
                    Box(Modifier.size(44.dp).background(circleBg, CircleShape), contentAlignment = Alignment.Center) { HomeIcon(icon, 22, circleTint) }
                    if (badge > 0) counter(Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-4).dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (detail != null) Text(detail, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Normal, color = sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            } else Column(Modifier.fillMaxHeight().padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Box(Modifier.size(54.dp).background(circleBg, CircleShape), contentAlignment = Alignment.Center) { HomeIcon(icon, 24, circleTint) }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (detail != null) Text(detail, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Normal, color = sub, maxLines = 2)
                }
            }
            if (badge > 0 && !compact) counter(Modifier.align(Alignment.TopEnd).padding(12.dp))
        }
    }
}

/** Рядок нещодавнього товару; [compact] — для головної: назва в один рядок. */
@Composable
private fun RecentProductRow(product: HistoryItem, own: Double? = null, compact: Boolean = false, home: Boolean = false, onClick: () -> Unit) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().then(if (compact) Modifier else Modifier.background(m.card)).clickable(onClick = onClick)
            .padding(horizontal = if (compact) 12.dp else 16.dp, vertical = if (compact) 9.dp else 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        ProductPhoto(product.image, if (compact) 42.dp else 48.dp, article = product.article.orEmpty(), name = product.name)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(product.name, fontSize = if (compact) 15.sp else 17.sp, lineHeight = if (compact) 20.sp else 22.sp, fontWeight = FontWeight.Medium, color = m.text, maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                // На головній місця на один рядок: наявність важливіша за артикул, інакше стискались мітки.
                product.article?.takeIf { !home || own == null }?.let { Text("арт. $it", fontSize = if (compact) 13.sp else 15.sp, color = m.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                if (home) ShopMark(own)
                HistoryBadgesRow(product, Modifier.weight(1f))
            }
            if (!home) ShopMark(own)
        }
        product.priceKop?.let { Text(Cart.money(it), fontSize = if (compact) 15.sp else 16.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.16).sp, color = m.text) }
    }
}

/** «Нещодавні»: усі переглянуті товари, «Очистити». */
@Composable
fun RecentScreen(nav: Navigator) {
    val graph = LocalGraph.current
    val m = Mine.colors
    val history by graph.prefs.history.collectAsStateWithLifecycle()
    val own = rememberShopStock(history.map { it.article })
    Column(Modifier.fillMaxSize().background(m.bg).safeDrawingPadding()) {
        ProtoTopBar(onBack = { nav.back() }) {
            if (history.isNotEmpty()) Box(Modifier.height(44.dp).clip(Mine.pillShape).clickable(onClick = graph.prefs::clearHistory).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                Text("Очистити", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = m.onDanger)
            }
        }
        LargeTitle("Нещодавні", if (history.isNotEmpty()) "${history.size} товарів · зберігається на цьому телефоні" else null)
        if (history.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(Modifier.size(48.dp), shape = CircleShape, color = m.surface, border = BorderStroke(1.dp, m.line)) {
                    Box(contentAlignment = Alignment.Center) { HomeIcon(Res.drawable.ic_redesign_history, 20, m.textSecondary) }
                }
                Text("Тут з’являться переглянуті товари", fontSize = 14.sp, color = m.textSecondary, textAlign = TextAlign.Center)
            }
        } else LazyColumn(contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp)) {
            itemsIndexed(history, key = { _, it -> it.urlKey }) { i, h ->
                GroupItem(i, history.size) { RecentProductRow(h, own[ua.chudo.shared.data.stockArticleKey(h.article)], compact = true) { ProductBrowse.ofKeys(history.map { it.urlKey }); nav.go(Screen.Product(h.urlKey, null)) } }
            }
        }
    }
}

/** Час завантаження залишків з бази («2026-11-27T11:51:00.123+00:00») → мілісекунди; невідомий формат — `null`. */
@OptIn(ExperimentalTime::class)
fun stockEpoch(updatedAt: String?): Long? =
    updatedAt?.let { runCatching { kotlin.time.Instant.parse(it.replace(' ', 'T')).toEpochMilliseconds() }.getOrNull() }
