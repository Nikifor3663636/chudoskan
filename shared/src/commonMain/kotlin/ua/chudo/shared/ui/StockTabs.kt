package ua.chudo.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.data.StoreLine
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_check
import ua.chudo.shared.res.ic_redesign_printer

/** Вкладки «Залишків», як у прототипі: «Акції · Новинки · Закінчуються»; «Магазин» — товари магазину, як було. */
enum class StockTab(val label: String, val highlight: String?) {
    STORE("Магазин", null), PROMO("Акції", "promo"), NEW("Новинки", "new"), LOW("Закінчуються", null),
}

/** Скільки штук — «закінчується» (як бурштиновий рівень на картці товару: 1–2 шт). */
internal const val LOW_STOCK_MAX = 2.0

/** «Закінчуються»: товари свого магазину з 1–2 шт, спершу найменше. */
fun lowStock(lines: List<StoreLine>): List<StoreLine> =
    lines.filter { it.qty > 0 && it.qty <= LOW_STOCK_MAX }.sortedWith(compareBy({ it.qty }, { it.name }))

/** «1 цінник», «2 цінники», «5 цінників». */
fun tagsWord(n: Int): String {
    val word = when {
        n % 100 in 11..14 -> "цінників"
        n % 10 == 1 -> "цінник"
        n % 10 in 2..4 -> "цінники"
        else -> "цінників"
    }
    return "$n $word"
}

/** «Закінчуються» — лише тим, кому видно кількість (продавцям без кількості — лише «є / немає», рішення власника). */
fun stockTabs(countsVisible: Boolean): List<StockTab> = StockTab.entries.filter { it != StockTab.LOW || countsVisible }

/** Сегменти як у прототипі: сіра доріжка, вибраний — біла пігулка; не вміщаються — гортаються. */
@Composable
internal fun StockTabsBar(tab: StockTab, tabs: List<StockTab>, onPick: (StockTab) -> Unit, modifier: Modifier = Modifier) {
    val m = Mine.colors
    val scroll = rememberScrollState()
    LaunchedEffect(tab) {
        if (tab == tabs.lastOrNull()) scroll.animateScrollTo(scroll.maxValue) else if (tab == tabs.firstOrNull()) scroll.animateScrollTo(0)
    }
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(16.dp)).background(m.field)
            .horizontalScroll(scroll).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tabs.forEach { t ->
            val on = t == tab
            Box(
                Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).background(if (on) m.card else Color.Transparent)
                    .semantics { selected = on }.clickable(role = Role.Tab) { if (!on) onPick(t) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) { Text(t.label, fontSize = 16.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, color = m.text, maxLines = 1, softWrap = false) }
        }
    }
}

/** «Позначте товари для цінників» і «Вибрати всі» / «Зняти всі». */
@Composable
internal fun StockPickHeader(allPicked: Boolean, enabled: Boolean, onAll: () -> Unit) {
    val m = Mine.colors
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Позначте товари для цінників", Modifier.weight(1f), fontSize = 15.sp, color = m.textSecondary)
        if (enabled) Box(
            Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onAll).padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) { Text(if (allPicked) "Зняти всі" else "Вибрати всі", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = m.link) }
    }
}

/** Кружечок-позначка в рядку (48 dp під палець): помаранчевий з галочкою — вибрано. */
@Composable
internal fun StockCheck(checked: Boolean, busy: Boolean, onToggle: () -> Unit) {
    val m = Mine.colors
    Box(Modifier.size(48.dp).clip(CircleShape).toggleable(checked, role = Role.Checkbox, onValueChange = { onToggle() }), contentAlignment = Alignment.Center) {
        if (busy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp, color = m.accent)
        else if (checked) Box(Modifier.size(30.dp).background(m.accent, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(Res.drawable.ic_redesign_check), null, Modifier.size(20.dp), tint = m.onAccent)
        } else Box(Modifier.size(30.dp).border(2.dp, m.outline, CircleShape))
    }
}

/** Темна панель унизу, як у прототипі: «2 цінники · пакетом» і «Друкувати». */
@Composable
internal fun StockPrintBar(count: Int, onPrint: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), shape = RoundedCornerShape(20.dp), color = Color(0xFF1C1D20), contentColor = Color.White) {
        Row(Modifier.padding(start = 18.dp, end = 10.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(tagsWord(count), fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("пакетом", fontSize = 14.sp, color = Color.White.copy(alpha = 0.7f), maxLines = 1)
            }
            ProtoButton("Друкувати", onPrint, Modifier.widthIn(max = 180.dp), icon = Res.drawable.ic_redesign_printer)
        }
    }
}
