package app.ruststeps.ui.kit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Всё, что показывается поверх экрана: лист, вопрос, короткое сообщение. */
class Overlay {
    class Sheet(val title: String, val content: @Composable ColumnScope.() -> Unit)
    class Question(val title: String, val text: String, val yes: String, val danger: Boolean, val run: () -> Unit)
    class Note(val text: String)

    var sheet by mutableStateOf<Sheet?>(null)
        private set
    var question by mutableStateOf<Question?>(null)
        private set
    var note by mutableStateOf<Note?>(null)
        internal set

    fun sheet(title: String, content: @Composable ColumnScope.() -> Unit) {
        sheet = Sheet(title, content)
    }

    fun ask(title: String, text: String, yes: String, danger: Boolean = false, run: () -> Unit) {
        question = Question(title, text, yes, danger, run)
    }

    fun toast(text: String) { note = Note(text) }

    fun closeSheet() { sheet = null }
    fun closeQuestion() { question = null }

    val open get() = sheet != null || question != null

    /** Закрывает верхний слой; `false`, если закрывать нечего. */
    fun back(): Boolean = when {
        question != null -> { closeQuestion(); true }
        sheet != null -> { closeSheet(); true }
        else -> false
    }
}

val LocalOverlay = staticCompositionLocalOf<Overlay> { error("Overlay не задан") }

@Composable
fun OverlayHost(o: Overlay) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val c = Look.colors
    val wide = maxWidth > 700.dp
    val height = maxHeight
    // Пока лист уезжает, показываем прежнее содержимое.
    var lastSheet by remember { mutableStateOf<Overlay.Sheet?>(null) }
    var lastQuestion by remember { mutableStateOf<Overlay.Question?>(null) }
    var lastNote by remember { mutableStateOf<Overlay.Note?>(null) }
    o.sheet?.let { lastSheet = it }
    o.question?.let { lastQuestion = it }
    o.note?.let { lastNote = it }

    /** Нажатия на сам лист не должны доставаться экрану под ним. */
    @Composable
    fun Modifier.solid() = clickable(remember { MutableInteractionSource() }, null) {}

    AnimatedVisibility(o.open, enter = fadeIn(tween(150)), exit = fadeOut(tween(150))) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (c.dark) 0.6f else 0.4f)).clickable(remember { MutableInteractionSource() }, null) { o.back() })
    }
    AnimatedVisibility(
        o.sheet != null, Modifier.align(if (wide) Alignment.Center else Alignment.BottomCenter),
        enter = if (wide) fadeIn(tween(120)) else slideInVertically(tween(220)) { it }, exit = if (wide) fadeOut(tween(120)) else slideOutVertically(tween(200)) { it },
    ) {
        val s = lastSheet ?: return@AnimatedVisibility
        // С ключом новый лист начинается с чистого состояния, даже если прежний ещё уезжает.
        var drag by key(s) { remember { mutableFloatStateOf(0f) } }
        val shape = if (wide) Corner else RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
        Column(
            Modifier.offset { IntOffset(0, drag.roundToInt()) }.widthIn(max = if (wide) 480.dp else 640.dp).fillMaxWidth().clip(shape).background(c.raised)
                .then(if (c.dark) Modifier.border(1.dp, c.border, shape) else Modifier).solid(),
        ) {
            Row(
                Modifier.fillMaxWidth().then(
                    if (wide) Modifier else Modifier.draggable(
                        rememberDraggableState { drag = (drag + it).coerceAtLeast(0f) }, Orientation.Vertical,
                        onDragStopped = { v -> if (drag > 220 || v > 900) o.closeSheet() else drag = 0f },
                    ),
                ).padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Label(s.title, Look.type.section, Modifier.weight(1f))
                IconBtn(Icons.Close, "Закрыть", o::closeSheet, glyph = 18.dp)
            }
            Column(
                Modifier.heightIn(max = height * 0.8f).verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding()
                    .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp),
                Arrangement.spacedBy(16.dp),
            ) { key(s) { s.content(this) } }
        }
    }
    AnimatedVisibility(o.question != null, Modifier.align(Alignment.Center), enter = fadeIn(tween(120)), exit = fadeOut(tween(120))) {
        val q = lastQuestion ?: return@AnimatedVisibility
        Column(
            Modifier.padding(24.dp).widthIn(max = 400.dp).fillMaxWidth().clip(Corner).background(c.raised)
                .then(if (c.dark) Modifier.border(1.dp, c.border, Corner) else Modifier).solid().padding(start = 20.dp, end = 12.dp, top = 20.dp, bottom = 12.dp),
            Arrangement.spacedBy(8.dp),
        ) {
            Label(q.title, Look.type.section)
            Label(q.text, color = c.secondary, modifier = Modifier.padding(end = 8.dp))
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(4.dp, Alignment.End)) {
                Btn("Отмена", o::closeQuestion, kind = Fill.GHOST)
                Btn(q.yes, { o.closeQuestion(); q.run() }, kind = Fill.GHOST, tone = if (q.danger) c.red else c.blue)
            }
        }
    }
    // Не закрывает кнопки: на телефоне встаёт над нижней панелью, в широком окне — в левый угол, где кнопок нет.
    val corner = LocalWide.current
    AnimatedVisibility(
        o.note != null, Modifier.align(if (corner) Alignment.BottomStart else Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (corner) 12.dp else 68.dp),
        enter = slideInVertically(tween(180)) { it / 2 } + fadeIn(tween(180)), exit = fadeOut(tween(180)),
    ) {
        val n = lastNote ?: return@AnimatedVisibility
        Box(Modifier.padding(horizontal = 12.dp).widthIn(max = 480.dp).background(if (c.dark) Color(0xFF3A4046) else Color(0xFF21272A), SmallCorner).padding(horizontal = 16.dp, vertical = 14.dp)) {
            Label(n.text, Look.type.small, color = Color(0xFFF2F4F8))
        }
    }
    LaunchedEffect(o.note) {
        if (o.note != null) {
            delay(3_500)
            o.note = null
        }
    }
}
