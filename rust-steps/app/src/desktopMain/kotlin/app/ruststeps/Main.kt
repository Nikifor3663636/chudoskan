package app.ruststeps

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.isTraySupported
import androidx.compose.ui.window.rememberTrayState
import androidx.compose.ui.window.rememberWindowState
import app.ruststeps.core.Stats
import app.ruststeps.core.TimeTracker
import app.ruststeps.desktop.isMac
import app.ruststeps.desktop.isWindows
import app.ruststeps.res.Res
import app.ruststeps.res.icon
import app.ruststeps.res.tray
import app.ruststeps.ui.Root
import app.ruststeps.ui.Tab
import app.ruststeps.ui.openTopic
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.painterResource

/** Где лежат прогресс и настройки. */
private fun dataDir(): File {
    System.getenv("RUST_STEPS_DATA")?.let { return File(it) }
    val home = System.getProperty("user.home")
    return when {
        isWindows -> File(System.getenv("APPDATA") ?: "$home/AppData/Roaming", "RustSteps")
        isMac -> File(home, "Library/Application Support/RustSteps")
        else -> File(System.getenv("XDG_DATA_HOME") ?: "$home/.local/share", "rust-steps")
    }
}

/** Второй запуск не открывает вторую копию, а просит первую показать окно. */
private class Single(private val dir: File) {
    private val call = File(dir, "show")
    private val lock: FileLock? = runCatching { dir.mkdirs(); RandomAccessFile(File(dir, "lock"), "rw").channel.tryLock() }.getOrNull()
    val first get() = lock != null

    fun callFirst() = runCatching { call.createNewFile() }
    fun called() = call.exists() && call.delete()
}

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    System.setProperty("apple.awt.application.appearance", "system")
    System.setProperty("apple.awt.application.name", "Rust по шагам")
    val dir = dataDir()
    val single = Single(dir)
    if (!single.first) {
        single.callFirst()
        return
    }
    single.called()

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = App.settings(dir, computerName())
    val store = App.store(dir, settings)
    val computer = Computer(scope)
    val app = runBlocking { App(App.toc(), App.practice(), store, settings, TimeTracker(store), computer, scope) }
    app.start()
    computer.start(app)

    application(exitProcessOnExit = true) {
        var shown by remember { mutableStateOf(true) }
        val tray = rememberTrayState()
        val prefs by settings.state.collectAsState()
        fun quit() {
            computer.stop()
            app.save()
            exitApplication()
        }
        LaunchedEffect(Unit) {
            launch {
                computer.solved.collect { task ->
                    app.overlay.toast("«${task.title}» решено в RustRover")
                    tray.sendNotification(Notification("Задание решено", "«${task.title}» — все тесты прошли.", Notification.Type.Info))
                }
            }
            while (true) {
                if (single.called()) shown = true
                delay(500)
            }
        }
        if (isTraySupported) Tray(painterResource(Res.drawable.tray), tray, "Rust по шагам", onAction = { shown = true }) {
            Item("Открыть") { shown = true }
            Item("Продолжить обучение") { shown = true; app.openTopic(Stats.nextTopic(store.value, app.toc, app.practice)) }
            Separator()
            Item("Выйти") { quit() }
        }
        val state = rememberWindowState(size = remember { startSize() }, position = WindowPosition.Aligned(Alignment.Center))
        val close = { if (prefs.background && isTraySupported) { shown = false; app.save() } else quit() }
        Window(close, state, shown, "Rust по шагам", painterResource(Res.drawable.icon), onPreviewKeyEvent = { keys(app, it) }) {
            LaunchedEffect(Unit) { window.minimumSize = Dimension(420, 560) }
            LaunchedEffect(shown) { if (shown) window.toFront() }
            val focused = LocalWindowInfo.current.isWindowFocused
            LaunchedEffect(focused, shown) { app.tracker.visible = focused && shown }
            LaunchedEffect(focused) { if (focused) withContext(Dispatchers.IO) { computer.look() } }
            Box(
                Modifier.fillMaxSize().onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) {
                    if (it.button == PointerButton.Back && !app.overlay.back()) app.nav.back()
                },
            ) { WindowFrame(window, state, close) { Root(app) } }
        }
    }
}

/** Окно целиком помещается и на экране маленького ноутбука, под панелью задач ничего не прячется. */
private fun startSize(): DpSize {
    val free = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
    return DpSize(minOf(1240, free.width - 40).dp, minOf(820, free.height - 40).dp)
}

/** Esc — назад, Ctrl+1…5 — разделы. */
private fun keys(app: App, e: KeyEvent): Boolean {
    if (e.type != KeyEventType.KeyDown) return false
    if (e.key == Key.Escape) {
        return app.overlay.back() || app.nav.stack.isNotEmpty() && app.nav.back()
    }
    if (!e.isCtrlPressed && !e.isMetaPressed) return false
    val n = listOf(Key.One, Key.Two, Key.Three, Key.Four, Key.Five).indexOf(e.key)
    if (n < 0) return false
    app.nav.select(Tab.entries[n])
    return true
}
