package ua.chudo.shared.ui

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
import androidx.compose.foundation.layout.safeDrawingPadding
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
import ua.chudo.shared.auth.JobTitle
import ua.chudo.shared.res.Res
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.layout.ContentScale
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.res.story_home
import ua.chudo.shared.res.story_catalog
import ua.chudo.shared.res.story_card
import ua.chudo.shared.res.story_scan
import ua.chudo.shared.res.story_pc
import ua.chudo.shared.res.story_pc_list
import ua.chudo.shared.res.story_pair1
import ua.chudo.shared.res.story_pair2
import ua.chudo.shared.res.story_pair3
import ua.chudo.shared.res.story_job1
import ua.chudo.shared.res.story_job2
import ua.chudo.shared.res.story_job3
import ua.chudo.shared.res.ic_redesign_check
import ua.chudo.shared.res.ic_redesign_x

/** Скільки триває одна історія, як у прототипі: смужка вгорі заповнюється за 6 с. */
private const val STORY_MS = 6000

private enum class StoryTone { ORANGE, BLUE, GREEN }

/** Історія «Що нового»: мітка, заголовок, текст і анімована картинка. Тексти — лише символами зі шрифту. */
private class Story(
    val tag: String, val tone: StoryTone, val title: String, val text: String,
    val ms: Int = STORY_MS, val visual: @Composable () -> Unit,
)

private val STORIES = listOf(
    Story("iPhone · друк", StoryTone.BLUE, "Цінники друкуються з iPhone",
        "Просто в браузері: картка товару → «Цінник». Етикетки 40×24 і A4 виходять на принтері магазину. Комп’ютер із «ЧудоСкан Друк» має бути увімкнений.", 8000) {
        PhoneShots(listOf(
            Shot(Res.drawable.story_scan, laser = true),
            Shot(Res.drawable.story_card, tapX = 0.73f, tapY = 0.957f, pill = "Друкуємо"),
        ))
    },
    Story("Застосунок · нова версія", StoryTone.ORANGE, "Новий дизайн. Усе на своїх місцях",
        "Кнопки там, де ви звикли. Ціни й залишки читаються легше, а сканер — завжди під пальцем.", 7500) {
        PhoneShots(listOf(
            Shot(Res.drawable.story_home, tapX = 0.30f, tapY = 0.957f),
            Shot(Res.drawable.story_catalog, tapX = 0.32f, tapY = 0.14f),
            Shot(Res.drawable.story_card),
        ))
    },
    Story("Сканер", StoryTone.ORANGE, "Сканер читає будь-де",
        "Дрібні й далекі штрихкоди, темрява, коробки з ITF-14. Камера сама наближає й вмикає ліхтарик, коли темно.", 6500) {
        PhoneShots(listOf(Shot(Res.drawable.story_scan, laser = true), Shot(Res.drawable.story_card)))
    },
    Story("Пошук", StoryTone.GREEN, "Знайдеться кожен товар",
        "Шукайте за кодом BOC, артикулом чи штрихкодом. Торкніться коду на картці, щоб скопіювати.", 6500) {
        PhoneShots(listOf(
            Shot(Res.drawable.story_home, tapX = 0.46f, tapY = 0.84f),
            Shot(Res.drawable.story_card, tapX = 0.51f, tapY = 0.576f, pill = "Скопійовано"),
        ))
    },
    Story("ЧудоСкан Друк · для ПК", StoryTone.BLUE, "Друк через будь-який принтер Windows",
        "Цінники A4 і етикетки 40×24 — через комп’ютер магазину. USB, мережеві й спільні принтери. Wi-Fi на принтері не потрібен.") { PcWindow() },
    Story("ЧудоСкан Друк · підключення", StoryTone.BLUE, "Три кроки — і друкуєте з телефону",
        "Профіль → «Принтери» → «Підключити комп’ютер» і шестизначний код з вікна програми.", 8000) {
        PhoneShots(listOf(
            Shot(Res.drawable.story_pc_list, tapX = 0.5f, tapY = 0.667f),
            Shot(Res.drawable.story_pair1),
            Shot(Res.drawable.story_pair2),
            Shot(Res.drawable.story_pair3),
        ))
    },
    Story("Реєстрація", StoryTone.GREEN, "Посада — одразу в анкеті",
        "Під час реєстрації виберіть свою посаду. Адміністратор одразу побачить її й призначить права.", 7000) {
        PhoneShots(listOf(
            Shot(Res.drawable.story_job1, tapX = 0.5f, tapY = 0.815f),
            Shot(Res.drawable.story_job2, tapX = 0.25f, tapY = 0.813f),
            Shot(Res.drawable.story_job3),
        ))
    },
)

/**
 * «Що нового» як історії в прототипі: смужки вгорі заповнюються самі, торкання ліворуч — назад, праворуч — далі.
 * «Уся історія» — повний список змін ([onAll]).
 */
