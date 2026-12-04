package ua.chudo.shared.ui

import ua.chudo.shared.keyboardTarget
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.clip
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
import ua.chudo.shared.res.ic_redesign_chevron_down
import ua.chudo.shared.res.ic_redesign_chevron_left
import ua.chudo.shared.res.ic_redesign_clipboard_list
import ua.chudo.shared.res.ic_redesign_history
import ua.chudo.shared.res.ic_redesign_package
import ua.chudo.shared.res.ic_redesign_scan_barcode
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

/** Касиру — кошики від продавців з сервера, одразу й далі раз на [HANDOFF_POLL_MS]. Іншим нічого не запитуємо. */
@Composable
fun PollHandoffs(employee: ua.chudo.shared.auth.Employee?) {
    val graph = LocalGraph.current
    val cashier = employee?.jobTitle == ua.chudo.shared.auth.JobTitle.CASHIER && graph.auth.isSupabase
    LaunchedEffect(employee?.uid, cashier) {
        if (!cashier) { graph.handoffs.clear(); return@LaunchedEffect }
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
@Composable
fun HomeScreen(nav: Navigator) {
    val graph = LocalGraph.current
    val employee = LocalEmployee.current
    val m = Mine.colors
    val region by graph.prefs.region.collectAsStateWithLifecycle()
    val history by graph.prefs.history.collectAsStateWithLifecycle()
    val online = rememberOnline()
    var pickRegion by remember { mutableStateOf(false) }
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
        androidx.compose.ui.layout.Layout(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            content = {
        Column {
            if (greet.isNotBlank()) Text(
                greet, Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
                fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold, color = m.text, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            val activityRevision by graph.activity.revision.collectAsState()
            // Кошики від продавців (касиру) — з сервера, раз на 30 с, поки відкрита головна.
            val handoffs by graph.handoffs.list.collectAsState()
            PollHandoffs(employee)
            val unread = remember(employee?.uid, activityRevision, handoffs) {
                handoffs.any { !it.read } ||
                    employee?.let { e -> ua.chudo.shared.data.hasUnreadNotifications(graph.activity.list(e.uid, e.shopId), graph.activity.readAt(e.uid, e.shopId)) } ?: false
            }
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).heightIn(min = 56.dp).clickable(onClickLabel = "Змінити місто пошуку") { pickRegion = true },
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    HomeIcon(Res.drawable.ic_redesign_store, 24)
                    Text(
                        employee?.shop?.ifBlank { null } ?: region.name, Modifier.weight(1f, fill = false),
                        fontSize = 19.sp, fontWeight = FontWeight.Medium, color = m.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    HomeIcon(Res.drawable.ic_redesign_chevron_down, 22)
                }
                IconButton(onClick = { nav.go(Screen.Notifications) }, modifier = Modifier.size(56.dp)) {
                    Box {
                        Icon(painterResource(Res.drawable.ic_redesign_bell), if (unread) "Сповіщення, є нові" else "Сповіщення", Modifier.size(28.dp), tint = m.textSecondary)
                        if (unread) Box(Modifier.align(Alignment.TopEnd).size(10.dp).background(m.onDanger, CircleShape).border(1.5.dp, m.bg, CircleShape))
                    }
                }
            }
            Column(Modifier.padding(horizontal = 16.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(if (stamp == null) m.outline else m.success, CircleShape))
                    Text(stamp ?: "Час оновлення залишків невідомий", fontSize = 16.sp, color = m.textTertiary)
                }
                OfflineBanner(Modifier.padding(vertical = 8.dp))
            }
        }
            // «Нещодавні»: заголовок і кожен рядок — окремо, щоб Layout узяв лише ті, що вміщаються над плитками.
            if (history.isNotEmpty()) {
                Column {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Нещодавні", Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = m.textSecondary)
                        TextButton(onClick = { nav.go(Screen.Recent) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Історія", fontSize = 17.sp, fontWeight = FontWeight.Medium, color = m.link)
                        }
                    }
                    HorizontalDivider(color = m.line)
                }
                history.take(3).forEach { h ->
                    androidx.compose.runtime.key(h.urlKey) {
                        Column {
                            RecentProductRow(h, compact = true) { ProductBrowse.ofKeys(history.take(3).map { it.urlKey }); nav.go(Screen.Product(h.urlKey, null)) }
                            HorizontalDivider(color = m.line)
                        }
                    }
                }
            }
            // «Замовлення / Кошик», під ними «Новинки / Акції».
            val orders by graph.orders.orders.collectAsState()
            LaunchedEffect(employee?.shopId) { employee?.shopId?.let(graph.orders::load) }
            val newOrders = orders.count { it.stage == ua.chudo.shared.data.OrderStage.NEW }
            // Плитки забирають усе вільне місце до пошуку (висоту задає Layout нижче).
            Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TileRow(Modifier.weight(1f)) {
                    QuickAction(Res.drawable.ic_redesign_clipboard_list, "Замовлення", orderDetail(newOrders, graph.orders.demo), Modifier.weight(1f), accent = newOrders > 0, badge = newOrders, compact = compact) { nav.go(Screen.Orders) }
                    QuickAction(Res.drawable.ic_redesign_shopping_cart, "Кошик", cartDetail(Cart.units(cartLines), cartTotal), Modifier.weight(1f), compact = compact) { nav.go(Screen.Cart) }
                }
                if (withHighlights) TileRow(Modifier.weight(1f)) {
                    // Кількість — лише кому ввімкнув адмін мережі («Бачить кількість новинок і акцій»).
                    val counts = employee?.seesHighlightCounts == true
                    QuickAction(Res.drawable.ic_redesign_sparkles, "Новинки", newCount?.takeIf { counts }?.let { "$it товарів" }, Modifier.weight(1f), compact = compact) { nav.go(Screen.Highlights("new")) }
                    QuickAction(Res.drawable.ic_redesign_badge_percent, "Акції", promoCount?.takeIf { counts }?.let { "$it акцій" }, Modifier.weight(1f), compact = compact) { nav.go(Screen.Highlights("promo")) }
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
        Box(Modifier.fillMaxWidth().background(m.bg).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp)) {
            Row(
                Modifier.fillMaxWidth().height(56.dp).clip(Mine.pillShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(Res.drawable.ic_redesign_search), null, Modifier.size(20.dp), tint = m.textSecondary)
                Spacer(Modifier.width(10.dp))
                androidx.compose.foundation.text.BasicTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = typedColor(m.text)),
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
                IconButton(onClick = { nav.go(Screen.Scan) }, modifier = Modifier.size(48.dp)) {
                    Icon(painterResource(Res.drawable.ic_redesign_scan_barcode), "Сканувати штрихкод", Modifier.size(24.dp), tint = m.textSecondary)
                }
            }
        }
    }
    if (pickRegion) RegionPicker(region.code, onPick = { graph.prefs.setRegion(it); pickRegion = false }, onDismiss = { pickRegion = false })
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

/** Плитка: звичайна 132 dp, компактна 76 dp; висота над пошуком менша за [HOME_COMPACT_BELOW] — компактні. */
private val HOME_TILE = 132.dp
private val HOME_TILE_COMPACT = 76.dp
private val HOME_COMPACT_BELOW = 720.dp

/** Мінімум блоку плиток: відступи 16 + 12, плитки, між рядами 12. */
private fun homeTilesMin(twoRows: Boolean, compact: Boolean) =
    (if (compact) HOME_TILE_COMPACT else HOME_TILE) * (if (twoRows) 2 else 1) + (if (twoRows) 40.dp else 28.dp)

@Composable
private fun HomeIcon(icon: DrawableResource, size: Int, tint: Color = Mine.colors.text) {
    Icon(painterResource(icon), null, Modifier.size(size.dp), tint = tint)
}

/** Плитка швидкої дії: картка 20 dp, велика іконка в тональному колі, назва й підпис. */
@Composable
private fun QuickAction(
    icon: DrawableResource, title: String, detail: String?, modifier: Modifier,
    accent: Boolean = false, badge: Int = 0, compact: Boolean = false, onClick: () -> Unit,
) {
    val m = Mine.colors
    Surface(onClick = onClick, modifier = modifier.fillMaxHeight().heightIn(min = if (compact) HOME_TILE_COMPACT else HOME_TILE), shape = RoundedCornerShape(20.dp), color = m.card, contentColor = m.text) {
        // Компактна: іконка ліворуч, назва й підпис праворуч — плитка вдвічі нижча.
        if (compact) Row(Modifier.padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                Box(Modifier.size(44.dp).background(m.accentTone, CircleShape), contentAlignment = Alignment.Center) { HomeIcon(icon, 24, m.link) }
                if (badge > 0) androidx.compose.material3.Badge(Modifier.align(Alignment.TopEnd)) { Text("$badge") }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (detail != null) Text(detail, fontSize = 13.sp, lineHeight = 17.sp, color = if (accent) m.link else m.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box {
                Box(Modifier.size(56.dp).background(m.accentTone, CircleShape), contentAlignment = Alignment.Center) { HomeIcon(icon, 30, m.link) }
                if (badge > 0) androidx.compose.material3.Badge(Modifier.align(Alignment.TopEnd)) { Text("$badge") }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (detail != null) Text(detail, fontSize = 16.sp, lineHeight = 21.sp, color = if (accent) m.link else m.textTertiary, maxLines = 2)
            }
        }
    }
}

/** Рядок нещодавнього товару; [compact] — для головної: назва в один рядок. */
@Composable
private fun RecentProductRow(product: HistoryItem, compact: Boolean = false, onClick: () -> Unit) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().background(m.card).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(Modifier.size(48.dp), shape = RoundedCornerShape(12.dp), color = m.surface, border = BorderStroke(1.dp, m.line)) {
            if (product.image.isNullOrBlank()) Box(contentAlignment = Alignment.Center) { HomeIcon(Res.drawable.ic_redesign_package, 24, m.textTertiary) }
            else AsyncImage(product.image, null, Modifier.fillMaxSize().background(Color.White).padding(4.dp), contentScale = ContentScale.Fit)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(product.name, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium, color = m.text, maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis)
            product.article?.let { Text("арт. $it", fontSize = 15.sp, color = m.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        product.priceKop?.let { Text(Cart.money(it), fontSize = if (compact) 15.sp else 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.16).sp, color = m.text) }
    }
}

/** «Нещодавні»: усі переглянуті товари, «Очистити». */
@Composable
fun RecentScreen(nav: Navigator) {
    val graph = LocalGraph.current
    val m = Mine.colors
    val history by graph.prefs.history.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().background(m.bg).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.back() }, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(Res.drawable.ic_redesign_chevron_left), "Назад", Modifier.size(24.dp), tint = m.textSecondary)
            }
            Text("Нещодавні", Modifier.weight(1f).padding(start = 4.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = m.text)
            if (history.isNotEmpty()) Box(Modifier.height(44.dp).clickable(onClick = graph.prefs::clearHistory).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                Text("Очистити", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = m.link)
            }
        }
        if (history.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(Modifier.size(48.dp), shape = CircleShape, color = m.surface, border = BorderStroke(1.dp, m.line)) {
                    Box(contentAlignment = Alignment.Center) { HomeIcon(Res.drawable.ic_redesign_history, 20, m.textSecondary) }
                }
                Text("Тут з’являться переглянуті товари", fontSize = 14.sp, color = m.textSecondary, textAlign = TextAlign.Center)
            }
        } else LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            item { HorizontalDivider(color = m.line) }
            items(history, key = { it.urlKey }) { h ->
                RecentProductRow(h) { ProductBrowse.ofKeys(history.map { it.urlKey }); nav.go(Screen.Product(h.urlKey, null)) }
                HorizontalDivider(color = m.line)
            }
        }
    }
}

/** Час завантаження залишків з бази («2026-11-27T11:51:00.123+00:00») → мілісекунди; невідомий формат — `null`. */
@OptIn(ExperimentalTime::class)
fun stockEpoch(updatedAt: String?): Long? =
    updatedAt?.let { runCatching { kotlin.time.Instant.parse(it.replace(' ', 'T')).toEpochMilliseconds() }.getOrNull() }
