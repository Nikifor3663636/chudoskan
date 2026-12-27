package app.ruststeps.ui.kit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Всё, что показывается поверх экрана: лист, вопрос, короткое сообщение. */
class Overlay {
    class Question(val title: String, val text: String, val yes: String, val danger: Boolean, val run: () -> Unit)
    class Note(val text: String, val icon: ImageVector?, val color: Color?)

    var sheet by mutableStateOf<(@Composable ColumnScope.() -> Unit)?>(null)
        private set
    var sheetTitle by mutableStateOf("")
        private set
    var question by mutableStateOf<Question?>(null)
        private set
    var note by mutableStateOf<Note?>(null)
        internal set

    fun sheet(title: String, content: @Composable ColumnScope.() -> Unit) {
        sheetTitle = title
        sheet = content
    }

    fun ask(title: String, text: String, yes: String, danger: Boolean = false, run: () -> Unit) {
        question = Question(title, text, yes, danger, run)
    }

    fun toast(text: String, icon: ImageVector? = null, color: Color? = null) {
        note = Note(text, icon, color)
    }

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
    var lastSheet by remember { mutableStateOf<(@Composable ColumnScope.() -> Unit)?>(null) }
    var lastQuestion by remember { mutableStateOf<Overlay.Question?>(null) }
    var lastNote by remember { mutableStateOf<Overlay.Note?>(null) }
    o.sheet?.let { lastSheet = it }
    o.question?.let { lastQuestion = it }
    o.note?.let { lastNote = it }

    AnimatedVisibility(o.open, enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (c.dark) 0.5f else 0.28f)).clickable(remember { MutableInteractionSource() }, null) { o.back() })
    }
    AnimatedVisibility(
        o.sheet != null, Modifier.align(if (wide) Alignment.Center else Alignment.BottomCenter),
        enter = if (wide) fadeIn(tween(160)) + scaleIn(tween(200), 0.96f) else slideInVertically(spring(0.9f, 380f)) { it },
        exit = if (wide) fadeOut(tween(140)) + scaleOut(tween(140), 0.97f) else slideOutVertically(tween(240)) { it },
    ) {
        var drag by remember { mutableFloatStateOf(0f) }
        val shape = if (wide) RoundedCornerShape(26.dp) else RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp)
        Column(
            Modifier.offset { IntOffset(0, drag.roundToInt()) }.widthIn(max = if (wide) 520.dp else 640.dp).fillMaxWidth()
                .shadow(30.dp, shape).clip(shape).background(c.sheet)
                .clickable(remember { MutableInteractionSource() }, null) {},
        ) {
            Box(
                Modifier.fillMaxWidth().then(
                    if (wide) Modifier else Modifier.draggable(
                        rememberDraggableState { drag = (drag + it).coerceAtLeast(0f) }, Orientation.Vertical,
                        onDragStopped = { v -> if (drag > 220 || v > 900) o.closeSheet() else drag = 0f },
                    ),
                ),
            ) {
                if (!wide) Box(Modifier.padding(top = 8.dp).align(Alignment.TopCenter).size(36.dp, 5.dp).background(c.tertiary, CircleShape))
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 20.dp, bottom = 10.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Label(o.sheetTitle, Look.type.title3, Modifier.weight(1f))
                    Box(Modifier.tap(about = "Закрыть") { o.closeSheet() }.size(30.dp).background(c.fill, CircleShape), Alignment.Center) { Icon(Icons.Close, 14.dp, c.secondary) }
                }
            }
            Column(
                Modifier.heightIn(max = height * 0.82f).verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 20.dp),
                Arrangement.spacedBy(16.dp),
            ) { lastSheet?.invoke(this) }
        }
    }
    AnimatedVisibility(
        o.question != null, Modifier.align(Alignment.Center), enter = fadeIn(tween(140)) + scaleIn(tween(200), 1.08f), exit = fadeOut(tween(140)),
    ) {
        val q = lastQuestion ?: return@AnimatedVisibility
        val shape = RoundedCornerShape(30.dp)
        Column(
            Modifier.padding(32.dp).widthIn(max = 330.dp).shadow(30.dp, shape).background(if (c.dark) Color(0xFF2C2C2E) else Color.White, shape)
                .clickable(remember { MutableInteractionSource() }, null) {}.padding(20.dp),
            Arrangement.spacedBy(8.dp),
        ) {
            Label(q.title, Look.type.headline)
            Label(q.text, Look.type.subhead, color = c.secondary)
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(10.dp)) {
                Btn("Отмена", { o.closeQuestion() }, Modifier.weight(1f), Fill.GRAY)
                Btn(q.yes, { o.closeQuestion(); q.run() }, Modifier.weight(1f), color = if (q.danger) c.red else c.accent)
            }
        }
    }
    AnimatedVisibility(
        o.note != null, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 12.dp + LocalTopInset.current),
        enter = slideInVertically(spring(0.8f, 400f)) { -it * 2 } + fadeIn(), exit = slideOutVertically(tween(250)) { -it * 2 } + fadeOut(),
    ) {
        val n = lastNote ?: return@AnimatedVisibility
        Row(Modifier.padding(horizontal = 16.dp).widthIn(max = 460.dp).glass(CircleShape).padding(horizontal = 18.dp, vertical = 12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            if (n.icon != null) Icon(n.icon, 20.dp, n.color ?: c.accent)
            Label(n.text, Look.type.subhead.copy(fontWeight = FontWeight.Medium), align = TextAlign.Start)
        }
    }
    LaunchedEffect(o.note) {
        if (o.note != null) {
            delay(3_200)
            o.note = null
        }
    }
}
