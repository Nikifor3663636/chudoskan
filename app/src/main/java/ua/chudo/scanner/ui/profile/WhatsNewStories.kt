package ua.chudo.scanner.ui.profile

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import ua.chudo.scanner.data.JobTitle
import ua.chudo.scanner.R
import ua.chudo.scanner.ui.common.ProtoButton
import ua.chudo.scanner.ui.common.ProtoPill
import ua.chudo.scanner.ui.common.RoundButton
import ua.chudo.scanner.ui.common.fill
import ua.chudo.scanner.ui.theme.Mine

/** Скільки триває одна історія, як у прототипі: смужка вгорі заповнюється за 6 с. */
private const val STORY_MS = 6000

private enum class StoryTone { ORANGE, BLUE, GREEN }

/** Історія «Що нового»: мітка, заголовок, текст і анімована картинка. Тексти — лише символами зі шрифту. */
private class Story(val tag: String, val tone: StoryTone, val title: String, val text: String, val visual: @Composable () -> Unit)

private val STORIES = listOf(
    Story("Застосунок · нова версія", StoryTone.ORANGE, "Новий дизайн. Усе на своїх місцях",
        "Кнопки там, де ви звикли. Ціни й залишки читаються легше, а сканер — завжди під пальцем.") { PhoneMock() },
    Story("Сканер", StoryTone.ORANGE, "Сканер читає будь-де",
        "Дрібні й далекі штрихкоди, темрява, коробки з ITF-14. Камера сама наближає й вмикає ліхтарик, коли темно.") { ScanMock() },
    Story("Пошук", StoryTone.GREEN, "Знайдеться кожен товар з 1С",
        "Шукайте за кодом BOC, артикулом чи штрихкодом. Торкніться коду на картці, щоб скопіювати.") { CodesMock() },
    Story("ЧудоСкан Друк · для ПК", StoryTone.BLUE, "Друк через будь-який принтер Windows",
        "Цінники A4 і етикетки 40×24 — через комп’ютер магазину. USB, мережеві й спільні принтери. Wi-Fi на принтері не потрібен.") { PrintPcMock() },
    Story("ЧудоСкан Друк · підключення", StoryTone.BLUE, "Три кроки — і друкуєте з телефону", "") { StepsMock() },
    Story("Реєстрація", StoryTone.GREEN, "Посада — одразу в анкеті",
        "Під час реєстрації виберіть свою посаду. Адміністратор одразу побачить її й призначить права.") { JobMock() },
)

/**
 * «Що нового» як історії в прототипі: смужки вгорі заповнюються самі, торкання ліворуч — назад, праворуч — далі.
 * «Уся історія» — повний список змін ([onAll]).
 */
@Composable
internal fun WhatsNewStories(onClose: () -> Unit, onAll: () -> Unit) {
    val m = Mine.colors
    var index by remember { mutableIntStateOf(0) }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(index) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(STORY_MS, easing = LinearEasing))
        index = (index + 1) % STORIES.size
    }
    fun go(step: Int) {
        val next = index + step
        if (next >= STORIES.size) onClose() else index = next.coerceAtLeast(0)
    }
    Column(Modifier.fillMaxSize().background(m.bg).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            STORIES.indices.forEach { k ->
                val fill = when {
                    k < index -> 1f
                    k == index -> progress.value
                    else -> 0f
                }
                Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0x477F7F87))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(fill).background(m.accent))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Що нового · ${index + 1} з ${STORIES.size}", Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = m.textSecondary)
            RoundButton(R.drawable.ic_redesign_x, "Закрити", onClose)
        }
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            key(index) { StoryBody(STORIES[index]) }
            // Невидимі зони, як в історіях: ліва третина — назад, права — далі.
            Row(Modifier.matchParentSize()) {
                val none = remember { MutableInteractionSource() }
                Box(Modifier.weight(0.28f).fillMaxHeight().semantics { contentDescription = "Попередня" }.clickable(none, null) { go(-1) })
                Spacer(Modifier.weight(0.44f))
                Box(Modifier.weight(0.28f).fillMaxHeight().semantics { contentDescription = "Наступна" }.clickable(none, null) { go(1) })
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ProtoButton("Уся історія", onAll, Modifier.weight(1f), bg = m.fill, color = m.text)
            ProtoButton(if (index == STORIES.lastIndex) "Зрозуміло" else "Далі", { go(1) }, Modifier.weight(1.4f))
        }
    }
}

