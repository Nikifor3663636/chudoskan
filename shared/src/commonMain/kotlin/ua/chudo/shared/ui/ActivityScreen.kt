package ua.chudo.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.data.ActivityKind
import ua.chudo.shared.data.ShopActivity
import ua.chudo.shared.data.notificationEvents
import ua.chudo.shared.formatDateTime
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_bell
import ua.chudo.shared.res.ic_redesign_chevron_left
import ua.chudo.shared.res.ic_redesign_clipboard_list
import ua.chudo.shared.res.ic_redesign_database
import ua.chudo.shared.res.ic_redesign_history
import ua.chudo.shared.res.ic_redesign_printer
import ua.chudo.shared.res.ic_redesign_scan_barcode
import ua.chudo.shared.res.ic_redesign_shopping_cart
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** Записати дію співробітника на цьому телефоні — як `addActivity` на Android. */
@OptIn(ExperimentalTime::class)
fun AppGraph.logActivity(employee: Employee?, kind: ActivityKind, title: String, detail: String) {
    val e = employee ?: return
    activity.add(e.uid, e.shopId, kind, title, detail, Clock.System.now().toEpochMilliseconds())
    trailFor(kind, title, detail)?.let(trail::add)
}

private fun activityIcon(kind: ActivityKind): DrawableResource = when (kind) {
    ActivityKind.PRINT, ActivityKind.PRINTER -> Res.drawable.ic_redesign_printer
    ActivityKind.CART -> Res.drawable.ic_redesign_shopping_cart
    ActivityKind.ORDER -> Res.drawable.ic_redesign_clipboard_list
    ActivityKind.SCAN -> Res.drawable.ic_redesign_scan_barcode
    ActivityKind.STOCK -> Res.drawable.ic_redesign_database
}

/** День у списку: «Сьогодні», «Учора» або «27.11.2026» (за місцевим часом). */
fun activityDay(epochMs: Long, nowMs: Long, offsetMinutes: Int): String {
    val day = ua.chudo.shared.data.localDate(epochMs, offsetMinutes)
    return when (day) {
        ua.chudo.shared.data.localDate(nowMs, offsetMinutes) -> "Сьогодні"
        ua.chudo.shared.data.localDate(nowMs - 86_400_000L, offsetMinutes) -> "Учора"
        else -> day.split('-').let { (y, m, d) -> "$d.$m.$y" }
    }
}

/** Час події «15:41» (за місцевим часом). */
fun activityTime(epochMs: Long, offsetMinutes: Int): String {
    val minutes = ((epochMs / 60_000 + offsetMinutes).mod(24 * 60L)).toInt()
    return "${(minutes / 60).toString().padStart(2, '0')}:${(minutes % 60).toString().padStart(2, '0')}"
}

