package app.ruststeps

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import app.ruststeps.desktop.isMac
import app.ruststeps.desktop.isWindows
import app.ruststeps.ui.kit.LocalScrollbar
import app.ruststeps.ui.kit.LocalWindowButtons
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.tap
import com.jetbrains.JBR
import com.jetbrains.WindowDecorations.CustomTitleBar
import java.awt.Frame

/** Верхняя полоса, за которую окно можно тащить, — как у приложений macOS. */
private const val BAR = 48f

/**
 * Окно без системного заголовка: три круглые кнопки лежат прямо на боковой панели. Это умеет JetBrains Runtime,
 * с которым собраны установщики; тень, прилипание к краям и двойной щелчок остаются системными.
 * На другой Java и в Linux рамка обычная.
 */
private fun customBar(window: Frame): CustomTitleBar? = runCatching {
    if (!isMac && !isWindows || !JBR.isWindowDecorationsSupported()) return null
    val service = JBR.getWindowDecorations()
    service.createCustomTitleBar().also {
        it.height = BAR
        // На Mac кнопки рисует система, на Windows — мы: её кнопки стоят справа и выглядят иначе.
        if (isWindows) it.putProperty("controls.visible", false)
        service.setCustomTitleBar(window, it)
    }
}.onFailure { System.err.println("Своя рамка окна недоступна: $it") }.getOrNull()

@Composable
fun WindowFrame(window: Frame, state: WindowState, onClose: () -> Unit, content: @Composable () -> Unit) {
    val bar = remember(window) { customBar(window) }
    val buttons: (@Composable () -> Unit)? = when {
        bar == null -> null
        isMac -> ({})
        else -> ({ WindowButtons(state, onClose) })
    }
    CompositionLocalProvider(LocalWindowButtons provides buttons, LocalScrollbar provides { MacScrollbar(it) }) {
        Box(if (bar == null) Modifier.fillMaxSize() else Modifier.fillMaxSize().dragsWindow(bar)) { content() }
    }
}

/** Пустое место полосы двигает окно, а нажатия на кнопки достаются кнопкам. */
private fun Modifier.dragsWindow(bar: CustomTitleBar) = pointerInput(bar) {
    awaitPointerEventScope {
        var held = false
        while (true) {
            val e = awaitPointerEvent(PointerEventPass.Main)
            val ours = held || e.changes.any { it.isConsumed }
            if (e.type == PointerEventType.Press && ours) held = true
            if (e.type == PointerEventType.Release) held = false
            bar.forceHitTest(ours)
        }
    }
}

/** Красная, жёлтая и зелёная кнопки. Значки видны под мышью, у неактивного окна кнопки серые. */
@Composable
internal fun WindowButtons(state: WindowState, onClose: () -> Unit) {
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
    Canvas(Modifier.tap(about = about, onClick = onClick).size(20.dp)) {
        val r = 6.dp.toPx()
        drawCircle(if (active) color else if (dark) Color(0xFF4A4A4D) else Color(0xFFD1D1D6), r)
        drawCircle(Color.Black.copy(alpha = 0.12f), r - 0.25.dp.toPx(), style = Stroke(0.5.dp.toPx()))
        if (hovered) draw(mark, Stroke(1.2.dp.toPx(), cap = StrokeCap.Round))
    }
}

/** Полоса прокрутки macOS: тонкая, появляется при прокрутке и под мышью. */
@Composable
fun BoxScope.MacScrollbar(state: LazyListState) {
    val c = Look.colors
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val on = state.isScrollInProgress || hovered
    val alpha by animateFloatAsState(if (on) 1f else 0f, tween(if (on) 90 else 500, if (on) 0 else 700))
    VerticalScrollbar(
        rememberScrollbarAdapter(state), Modifier.align(Alignment.CenterEnd).fillMaxHeight().hoverable(source).padding(horizontal = 3.dp, vertical = 4.dp).alpha(alpha),
        style = ScrollbarStyle(44.dp, 8.dp, CircleShape, 200, c.label.copy(alpha = 0.28f), c.label.copy(alpha = 0.5f)), interactionSource = source,
    )
}