@Composable
private fun StoryBody(s: Story) {
    val m = Mine.colors
    val (tone, ink) = when (s.tone) {
        StoryTone.ORANGE -> m.accentTone to m.link
        StoryTone.BLUE -> m.infoTint to m.info
        StoryTone.GREEN -> m.successTint to m.success
    }
    Column(Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Rise(0) {
            Text(s.tag, Modifier.clip(RoundedCornerShape(14.dp)).background(tone).padding(horizontal = 12.dp, vertical = 5.dp), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = ink)
        }
        Rise(1) { Text(s.title, fontSize = 31.sp, lineHeight = 37.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp, color = m.text) }
        if (s.text.isNotEmpty()) Rise(2) { Text(s.text, fontSize = 16.sp, lineHeight = 22.sp, color = m.textSecondary) }
        Spacer(Modifier.height(6.dp))
        s.visual()
    }
}

/** Поява знизу з затримкою за порядком — як .r1–.r4 у прототипі. */
@Composable
private fun Rise(order: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(order * 80L)
        shown.animateTo(1f, tween(450, easing = FastOutSlowInEasing))
    }
    Box(modifier.graphicsLayer { alpha = shown.value; translationY = (1f - shown.value) * 16.dp.toPx() }) { content() }
}

/** Повільне «плавання» вгору-вниз — .float у прототипі. */
@Composable
private fun Floating(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val t = rememberInfiniteTransition(label = "float")
    val y by t.animateFloat(-4f, 4f, infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "y")
    Box(modifier.graphicsLayer { translationY = y.dp.toPx() }) { content() }
}

/** Пульсація помаранчевої кнопки. */
@Composable
private fun Pulse(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val t = rememberInfiniteTransition(label = "pulse")
    val s by t.animateFloat(1f, 1.12f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "s")
    Box(modifier.graphicsLayer { scaleX = s; scaleY = s }) { content() }
}

private val Ink = Color(0xFF1C1C1E)
private val Paper = Color(0xFFF2F2F7)
private val Orange = Color(0xFFFF7500)

@Composable
private fun PhoneMock() = Rise(3, Modifier.fillMaxWidth()) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.width(200.dp).height(330.dp).shadow(24.dp, RoundedCornerShape(30.dp)).background(Ink, RoundedCornerShape(30.dp)).padding(7.dp)) {
            Floating(Modifier.fillMaxSize()) {
                Column(
                    Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp)).background(Paper).padding(start = 10.dp, end = 10.dp, top = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Text("Добрий день!", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Ink)
                    Box(Modifier.fillMaxWidth().height(22.dp).background(Color.White, RoundedCornerShape(11.dp)))
                    Box(Modifier.fillMaxWidth().height(58.dp).background(Color.White, RoundedCornerShape(10.dp)))
                    repeat(2) { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            repeat(2) { col ->
                                Box(Modifier.weight(1f).height(52.dp).background(if (row == 0 && col == 0) Orange else Color.White, RoundedCornerShape(10.dp)))
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.padding(horizontal = 0.dp).fillMaxWidth().height(38.dp).background(Color.White), contentAlignment = Alignment.Center) {
                        Pulse { Box(Modifier.size(26.dp).background(Orange, RoundedCornerShape(9.dp))) }
                    }
                }
            }
        }
    }
}

