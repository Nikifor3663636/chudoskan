package app.ruststeps

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import app.ruststeps.desktop.isMac
import app.ruststeps.desktop.isWindows
import app.ruststeps.ui.kit.BAR
import app.ruststeps.ui.kit.LocalDragArea
import app.ruststeps.ui.kit.LocalScrollbar
import app.ruststeps.ui.kit.LocalWindowButtons
import app.ruststeps.ui.kit.Look
import com.jetbrains.JBR
import com.jetbrains.WindowDecorations.CustomTitleBar
import java.awt.Frame
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent

/**
 * Окно без системного заголовка: три круглые кнопки стоят прямо в шапке, за неё же окно перетаскивают. Это умеет JetBrains Runtime,
 * с которым собраны установщики; тень, прилипание к краям и двойной щелчок остаются системными.
 * На другой Java и в Linux рамка обычная.
 */
private fun customBar(window: Frame): CustomTitleBar? = runCatching {
    if (!isMac && !isWindows || !JBR.isWindowDecorationsSupported()) return null
    val service = JBR.getWindowDecorations()
    service.createCustomTitleBar().also {
        it.height = BAR.value
        // На Mac кнопки рисует система, на Windows — мы: её кнопки стоят справа и выглядят иначе.
        if (isWindows) it.putProperty("controls.visible", false)
        service.setCustomTitleBar(window, it)
    }
}.onFailure { System.err.println("Своя рамка окна недоступна: $it") }.getOrNull()

/**
 * Windows решает, тащить окно или отдать нажатие кнопке, ещё до нажатия — по последнему движению мыши.
 * Поэтому на каждое движение отвечаем, свободное ли место шапки под ней.
 */
internal class Drag(private val bar: CustomTitleBar) : MouseAdapter() {
    private var free = false
    private var button = true

    /** Свободное место шапки: мышь доходит сюда, только если над ним нет ничего нажимаемого. */
    val area = Modifier.pointerInput(bar) {
        awaitPointerEventScope { while (true) if (awaitPointerEvent().type != PointerEventType.Exit) free = true }
    }

    /** Всё окно: то же событие приходит сюда после [area]. */
    val window = Modifier.pointerInput(bar) {
        awaitPointerEventScope {
            while (true) {
                if (awaitPointerEvent().type != PointerEventType.Exit) {
                    button = !free
                    bar.forceHitTest(button)
                }
                free = false
            }
        }
    }

    /** Щелчок до Compose не доходит, но среда и после него спрашивает заново: без ответа не сработает двойной щелчок по шапке. */
    override fun mouseClicked(e: MouseEvent?) = bar.forceHitTest(button)
}

@Composable
fun WindowFrame(window: Frame, state: WindowState, onClose: () -> Unit, content: @Composable () -> Unit) =
    WindowFrame(remember(window) { customBar(window)?.let(::Drag)?.also(window::addMouseListener) }, state, onClose, content)

@Composable
internal fun WindowFrame(drag: Drag?, state: WindowState, onClose: () -> Unit, content: @Composable () -> Unit) {
    val buttons: (@Composable () -> Unit)? = when {
        drag == null -> null
        isMac -> ({})
        else -> ({ WindowButtons(state, onClose) })
    }
    CompositionLocalProvider(LocalWindowButtons provides buttons, LocalDragArea provides (drag?.area ?: Modifier), LocalScrollbar provides { Scrollbar(it) }) {
        Box(Modifier.fillMaxSize().then(drag?.window ?: Modifier)) { content() }
    }
}

/** Красная, жёлтая и зелёная кнопки. Значки видны под мышью, у неактивного окна кнопки серые. */
@Composable
private fun WindowButtons(state: WindowState, onClose: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val active = LocalWindowInfo.current.isWindowFocused || hovered
    Row(Modifier.hoverable(source)) {
        WindowButton(Color(0xFFFF5F57), Color(0xFF7D0A05), "Закрыть окно", active, hovered, onClose) { c, line ->
            val r = 2.6.dp.toPx()
            drawLine(c, center + Offset(-r, -r), center + Offset(r, r), line.width, line.cap)
            drawLine(c, center + Offset(-r, r), center + Offset(r, -r), line.width, line.cap)
        }
        WindowButton(Color(0xFFFEBC2E), Color(0xFF90591D), "Свернуть", active, hovered, { state.isMinimized = true }) { c, line ->
            val r = 3.4.dp.toPx()
            drawLine(c, center - Offset(r, 0f), center + Offset(r, 0f), line.width, line.cap)
        }
        val full = state.placement == WindowPlacement.Maximized
        WindowButton(Color(0xFF28C840), Color(0xFF0B6A1C), if (full) "Вернуть размер" else "Развернуть", active, hovered, { state.placement = if (full) WindowPlacement.Floating else WindowPlacement.Maximized }) { c, _ ->
            // Два треугольника: наружу — развернуть, внутрь — вернуть.
            val a = 3.1.dp.toPx()
            val b = 1.2.dp.toPx()
            for (k in listOf(1f, -1f)) drawPath(Path().apply {
                if (full) { moveTo(center.x + k * 0.5f, center.y + k * 0.5f); lineTo(center.x + k * (a + b), center.y + k * 0.5f); lineTo(center.x + k * 0.5f, center.y + k * (a + b)) }
                else { moveTo(center.x + k * a, center.y + k * a); lineTo(center.x + k * a, center.y - k * b); lineTo(center.x - k * b, center.y + k * a) }
                close()
            }, c)
        }
    }
}

@Composable
private fun WindowButton(color: Color, mark: Color, about: String, active: Boolean, hovered: Boolean, onClick: () -> Unit, draw: DrawScope.(Color, Stroke) -> Unit) {
    val dark = Look.colors.dark
    Canvas(Modifier.clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = onClick).semantics { contentDescription = about }.size(20.dp)) {
        val r = 6.dp.toPx()
        drawCircle(if (active) color else if (dark) Color(0xFF4A4A4D) else Color(0xFFD1D1D6), r)
        drawCircle(Color.Black.copy(alpha = 0.12f), r - 0.25.dp.toPx(), style = Stroke(0.5.dp.toPx()))
        if (hovered) draw(mark, Stroke(1.2.dp.toPx(), cap = StrokeCap.Round))
    }
}

/** Тонкая полоса прокрутки: темнеет под мышью. */
@Composable
fun BoxScope.Scrollbar(state: LazyListState) {
    val c = Look.colors
    VerticalScrollbar(
        rememberScrollbarAdapter(state), Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(horizontal = 3.dp, vertical = 4.dp),
        style = ScrollbarStyle(44.dp, 8.dp, CircleShape, 200, c.label.copy(alpha = 0.16f), c.label.copy(alpha = 0.4f)),
    )
}
