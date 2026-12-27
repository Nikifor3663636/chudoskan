package ua.chudo.scanner.ui.profile

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.itemsIndexed
import ua.chudo.scanner.ui.common.*
import androidx.annotation.DrawableRes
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import ua.chudo.scanner.data.CartHandoff
import ua.chudo.scanner.data.CartHandoffs
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ua.chudo.scanner.R
import ua.chudo.scanner.chudoApp
import ua.chudo.scanner.data.ActivityKind
import ua.chudo.scanner.data.Employee
import ua.chudo.scanner.data.ShopActivity
import androidx.compose.ui.text.style.TextOverflow
import ua.chudo.scanner.ui.theme.Mine
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun ActivityScreen(employee: Employee, onBack: () -> Unit, notifications: Boolean = false, onOpenCart: () -> Unit = {}) {
    val app = LocalContext.current.chudoApp
    val prefs = app.prefs
    val revision by prefs.activityRevision.collectAsStateWithLifecycle()
    val events = remember(employee, revision) { prefs.activities(employee) }
    val readAt = remember(employee, revision) { prefs.notificationsReadAt(employee) }
    // Кошики, переслані касиру: «прочитано» — на сервері, однаково на всіх пристроях.
    val handoffs by app.handoffs.list.collectAsStateWithLifecycle()
    if (notifications) PollHandoffs(employee)
    val scope = rememberCoroutineScope()
    ActivityContent(
        events, readAt, notifications, onBack,
        onReadAll = {
            prefs.readNotifications(employee, System.currentTimeMillis())
            scope.launch { app.handoffs.markRead(handoffs.filter { !it.read }.map { it.id }) }
        },
        handoffs = if (notifications) handoffs else emptyList(),
        onOpenHandoff = { h ->
            // Тап — кошик продавця відкривається в мене (замість поточного) і стає прочитаним.
            app.cart.load(h.lines)
            scope.launch { app.handoffs.markRead(listOf(h.id)) }
            onOpenCart()
        },
    )
}

/** Кошики для мене з сервера, одразу й далі раз на [CartHandoffs.POLL_MS]: касиру — завжди, іншим — коли колеги можуть обрати отримувача. */
@Composable
fun PollHandoffs(employee: Employee) {
    val app = LocalContext.current.chudoApp
    val cashier = employee.jobTitle == ua.chudo.scanner.data.JobTitle.CASHIER && ua.chudo.scanner.data.Backend.isSupabase
    LaunchedEffect(employee.uid, cashier) {
        if (!ua.chudo.scanner.data.Backend.isSupabase) { app.handoffs.clear(); return@LaunchedEffect }
        val inbox = app.handoffs.loadPick(employee.uid)?.inbox == true
        if (!cashier && !inbox) return@LaunchedEffect
        while (true) {
            app.handoffs.refresh()
            kotlinx.coroutines.delay(CartHandoffs.POLL_MS)
        }
    }
}

/** Червона точка на дзвіночку: є сповіщення, новіші за «Прочитати всі». */
fun hasUnreadNotifications(events: List<ShopActivity>, readAt: Long): Boolean =
    notificationEvents(events).any { it.time > readAt }

/** Що показуємо в «Сповіщеннях»: оновлення залишків і стан принтерів. */
fun notificationEvents(events: List<ShopActivity>): List<ShopActivity> =
    events.filter { it.kind == ActivityKind.STOCK || it.kind == ActivityKind.PRINTER }

@DrawableRes
private fun activityIcon(kind: ActivityKind): Int = when (kind) {
    ActivityKind.PRINT, ActivityKind.PRINTER -> R.drawable.ic_redesign_printer
    ActivityKind.CART -> R.drawable.ic_redesign_shopping_cart
    ActivityKind.ORDER -> R.drawable.ic_redesign_clipboard_list
    ActivityKind.SCAN -> R.drawable.ic_redesign_scan_barcode
    ActivityKind.STOCK -> R.drawable.ic_redesign_database
}

