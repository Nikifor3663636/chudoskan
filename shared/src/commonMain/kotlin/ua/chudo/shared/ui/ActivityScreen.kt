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
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** Записати дію співробітника на цьому телефоні — як `addActivity` на Android. */
@OptIn(ExperimentalTime::class)
fun AppGraph.logActivity(employee: Employee?, kind: ActivityKind, title: String, detail: String) {
    val e = employee ?: return
    activity.add(e.uid, e.shopId, kind, title, detail, Clock.System.now().toEpochMilliseconds())
}

private fun activityIcon(kind: ActivityKind): DrawableResource = when (kind) {
    ActivityKind.PRINT, ActivityKind.PRINTER -> Res.drawable.ic_redesign_printer
    ActivityKind.CART -> Res.drawable.ic_redesign_shopping_cart
    ActivityKind.ORDER -> Res.drawable.ic_redesign_clipboard_list
    ActivityKind.SCAN -> Res.drawable.ic_redesign_scan_barcode
    ActivityKind.STOCK -> Res.drawable.ic_redesign_database
}

/** «Історія операцій» і «Сповіщення» — як на Android. */
@OptIn(ExperimentalTime::class)
@Composable
fun ActivityScreen(employee: Employee, nav: Navigator, notifications: Boolean) {
    val graph = LocalGraph.current
    val revision by graph.activity.revision.collectAsState()
    val events = remember(employee, revision) { graph.activity.list(employee.uid, employee.shopId) }
    val readAt = remember(employee, revision) { graph.activity.readAt(employee.uid, employee.shopId) }
    var filter by remember { mutableStateOf<ActivityKind?>(null) }
    val c = MaterialTheme.colorScheme
    val visible = if (notifications) notificationEvents(events) else events.filter { filter == null || it.kind == filter }
    val unread = notifications && visible.any { it.time > readAt }
    LazyColumn(Modifier.fillMaxSize().background(c.background).safeDrawingPadding()) {
        item {
            Row(Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { nav.back() }, modifier = Modifier.size(52.dp)) {
                    Icon(painterResource(Res.drawable.ic_redesign_chevron_left), "Назад", Modifier.size(28.dp), tint = c.onSurfaceVariant)
                }
                Text(if (notifications) "Сповіщення" else "Історія операцій", Modifier.weight(1f).padding(start = 4.dp), fontSize = 21.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                if (notifications) Box(
                    Modifier.height(48.dp).clickable(enabled = unread) {
                        graph.activity.readAll(employee.uid, employee.shopId, Clock.System.now().toEpochMilliseconds())
                    }.padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("Прочитати всі", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = if (unread) c.onSurface else c.onSurfaceVariant) }
            }
            if (!notifications) Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(null, ActivityKind.PRINT, ActivityKind.ORDER, ActivityKind.SCAN).forEach { option ->
                    AppFilterChip(filter == option, { filter = option }, { Text(option?.title ?: "Усе", fontSize = 16.sp) })
                }
            }
        }
        items(visible) { event ->
            val fresh = notifications && event.time > readAt
            Row(
                Modifier.fillMaxWidth().background(if (fresh) c.tertiary.copy(alpha = 0.05f).compositeOver(c.surface) else c.surface)
                    .heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = if (notifications) Alignment.Top else Alignment.CenterVertically,
            ) {
                Icon(painterResource(activityIcon(event.kind)), null, Modifier.size(26.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(event.title, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Medium)
                    if (event.detail.isNotBlank()) Text(event.detail, fontSize = 15.sp, lineHeight = 20.sp, color = c.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(formatDateTime(event.time), color = c.onSurfaceVariant, fontSize = 15.sp)
                    if (fresh) Box(Modifier.size(10.dp).background(c.tertiary, CircleShape))
                }
            }
            HorizontalDivider(color = c.outlineVariant)
        }
        if (visible.isEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(64.dp).background(c.surfaceVariant, CircleShape).border(1.dp, c.outlineVariant, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(painterResource(if (notifications) Res.drawable.ic_redesign_bell else Res.drawable.ic_redesign_history), null, Modifier.size(28.dp), tint = c.onSurfaceVariant)
                }
                Text(if (notifications) "Сповіщень немає" else "Операцій ще немає", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Suppress("unused")
private fun ShopActivity.dayKey(): Long = time / 86_400_000
