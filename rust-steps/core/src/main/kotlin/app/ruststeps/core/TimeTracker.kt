package app.ruststeps.core

import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Счётчик времени занятий.
 *
 * Время идёт, только когда открыт учебный экран, окно видно и человек что-то делал за последние
 * [IDLE_MS]. Поэтому забытый на столе телефон не накрутит часы.
 */
class TimeTracker(
    private val store: Store,
    private val today: () -> LocalDate = LocalDate::now,
    private val nanos: () -> Long = System::nanoTime,
) {
    enum class Kind { READ, PRACTICE }

    /** Что сейчас на экране; `null` — экран не учебный. */
    @Volatile var kind: Kind? = null

    @Volatile var visible = false
        set(value) {
            field = value
            if (value) touch() else flush()
        }

    private val pausedFlow = MutableStateFlow(false)
    private val runningFlow = MutableStateFlow(false)
    private val pendingFlow = MutableStateFlow(Spent())

    /** Пауза, которую человек поставил сам. */
    val paused: StateFlow<Boolean> = pausedFlow.asStateFlow()
    val running: StateFlow<Boolean> = runningFlow.asStateFlow()

    /** Ещё не записанные в [store] секунды: чтобы цифры на экране шли каждую секунду. */
    val pending: StateFlow<Spent> = pendingFlow.asStateFlow()

    /** Сколько секунд посчитано за всё время работы: чтобы не считать дважды время в RustRover. */
    @Volatile var counted = 0L
        private set

    private var lastTouch = nanos()
    private var lastTick = nanos()
    private var restMs = 0L

    fun touch() {
        lastTouch = nanos()
    }

    fun togglePause() {
        pausedFlow.value = !pausedFlow.value
        touch()
        if (pausedFlow.value) flush()
    }

    /** Вызывать примерно раз в секунду. */
    @Synchronized
    fun tick() {
        val now = nanos()
        // Больше двух секунд между тиками — устройство спало, это не занятия.
        val passed = ((now - lastTick) / 1_000_000).coerceIn(0, 2_000)
        lastTick = now
        val k = kind
        val on = visible && !pausedFlow.value && k != null && (now - lastTouch) / 1_000_000 < IDLE_MS
        runningFlow.value = on
        if (!on) return
        restMs += passed
        val s = (restMs / 1000).toInt()
        if (s == 0) return
        restMs -= s * 1000L
        counted += s
        pendingFlow.value += if (k == Kind.READ) Spent(read = s) else Spent(practice = s)
        if (pendingFlow.value.total >= FLUSH_SECONDS) flush()
    }

    @Synchronized
    fun flush() {
        val p = pendingFlow.value
        if (p.total == 0) return
        store.addTime(today().toString(), p)
        pendingFlow.value = Spent()
    }

    fun addIde(seconds: Int) {
        if (seconds > 0) store.addTime(today().toString(), Spent(ide = seconds))
    }

    companion object {
        const val IDLE_MS = 180_000L
        const val FLUSH_SECONDS = 10
    }
}