@Composable
fun ActivityContent(
    events: List<ShopActivity>,
    readAt: Long,
    notifications: Boolean,
    onBack: () -> Unit,
    onReadAll: () -> Unit,
    zone: ZoneId = ZoneId.systemDefault(),
    today: LocalDate = LocalDate.now(zone),
    handoffs: List<CartHandoff> = emptyList(),
    onOpenHandoff: (CartHandoff) -> Unit = {},
) {
    var filter by rememberSaveable { mutableStateOf<ActivityKind?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val m = Mine.colors
    val visible = if (notifications) notificationEvents(events) else events.filter { (filter == null || it.kind == filter) && activityMatches(it, query) }
    val unread = notifications && (visible.any { it.time > readAt } || handoffs.any { !it.read })
    LazyColumn(Modifier.fillMaxSize().background(m.bg).statusBarsPadding()) {
        item {
            ProtoTopBar(onBack = onBack) {
                if (notifications) Box(
                    Modifier.height(44.dp).clip(Mine.pillShape).clickable(enabled = unread, onClick = onReadAll).padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Прочитати всі", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (unread) m.info else m.textTertiary)
                }
            }
            LargeTitle(
                if (notifications) "Сповіщення" else "Історія операцій",
                if (notifications) null else "${events.size} записів · скани, цінники, кошик, замовлення",
            )
            if (!notifications) ua.chudo.scanner.ui.common.MineSearchField(
                query, { query = it }, "Назва або артикул", onSubmit = {},
                modifier = Modifier.padding(start = 16.dp, top = 6.dp, end = 16.dp, bottom = 4.dp),
            )
            if (!notifications) Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HISTORY_FILTERS.forEach { option ->
                    val n = if (option == null) events.size else events.count { it.kind == option }
                    ProtoChip("${option?.let(::historyFilterTitle) ?: "Усі"} · $n", filter == option, { filter = option })
                }
            }
        }
        if (handoffs.isNotEmpty()) {
            item { GroupLabel("Кошики для вас", Modifier.padding(start = 16.dp)) }
            itemsIndexed(handoffs, key = { _, it -> "h-" + it.id }) { i, h -> GroupItem(i, handoffs.size) {
                Row(
                    Modifier.fillMaxWidth().background(if (!h.read) m.info.copy(alpha = 0.05f).compositeOver(m.card) else m.card)
                        .clickable(onClickLabel = "Відкрити кошик") { onOpenHandoff(h) }
                        .heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconTile(R.drawable.ic_redesign_shopping_cart, m.infoTint, m.info)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(h.title, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, color = m.text)
                        Text(h.detail, fontSize = 14.sp, lineHeight = 18.sp, color = m.textSecondary)
                        // Як у прототипі: явна кнопка «Відкрити кошик».
                        Box(
                            Modifier.padding(top = 8.dp).heightIn(min = 44.dp).clip(Mine.pillShape).background(m.accent)
                                .clickable(onClickLabel = "Відкрити кошик") { onOpenHandoff(h) }.padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) { Text(HANDOFF_ACTION, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = m.onAccent) }
                    }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (h.at > 0) Text(Instant.ofEpochMilli(h.at).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm")), color = m.textTertiary, fontSize = 15.sp)
                        if (!h.read) Box(Modifier.size(10.dp).background(m.info, CircleShape))
                    }
                }
            } }
        }
        visible.groupBy { Instant.ofEpochMilli(it.time).atZone(zone).toLocalDate() }.forEach { (day, rows) ->
            item {
                GroupLabel(
                    when (day) {
                        today -> "Сьогодні"
                        today.minusDays(1) -> "Учора"
                        else -> day.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
                    },
                    Modifier.padding(start = 16.dp),
                )
            }
            itemsIndexed(rows) { i, event -> GroupItem(i, rows.size) {
                val fresh = notifications && event.time > readAt
                Row(
                    Modifier.fillMaxWidth().background(if (fresh) m.info.copy(alpha = 0.05f).compositeOver(m.card) else m.card)
                        .heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = if (notifications) Alignment.Top else Alignment.CenterVertically,
                ) {
                    val (tileBg, tileInk) = when (event.kind) {
                        ActivityKind.PRINT -> m.accentTone to m.link
                        ActivityKind.ORDER, ActivityKind.CART -> m.infoTint to m.info
                        else -> m.fill to m.text
                    }
                    IconTile(activityIcon(event.kind), tileBg, tileInk)
                    val time = Instant.ofEpochMilli(event.time).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm"))
                    if (notifications) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(event.title, fontSize = 16.sp, lineHeight = 20.sp, color = m.text)
                            if (event.detail.isNotBlank()) Text(event.detail, fontSize = 14.sp, lineHeight = 18.sp, color = m.textSecondary)
                        }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(time, color = m.textTertiary, fontSize = 15.sp)
                            if (fresh) Box(Modifier.size(10.dp).background(m.info, CircleShape))
                        }
                    } else {
                        // Як у прототипі: назва, під нею «18:41 · подробиці», праворуч — мітка виду.
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(event.title, fontSize = 16.sp, lineHeight = 20.sp, color = m.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(historyLine(time, event.detail), fontSize = 14.sp, lineHeight = 18.sp, color = m.textSecondary)
                        }
                        Text(
                            historyBadge(event.kind),
                            Modifier.background(tileBg, Mine.pillShape).padding(horizontal = 10.dp, vertical = 5.dp),
                            fontSize = 14.sp, fontWeight = FontWeight.Bold, color = tileInk, maxLines = 1,
                        )
                    }
                }
            } }
        }
        if (visible.isEmpty() && handoffs.isEmpty()) item {
            Column(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier.size(64.dp).background(m.surface, CircleShape).border(1.dp, m.line, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(if (notifications) R.drawable.ic_redesign_bell else R.drawable.ic_redesign_history), null,
                        Modifier.size(28.dp), tint = m.textSecondary,
                    )
                }
                Text(
                    if (notifications) "Сповіщень поки немає" else "Операцій поки немає",
                    Modifier.widthIn(max = 300.dp), fontSize = 17.sp, color = m.textSecondary, textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun FilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val m = Mine.colors
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier.height(ua.chudo.scanner.ui.theme.ChipHeight).background(if (selected) m.text else m.card, shape)
            .border(1.dp, if (selected) m.text else m.outline, shape)
            .toggleable(selected, role = Role.Tab, onValueChange = { onClick() }).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = if (selected) m.card else m.textSecondary)
    }
}