/** Темний видошукач: штрихкод, помаранчеві кути й бігуча лінія. */
@Composable
private fun ScanMock() = Rise(3, Modifier.fillMaxWidth()) {
    val t = rememberInfiniteTransition(label = "laser")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "p")
    Canvas(Modifier.fillMaxWidth().height(190.dp).shadow(20.dp, RoundedCornerShape(24.dp)).clip(RoundedCornerShape(24.dp)).background(Ink)) {
        val w = size.width * 0.72f
        val h = size.height * 0.62f
        val left = (size.width - w) / 2
        val top = (size.height - h) / 2
        // Штрихкод зі смуг різної товщини.
        var x = left + w * 0.12f
        val bars = listOf(3, 1, 2, 1, 3, 2, 1, 1, 3, 1, 2, 2, 1, 3, 1, 2, 1, 1, 2, 3, 1, 2, 1, 3)
        val unit = (w * 0.76f) / (bars.sum() + bars.size)
        bars.forEach { b ->
            drawRect(Color.White.copy(alpha = 0.9f), Offset(x, top + h * 0.2f), androidx.compose.ui.geometry.Size(b * unit, h * 0.6f))
            x += (b + 1) * unit
        }
        val len = 26.dp.toPx()
        val sw = 4.dp.toPx()
        listOf(left to top, left + w to top, left to top + h, left + w to top + h).forEach { (cx, cy) ->
            val dx = if (cx == left) len else -len
            val dy = if (cy == top) len else -len
            drawLine(Orange, Offset(cx, cy), Offset(cx + dx, cy), sw, androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(Orange, Offset(cx, cy), Offset(cx, cy + dy), sw, androidx.compose.ui.graphics.StrokeCap.Round)
        }
        val y = top + h * (0.15f + 0.7f * p)
        drawLine(Orange.copy(alpha = 0.9f), Offset(left + 10.dp.toPx(), y), Offset(left + w - 10.dp.toPx(), y), 2.dp.toPx())
    }
}

/** Коди товару пігулками; одна «копіюється». */
@Composable
private fun CodesMock() {
    val m = Mine.colors
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf("арт. 10954", "BOC022446", "4823077601234").forEachIndexed { i, code ->
            Rise(i + 3) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(m.card).padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(code, Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = m.text)
                    if (i == 1) Floating { ProtoPill("Скопійовано", m.successTint, m.success) }
                }
            }
        }
    }
}

/** Вікно програми «ЧудоСкан Друк» з кодом для телефону. */
@Composable
private fun PrintPcMock() = Rise(3, Modifier.fillMaxWidth()) {
    Column(Modifier.fillMaxWidth().shadow(20.dp, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp)).background(Color.White)) {
        Row(Modifier.fillMaxWidth().height(30.dp).background(Color(0xFFF3F3F3)).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).background(Orange, RoundedCornerShape(3.dp)))
            Text("ЧудоСкан Друк", Modifier.padding(start = 8.dp), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        }
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Код для телефону", fontSize = 13.sp, color = Color(0xFF6C6C70))
            Floating { Text("482 913", fontSize = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = 6.sp, color = Ink) }
            listOf("GoDEX G500 · USB · 40×24", "Brother HL · мережа · A4").forEach {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Paper).padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(Color(0xFF34C759), CircleShape))
                    Text(it, Modifier.padding(start = 8.dp), fontSize = 13.sp, color = Ink)
                }
            }
        }
    }
}

@Composable
private fun StepsMock() {
    val m = Mine.colors
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(
            "Оновіть «ЧудоСкан Друк» на ПК і застосунок на телефоні.",
            "Профіль, далі «Принтери», далі «Підключити комп’ютер» — і шестизначний код з вікна програми.",
            "Під час друку виберіть чергу потрібного формату. Перевірка — «Тест вибраного принтера».",
        ).forEachIndexed { i, text ->
            Rise(i + 1) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(m.card).padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(Modifier.size(34.dp).background(m.accent, CircleShape), contentAlignment = Alignment.Center) {
                        Text("${i + 1}", fontWeight = FontWeight.ExtraBold, color = m.onAccent)
                    }
                    Text(text, Modifier.weight(1f), fontSize = 15.sp, lineHeight = 20.sp, color = m.text)
                }
            }
        }
    }
}

/** Поле «Посада» з розгорнутим списком — посади як у застосунку. */
@Composable
private fun JobMock() = Rise(3, Modifier.fillMaxWidth()) {
    val m = Mine.colors
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(m.card).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Посада", fontSize = 13.sp, color = m.textSecondary)
        Box(Modifier.fillMaxWidth().height(46.dp).border(2.dp, m.accent, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
            Text(JobTitle.SELLER.title, fontWeight = FontWeight.SemiBold, color = m.text)
        }
        Floating {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(m.fill)) {
                JobTitle.entries.forEach { job ->
                    val picked = job == JobTitle.SELLER
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(job.title, fontSize = 15.sp, fontWeight = if (picked) FontWeight.Bold else FontWeight.Normal, color = if (picked) m.link else m.text)
                        if (picked) androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_redesign_check), null, Modifier.padding(start = 6.dp).size(16.dp), tint = m.link)
                    }
                }
            }
        }
    }
}