@Composable
internal fun WhatsNewStories(onClose: () -> Unit, onAll: () -> Unit, start: Int = 0) {
    val m = Mine.colors
    var index by remember { mutableIntStateOf(start.coerceIn(0, STORIES.lastIndex)) }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(index) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(STORIES[index].ms, easing = LinearEasing))
        index = (index + 1) % STORIES.size
    }
    fun go(step: Int) {
        val next = index + step
        if (next >= STORIES.size) onClose() else index = next.coerceAtLeast(0)
    }
    Column(Modifier.fillMaxSize().background(m.bg).safeDrawingPadding()) {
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
            RoundButton(Res.drawable.ic_redesign_x, "Закрити", onClose)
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
        Box(Modifier.weight(1f).fillMaxWidth().padding(bottom = 4.dp), contentAlignment = Alignment.TopCenter) { s.visual() }
    }
}

/** Поява знизу з затримкою за порядком — як .r1–.r4 у прототипі. */
@Composable
private fun Rise(order: Int, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val inspect = androidx.compose.ui.platform.LocalInspectionMode.current
    // У превʼю й знімках дизайну анімацій немає — одразу видно.
    val shown = remember { Animatable(if (inspect) 1f else 0f) }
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

/**
 * Кадр справжнього екрана застосунку (знято на телефоні). [tapX]/[tapY] — куди торкається палець (частки кадру),
 * [laser] — бігуча лінія над камерою сканера, [pill] — підказка, що з'являється після дотику.
 */
private class Shot(val image: DrawableResource, val tapX: Float = -1f, val tapY: Float = -1f, val laser: Boolean = false, val pill: String? = null)

private val PhoneInk = Color(0xFF0B0B0D)
private val Orange = Color(0xFFFF7500)

/** Віконце камери на кадрі сканера (частки кадру) — там бігає лінія. */
private const val CAM_L = 0.037f
private const val CAM_T = 0.162f
private const val CAM_R = 0.963f
private const val CAM_B = 0.705f

/** Справжні екрани в рамці телефона: кадри змінюються плавно, «палець» торкається того, що відкриється далі. */
@Composable
private fun PhoneShots(shots: List<Shot>) = Rise(3, Modifier.fillMaxHeight()) {
    var i by remember { mutableIntStateOf(0) }
    val touch = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        val step = 1700L
        while (true) {
            touch.snapTo(0f)
            if (shots[i].tapX >= 0f) {
                delay(step / 2)
                touch.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
                delay(step / 2 - 250)
            } else delay(step)
            i = (i + 1) % shots.size
        }
    }
    Box(
        Modifier.fillMaxHeight().aspectRatio(540f / 1050f, matchHeightConstraintsFirst = true)
            .shadow(24.dp, RoundedCornerShape(30.dp)).background(PhoneInk, RoundedCornerShape(30.dp)).padding(6.dp),
    ) {
        Crossfade(i, Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp)), animationSpec = tween(420), label = "shot") { k ->
            val shot = shots[k]
            BoxWithConstraints(Modifier.fillMaxSize()) {
                Image(painterResource(shot.image), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
                if (shot.laser) Laser()
                if (shot.tapX >= 0f && k == i) {
                    val t = touch.value
                    Canvas(Modifier.fillMaxSize()) {
                        val c = Offset(size.width * shot.tapX, size.height * shot.tapY)
                        if (t > 0f) {
                            drawCircle(Color.White.copy(alpha = 0.35f * (1f - t)), radius = 10.dp.toPx() + 22.dp.toPx() * t, center = c)
                            drawCircle(Color.White.copy(alpha = 0.75f * (1f - t * 0.6f)), radius = 9.dp.toPx(), center = c)
                        }
                    }
                    val pill = shot.pill
                    if (pill != null && t > 0.5f) {
                        Box(Modifier.offset(x = maxWidth * shot.tapX - 46.dp, y = maxHeight * shot.tapY - 46.dp).graphicsLayer { alpha = ((t - 0.5f) * 2f).coerceIn(0f, 1f) }) {
                            ProtoPill(pill, Color(0xFF1F7A3A), Color.White)
                        }
                    }
                }
            }
        }
    }
}

/** Бігуча лінія над віконцем камери — як сканер шукає штрихкод. */
@Composable
private fun Laser() {
    val t = rememberInfiniteTransition(label = "laser")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "p")
    Canvas(Modifier.fillMaxSize()) {
        val l = size.width * CAM_L + 10.dp.toPx()
        val r = size.width * CAM_R - 10.dp.toPx()
        val y = size.height * (CAM_T + (CAM_B - CAM_T) * (0.2f + 0.6f * p))
        drawLine(Orange.copy(alpha = 0.9f), Offset(l, y), Offset(r, y), 2.5.dp.toPx())
    }
}

/** Справжнє вікно «ЧудоСкан Друк» на комп'ютері (код — приклад). */
@Composable
private fun PcWindow() = Rise(3, Modifier.fillMaxWidth()) {
    Floating {
        Image(
            painterResource(Res.drawable.story_pc), "Вікно «ЧудоСкан Друк»",
            Modifier.fillMaxWidth().aspectRatio(552f / 398f).shadow(20.dp, RoundedCornerShape(10.dp)).clip(RoundedCornerShape(10.dp)),
            contentScale = ContentScale.Fit,
        )
    }
}