/** Фільтри історії, як у прототипі: «Усі · Скани · Цінники · Кошик» і ще «Замовлення». */
internal val HISTORY_FILTERS: List<ActivityKind?> = listOf(null, ActivityKind.SCAN, ActivityKind.PRINT, ActivityKind.CART, ActivityKind.ORDER)

internal fun historyFilterTitle(kind: ActivityKind): String = when (kind) {
    ActivityKind.PRINT -> "Цінники"
    else -> kind.title
}

/** Мітка праворуч у рядку історії. */
internal fun historyBadge(kind: ActivityKind): String = when (kind) {
    ActivityKind.SCAN -> "Скан"
    ActivityKind.PRINT -> "Цінник"
    ActivityKind.CART -> "Кошик"
    ActivityKind.ORDER -> "Замовлення"
    ActivityKind.STOCK -> "Залишки"
    ActivityKind.PRINTER -> "Принтер"
}

/** «18:41 · 649 ₴ · 3 шт». */
internal fun historyLine(time: String, detail: String): String = listOf(time, detail.trim()).filter(String::isNotEmpty).joinToString(" · ")

/** Пошук «Назва або артикул»: у назві й подробицях, без регістру. */
internal fun activityMatches(event: ShopActivity, query: String): Boolean {
    val q = query.trim()
    return q.isEmpty() || event.title.contains(q, ignoreCase = true) || event.detail.contains(q, ignoreCase = true)
}

/** Кнопка в кошику, пересланому касиру, як у прототипі. */
internal const val HANDOFF_ACTION = "Відкрити кошик"
