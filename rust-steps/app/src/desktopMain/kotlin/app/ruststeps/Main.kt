package app.ruststeps

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import app.ruststeps.core.TimeTracker
import app.ruststeps.desktop.isMac
import app.ruststeps.desktop.isWindows
import app.ruststeps.res.Res
import app.ruststeps.res.icon
import app.ruststeps.res.tray
import app.ruststeps.ui.Root
import app.ruststeps.ui.Route
import app.ruststeps.ui.Tab
import app.ruststeps.ui.kit.Icons
import java.awt.Dimension
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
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
                    app.overlay.toast("«${task.title}» решено в RustRover", Icons.CheckCircle)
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
            Item("Продолжить чтение") { shown = true; app.nav.select(Tab.BOOK) }
            Separator()
            Item("Выйти") { quit() }
        }
        val window = rememberWindowState(size = DpSize(1240.dp, 820.dp), position = WindowPosition.PlatformDefault)
        Window(
            onCloseRequest = { if (prefs.background && isTraySupported) { shown = false; app.save() } else quit() },
            window, shown, "Rust по шагам", painterResource(Res.drawable.icon), onPreviewKeyEvent = { keys(app, it) },
        ) {
            LaunchedEffect(Unit) { this@Window.window.minimumSize = Dimension(420, 560) }
            LaunchedEffect(shown) { if (shown) this@Window.window.toFront() }
            val focused = LocalWindowInfo.current.isWindowFocused
            LaunchedEffect(focused, shown) { app.tracker.visible = focused && shown }
            Box(
                Modifier.fillMaxSize().onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) {
                    if (it.button == PointerButton.Back && !app.overlay.back()) app.nav.back()
                },
            ) { Root(app) }
        }
    }
}

/** Esc — назад, Ctrl+1…5 — разделы. */
private fun keys(app: App, e: KeyEvent): Boolean {
    if (e.type != KeyEventType.KeyDown) return false
    if (e.key == Key.Escape) {
        if (app.overlay.back()) return true
        // В книге рядом с оглавлением последняя страница остаётся открытой.
        return app.nav.stack.size > (if (app.nav.tab == Tab.BOOK && app.nav.top?.route is Route.Read) 1 else 0) && app.nav.back()
    }
    if (!e.isCtrlPressed && !e.isMetaPressed) return false
    val n = listOf(Key.One, Key.Two, Key.Three, Key.Four, Key.Five).indexOf(e.key)
    if (n < 0) return false
    app.nav.select(Tab.entries[n])
    return true
}
