package ua.chudo.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_package_search
import ua.chudo.shared.res.ic_redesign_printer
import ua.chudo.shared.res.ic_redesign_scan_barcode
import ua.chudo.shared.res.ic_redesign_search
import ua.chudo.shared.res.ic_redesign_sparkles
import ua.chudo.shared.res.ic_redesign_users

/**
 * Новинка: кольоровий значок, заголовок, опис і (необов'язково) кроки.
 * Тексти — лише символами, що є в шрифті: без «→» і нерозривного дефіса (на iPhone вони були квадратиками).
 * Той самий список — в app/.../profile/ChangesScreen.kt.
 */
private class Change(val icon: DrawableResource, val tint: Color, val title: String, val text: String, val steps: List<String> = emptyList())

private val CHANGES = listOf(
    Change(
        Res.drawable.ic_redesign_scan_barcode, Color(0xFF3E88F7), "Сканер читає будь-де",
        "Дрібні й далекі штрихкоди, темрява, світлий код на темному тлі, коробки з ITF-14. Камера сама наближає, фокусується по центру й вмикає ліхтарик, коли темно.",
    ),
    Change(
        Res.drawable.ic_redesign_search, Color(0xFF34C759), "Пошук за кодом BOC і штрихкодом",
        "Знайдеться кожен товар з 1С, навіть якщо його немає в магазинах чи на сайті. Тоді картка покаже «немає в наявності».",
    ),
    Change(
        Res.drawable.ic_redesign_package_search, Color(0xFFFF9500), "Усі коди на картці",
        "Артикул, код BOC і штрихкод разом. Торкніться коду, щоб скопіювати.",
    ),
    Change(
        Res.drawable.ic_redesign_users, Color(0xFFAF52DE), "Посада в анкеті",
        "Під час реєстрації виберіть свою посаду. Адміністратор одразу побачить її в анкеті й зможе призначити посаду та права.",
    ),
    Change(
        Res.drawable.ic_redesign_printer, Color(0xFF30B0C7), "Друк через принтери Windows",
        "Цінники A4 і липкі етикетки 40 × 24 мм через комп’ютер магазину: USB, мережеві та спільні принтери Windows. Wi-Fi на принтері не потрібен, для GoDEX є друк EZPL.",
        steps = listOf(
            "Оновіть «ЧудоСкан Друк» на ПК і застосунок на телефоні.",
            "У профілі відкрийте «Принтери», далі «Підключити комп’ютер», і введіть шестизначний код із вікна програми.",
            "Під час друку виберіть чергу потрібного формату. Тест — кнопкою «Тест вибраного принтера» на ПК.",
        ),
    ),
)

/** «Що нового»: спершу історії, як у прототипі; «Уся історія» — список усіх змін. */
@Composable
fun ChangesScreen(onBack: () -> Unit) {
    var all by rememberSaveable { mutableStateOf(false) }
    if (all) ChangesList(onBack = { all = false }) else WhatsNewStories(onClose = onBack, onAll = { all = true })
}

@Composable
private fun ChangesList(onBack: () -> Unit) {
    val m = Mine.colors
    Column(Modifier.fillMaxSize().background(m.bg).safeDrawingPadding()) {
        HighlightsHeader("Що нового", onBack)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            // Як «Що нового» в Telegram: великий значок, заголовок, далі новинки однією карткою.
            Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(72.dp).clip(RoundedCornerShape(22.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFFFFA24C), Color(0xFFFF6A3D)))),
                    contentAlignment = Alignment.Center,
                ) { Icon(painterResource(Res.drawable.ic_redesign_sparkles), null, Modifier.size(38.dp), tint = Color.White) }
                Text("Що нового в ЧудоСкан", Modifier.padding(top = 14.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = m.text)
                Text("Грудень 2026", Modifier.padding(top = 4.dp), fontSize = 14.sp, color = m.textTertiary)
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(m.card)) {
                CHANGES.forEachIndexed { i, c ->
                    if (i > 0) HorizontalDivider(Modifier.padding(start = 68.dp), color = m.line)
                    ChangeRow(c)
                }
            }
        }
    }
}

@Composable
private fun ChangeRow(c: Change) {
    val m = Mine.colors
    Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(c.tint), contentAlignment = Alignment.Center) {
            Icon(painterResource(c.icon), null, Modifier.size(22.dp), tint = Color.White)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(c.title, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, color = m.text)
            Text(c.text, fontSize = 14.sp, lineHeight = 19.sp, color = m.textSecondary)
            c.steps.forEachIndexed { n, step ->
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(22.dp).clip(CircleShape).background(c.tint.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                        Text("${n + 1}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = c.tint)
                    }
                    Text(step, Modifier.weight(1f), fontSize = 14.sp, lineHeight = 19.sp, color = m.textSecondary)
                }
            }
        }
    }
}