/** «Історія операцій» і «Сповіщення» — 1:1 з Android 3.3.28 (ui/profile/ActivityScreen.kt). */
@OptIn(ExperimentalTime::class)
@Composable
fun ActivityScreen(employee: Employee, nav: Navigator, notifications: Boolean) {
    val graph = LocalGraph.current
    val m = Mine.colors
    val revision by graph.activity.revision.collectAsState()
    val events = remember(employee, revision) { graph.activity.list(employee.uid, employee.shopId) }
    val readAt = remember(employee, revision) { graph.activity.readAt(employee.uid, employee.shopId) }
    var filter by remember { mutableStateOf<ActivityKind?>(null) }
    val visible = if (notifications) notificationEvents(events) else events.filter { filter == null || it.kind == filter }
    // Кошики, переслані касиру: «прочитано» — на сервері, однаково на всіх пристроях.
    val handoffs by graph.handoffs.list.collectAsState()
    if (notifications) PollHandoffs(employee)
    val shownHandoffs = if (notifications) handoffs else emptyList()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val unread = notifications && (visible.any { it.time > readAt } || shownHandoffs.any { !it.read })
    val now = Clock.System.now().toEpochMilliseconds()
    val offset = ua.chudo.shared.localOffsetMinutes()
    LazyColumn(Modifier.fillMaxSize().background(m.bg).safeDrawingPadding()) {
        item {
            ProtoTopBar(onBack = { nav.back() }) {
                if (notifications) Box(
                    Modifier.height(48.dp).clip(Mine.pillShape).clickable(enabled = unread) {
                        graph.activity.readAll(employee.uid, employee.shopId, now)
                        scope.launch { graph.handoffs.markRead(shownHandoffs.filter { !it.read }.map { it.id }) }
                    }.padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("Прочитати всі", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (unread) m.info else m.textTertiary) }
            }
            LargeTitle(if (notifications) "Сповіщення" else "Історія операцій", if (notifications) null else "${events.size} записів · друк, замовлення, скани")
            if (!notifications) Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(null, ActivityKind.PRINT, ActivityKind.ORDER, ActivityKind.SCAN).forEach { option ->
                    val n = events.count { option == null || it.kind == option }
                    ProtoChip("${option?.title ?: "Усі"} · $n", filter == option, { filter = option })
                }
            }
        }
        if (shownHandoffs.isNotEmpty()) {
            item {
                GroupLabel("Кошики для каси", Modifier.padding(start = 16.dp))
            }
            itemsIndexed(shownHandoffs, key = { _, it -> "h-" + it.id }) { i, h -> GroupItem(i, shownHandoffs.size) {
                // Тап — кошик продавця відкривається в мене (замість поточного) і стає прочитаним.
                Row(
                    Modifier.fillMaxWidth().background(if (!h.read) m.info.copy(alpha = 0.06f).compositeOver(m.card) else Color.Transparent)
                        .clickable(onClickLabel = "Відкрити кошик") {
                            graph.cart.load(h.lines)
                            scope.launch { graph.handoffs.markRead(listOf(h.id)) }
                            nav.go(Screen.Cart)
                        }
                        .heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top,
                ) {
                    IconTile(Res.drawable.ic_redesign_shopping_cart, m.infoTint, m.info)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(h.title, fontSize = 16.sp, lineHeight = 20.sp, color = m.text)
                        Text(h.detail, fontSize = 13.sp, lineHeight = 17.sp, color = m.textSecondary)
                    }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(if (h.at > 0) activityTime(h.at, offset) else "", color = m.textSecondary, fontSize = 13.sp)
                        if (!h.read) Box(Modifier.size(10.dp).background(m.info, CircleShape))
                    }
                }
            } }
        }
        visible.groupBy { activityDay(it.time, now, offset) }.forEach { (day, rows) ->
            item {
                GroupLabel(day, Modifier.padding(start = 16.dp))
            }
            itemsIndexed(rows) { i, event -> GroupItem(i, rows.size) {
                val fresh = notifications && event.time > readAt
                Row(
                    Modifier.fillMaxWidth().background(if (fresh) m.info.copy(alpha = 0.06f).compositeOver(m.card) else Color.Transparent)
                        .heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = if (notifications) Alignment.Top else Alignment.CenterVertically,
                ) {
                    IconTile(activityIcon(event.kind), if (event.kind == ActivityKind.PRINT) m.accentTone else if (event.kind == ActivityKind.CART) m.infoTint else m.fill, if (event.kind == ActivityKind.PRINT) m.link else if (event.kind == ActivityKind.CART) m.info else m.text)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(event.title, fontSize = 16.sp, lineHeight = 20.sp, color = m.text)
                        if (event.detail.isNotBlank()) Text(event.detail, fontSize = 13.sp, lineHeight = 17.sp, color = m.textSecondary)
                    }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(activityTime(event.time, offset), color = m.textSecondary, fontSize = 13.sp)
                        if (fresh) Box(Modifier.size(10.dp).background(m.info, CircleShape))
                    }
                }
            } }
        }
        if (visible.isEmpty() && shownHandoffs.isEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(64.dp).background(m.surface, CircleShape).border(1.dp, m.line, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(painterResource(if (notifications) Res.drawable.ic_redesign_bell else Res.drawable.ic_redesign_history), null, Modifier.size(28.dp), tint = m.textSecondary)
                }
                Text(
                    if (notifications) "Сповіщень поки немає" else "Операцій поки немає",
                    Modifier.widthIn(max = 300.dp), fontSize = 17.sp, color = m.textSecondary, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
}
