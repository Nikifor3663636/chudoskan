package app.ruststeps

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Таймер фокуса: 15, 25 или 45 минут без отвлечений. */
class Focus(private val scope: CoroutineScope, private val nanos: () -> Long = System::nanoTime, private val done: (minutes: Int) -> Unit) {
    data class State(val minutes: Int, val leftMs: Long, val paused: Boolean) {
        val passed get() = 1f - leftMs / (minutes * 60_000f)
    }

    private val flow = MutableStateFlow<State?>(null)
    val state: StateFlow<State?> = flow.asStateFlow()
    private var job: Job? = null

    fun start(minutes: Int) = go(State(minutes, minutes * 60_000L, false))

    fun togglePause() {
        val s = flow.value ?: return
        if (s.paused) go(s.copy(paused = false)) else {
            job?.cancel()
            flow.value = s.copy(paused = true)
        }
    }

    fun stop() {
        job?.cancel()
        flow.value = null
    }

    private fun go(from: State) {
        job?.cancel()
        flow.value = from
        // Считаем от часов, а не от числа тиков: телефон мог заснуть.
        val end = nanos() + from.leftMs * 1_000_000
        job = scope.launch {
            while (true) {
                val left = (end - nanos()) / 1_000_000
                if (left <= 0) break
                flow.value = from.copy(leftMs = left)
                delay(left.coerceAtMost(250))
            }
            flow.value = null
            done(from.minutes)
        }
    }
}
