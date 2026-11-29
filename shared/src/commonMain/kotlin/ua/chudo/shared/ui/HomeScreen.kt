package ua.chudo.shared.ui

import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_bell
import ua.chudo.shared.res.ic_redesign_chevron_down
import ua.chudo.shared.res.ic_redesign_store
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.res.ic_redesign_badge_percent
import ua.chudo.shared.res.ic_redesign_clipboard_list
import ua.chudo.shared.res.ic_redesign_shopping_cart
import ua.chudo.shared.res.ic_redesign_sparkles

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Percent
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.Store
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.localOffsetMinutes
import ua.chudo.shared.openUrl
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** Година за місцевим часом (0–23) для привітання. */
@OptIn(ExperimentalTime::class)
internal fun localHour(epochMs: Long = Clock.System.now().toEpochMilliseconds(), offsetMinutes: Int = localOffsetMinutes()): Int =
    ((epochMs / 60_000 + offsetMinutes).mod(24 * 60L) / 60).toInt()

/**
 * Головна: привітання на ім'я, свій магазин (тап — місто пошуку), коли оновлено залишки,
 * нещодавні товари, великі плитки й пошук унизу — під великий палець.
 */
@Composable
fun HomeScreen(nav: Navigator) {
    val graph = LocalGraph.current
    val employee = LocalEmployee.current
    val region by graph.prefs.region.collectAsStateWithLifecycle()
    val history by graph.prefs.history.collectAsStateWithLifecycle()
    val online = rememberOnline()
    var query by rememberSaveable { mutableStateOf("") }
    var pickRegion by remember { mutableStateOf(false) }
    fun submit() {
        val q = query.trim()
        if (q.isNotEmpty()) nav.go(if (isBarcode(q)) Screen.ScanResult(q) else Screen.Results(q))
    }
    val stamp by produceState<String?>(null, online) {
        if (online && graph.stock.available) value = optional { graph.stock.stamp(graph.stock.lastUpdated()) }
    }
    val greet = remember(employee?.name) { greeting(employee?.name.orEmpty(), localHour()) }
    val cartLines by graph.cart.lines.collectAsStateWithLifecycle()
    val cartDetail = if (cartLines.isEmpty()) "Порожній" else "${ua.chudo.shared.data.Cart.units(cartLines)} шт · ${ua.chudo.shared.data.Cart.money(ua.chudo.shared.data.Cart.total(cartLines))}"

    Column(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            Text(
                greet, Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
                fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            // Як на Android: магазин зліва, праворуч дзвіночок «Сповіщення» з червоною точкою.
            val activityRevision by graph.activity.revision.collectAsState()
            val unread = remember(employee?.uid, activityRevision) {
                employee?.let { e -> ua.chudo.shared.data.hasUnreadNotifications(graph.activity.list(e.uid, e.shopId), graph.activity.readAt(e.uid, e.shopId)) } ?: false
            }
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                Modifier.weight(1f).heightIn(min = 56.dp)
                    .clickable(onClickLabel = "Змінити місто пошуку") { pickRegion = true },
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(Res.drawable.ic_redesign_store), null, Modifier.size(24.dp))
                Text(
                    employee?.shop?.ifBlank { null } ?: region.name, Modifier.weight(1f, fill = false),
                    fontSize = 19.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Icon(painterResource(Res.drawable.ic_redesign_chevron_down), null, Modifier.size(22.dp))
            }
                IconButton(onClick = { nav.go(Screen.Notifications) }, modifier = Modifier.size(56.dp)) {
                    Box {
                        Icon(painterResource(Res.drawable.ic_redesign_bell), "Сповіщення", Modifier.size(26.dp))
                        if (unread) Box(Modifier.align(Alignment.TopEnd).size(10.dp).background(MaterialTheme.colorScheme.error, CircleShape))
                    }
                }
            }
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).background(if (stamp == null) OutOfStockGrey else InStockGreen, CircleShape))
                Text(stamp ?: if (online) "Час оновлення залишків невідомий" else "Без мережі", fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OfflineBanner(Modifier.padding(horizontal = 16.dp, vertical = 8.dp))

            if (history.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Нещодавні", Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = graph.prefs::clearHistory, modifier = Modifier.heightIn(min = 48.dp)) { Text("Очистити", fontSize = 17.sp) }
                }
                HorizontalDivider()
                history.take(3).forEach { h ->
                    HistoryRow(h) { nav.go(Screen.Product(h.urlKey, null)) }
                    HorizontalDivider()
                }
            }

            // Як на Android: «Замовлення / Кошик», під ними «Новинки / Акції».
            val orders by graph.orders.orders.collectAsState()
            LaunchedEffect(employee?.shopId) { employee?.shopId?.let(graph.orders::load) }
            val newOrders = orders.count { it.stage == ua.chudo.shared.data.OrderStage.NEW }
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TileRow {
                    QuickAction(Res.drawable.ic_redesign_clipboard_list, "Замовлення", orderDetail(newOrders, graph.orders.demo), Modifier.weight(1f), accent = newOrders > 0, badge = newOrders) { nav.go(Screen.Orders) }
                    QuickAction(Res.drawable.ic_redesign_shopping_cart, "Кошик", cartDetail, Modifier.weight(1f)) { nav.go(Screen.Cart) }
                }
                if (graph.auth.hasHighlights) TileRow {
                    QuickAction(Res.drawable.ic_redesign_sparkles, "Новинки", "Нові товари мережі", Modifier.weight(1f)) { nav.go(Screen.Highlights("new")) }
                    QuickAction(Res.drawable.ic_redesign_badge_percent, "Акції", "Акції мережі", Modifier.weight(1f)) { nav.go(Screen.Highlights("promo")) }
                }
            }
        }
        // Пошук — унизу, над навігацією: туди дістає великий палець однією рукою.
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp), singleLine = true,
            placeholder = { Text("Штрихкод, артикул або назва", fontSize = 17.sp) },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Очистити") }
                else IconButton(onClick = { nav.go(Screen.Scan) }) { Icon(Icons.Rounded.QrCodeScanner, "Сканувати") }
            },
            shape = RoundedCornerShape(28.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit() }),
        )
    }
    if (pickRegion) RegionPicker(region.code, onPick = { graph.prefs.setRegion(it); pickRegion = false }, onDismiss = { pickRegion = false })
}

@Composable
private fun TileRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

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

/** Плитка швидкої дії як на Android: біла картка 20 dp, фірмовий значок у тональному колі, назва, підпис, лічильник. */
@Composable
private fun QuickAction(
    icon: org.jetbrains.compose.resources.DrawableResource, title: String, detail: String?, modifier: Modifier,
    accent: Boolean = false, badge: Int = 0, onClick: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    Surface(onClick = onClick, modifier = modifier.heightIn(min = 132.dp), shape = RoundedCornerShape(20.dp), color = c.surface) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box {
                Box(Modifier.size(56.dp).background(c.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(org.jetbrains.compose.resources.painterResource(icon), null, Modifier.size(30.dp), tint = c.onPrimaryContainer)
                }
                if (badge > 0) androidx.compose.material3.Badge(Modifier.align(Alignment.TopEnd)) { Text("$badge") }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (detail != null) Text(detail, fontSize = 16.sp, lineHeight = 21.sp, color = if (accent) c.onPrimaryContainer else c.onSurfaceVariant, maxLines = 2)
            }
        }
    }
}

