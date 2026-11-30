package ua.chudo.shared.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Жест «Назад», як в iPhone: провести пальцем від лівого краю екрана вправо.
 * Лише веб на iPhone ([ua.chudo.shared.edgeSwipeBack]): «Назад» іде через історію браузера ([ua.chudo.shared.gestureBack]).
 * Дотики не перехоплює: кнопки й списки біля краю працюють як раніше.
 */
fun Modifier.edgeSwipeBack(onBack: () -> Unit): Modifier =
    if (!ua.chudo.shared.edgeSwipeBack) this else composed {
        val back by rememberUpdatedState(onBack)
        pointerInput(Unit) {
            val edge = 24.dp.toPx()
            val trigger = 72.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (down.position.x > edge) return@awaitEachGesture
                var dx = 0f
                var dy = 0f
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    dx = change.position.x - down.position.x
                    dy = change.position.y - down.position.y
                    if (!change.pressed) break
                }
                if (dx > trigger && abs(dy) < dx / 2) ua.chudo.shared.gestureBack(back)
            }
        }
    }
