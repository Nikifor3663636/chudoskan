package app.ruststeps

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.ruststeps.core.CodeRunner
import app.ruststeps.core.DesktopInfo
import app.ruststeps.core.Link
import app.ruststeps.core.Pairing
import app.ruststeps.core.Playground
import app.ruststeps.core.RunResult
import app.ruststeps.core.Secret
import app.ruststeps.core.Stats
import app.ruststeps.core.Task
import app.ruststeps.core.Wire
import app.ruststeps.desktop.LocalRunner
import app.ruststeps.desktop.RustRover
import app.ruststeps.desktop.SyncServer
import app.ruststeps.desktop.Workspace
import app.ruststeps.desktop.isWindows
import app.ruststeps.ui.Tab
import app.ruststeps.ui.kit.Btn
import app.ruststeps.ui.kit.Cell
import app.ruststeps.ui.kit.Fill
import app.ruststeps.ui.kit.Gap
import app.ruststeps.ui.kit.Group
import app.ruststeps.ui.kit.Icon
import app.ruststeps.ui.kit.Icons
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.Switch
import app.ruststeps.ui.kit.Tag
import app.ruststeps.ui.kit.cardShape
import app.ruststeps.ui.kit.rowTap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.awt.Desktop
import java.awt.EventQueue
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.net.URI
import javax.swing.JFileChooser
import javax.swing.UIManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Имя, под которым телефон увидит этот ПК. */
fun computerName(): String = System.getenv("COMPUTERNAME") ?: System.getenv("HOSTNAME")
    ?: runCatching { java.net.InetAddress.getLocalHost().hostName }.getOrNull()?.removeSuffix(".local") ?: "Компьютер"

/** ПК: проверяет код своим rustc, ведёт проект RustRover и принимает телефоны. */
class Computer(private val scope: CoroutineScope) : Device {
    override val desktop = true
    override val link: StateFlow<Link> = MutableStateFlow(Link(Link.Phase.NONE))

    private lateinit var app: App
    lateinit var server: SyncServer
        private set
    val workspace = MutableStateFlow<Workspace?>(null)
    val rustRover = MutableStateFlow<RustRover?>(null)
    val rustc = MutableStateFlow<LocalRunner?>(null)
    val ready = MutableStateFlow(false)
    private var watching: Job? = null

    /** Задания, решённые прямо в RustRover. */
    val solved = MutableSharedFlow<Task>(extraBufferCapacity = 8)

    /** Вызвать до первого показа экранов. */
    fun start(app: App) {
        this.app = app
        if (app.settings.value.code == null) app.settings.update { it.copy(code = Secret.newCode()) }
        server = SyncServer(app.store, ::info, { program, test -> app.run(program, test) }, ::openById)
        scope.launch {
            look()
            server.setCode(app.settings.value.code!!)
            server.start()
            watch()
        }
    }

    fun stop() = server.stop()

    /** Ищет rustc и RustRover: их могли поставить, пока приложение открыто. */
    fun look() {
        rustc.value = LocalRunner.find()
        rustRover.value = RustRover.find(app.settings.value.rustRover)
        ready.value = true
    }

    /** Папка проекта: выбранная или `~/rust-steps`; чужой проект с таким именем не трогаем. */
    private fun folder(): File = app.settings.value.workspace?.let(::File) ?: generateSequence(1) { it + 1 }
        .map { n -> File(System.getProperty("user.home"), if (n == 1) "rust-steps" else "rust-steps-$n") }.first(Workspace::fits)

    private fun watch() {
        watching?.cancel()
        val dir = folder()
        app.settings.update { it.copy(workspace = dir.path) }
        val w = Workspace(dir, app.toc, app.practice, app.store, { rustc.value ?: Playground() }, app.tracker, scope)
        workspace.value = w
        watching = scope.launch {
            launch { w.solved.collect(solved::emit) }
            w.start().join()
        }
    }

    private fun info(): DesktopInfo {
        val s = app.settings.value
        return DesktopInfo(s.name, rustc.value?.version, rustRover.value != null, s.remoteRun)
    }

    private suspend fun openById(id: String): String? {
        val task = app.practice.task(id) ?: return "На ПК другая версия приложения: такого задания нет."
        return openInRustRover(task)
    }

    override fun runners(): List<CodeRunner> = listOfNotNull(rustc.value, Playground())

    @Composable
    override fun rustRoverReady() = rustRover.collectAsState().value != null

    override suspend fun openInRustRover(task: Task): String? {
        val ide = rustRover.value ?: return "RustRover не найден. Укажите его в «Настройках» на ПК."
        val w = workspace.value ?: return "Проект ещё готовится, попробуйте через секунду."
        return withContext(Dispatchers.IO) { w.openIn(ide, task) }
    }

    @Composable
    override fun fileResult(task: Task): RunResult? = workspace.collectAsState().value?.results?.collectAsState()?.value?.get(task.id)

    override fun openUrl(url: String) {
        runCatching { Desktop.getDesktop().browse(URI(url)) }.onFailure { app.overlay.toast("Не удалось открыть браузер: $url", Icons.Warning) }
    }

    private fun openFolder(dir: File) {
        dir.mkdirs()
        runCatching { Desktop.getDesktop().open(dir) }.onFailure { app.overlay.toast(dir.path, Icons.Folder) }
    }

    @Composable
    override fun ConnectionCard(app: App) {
        val peers by server.peers.collectAsState()
        val ide by rustRover.collectAsState()
        val c = Look.colors
        val t = Look.type
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            @Composable
            fun tile(icon: ImageVector, color: Color, title: String, text: String, modifier: Modifier, onClick: () -> Unit) = Row(
                modifier.rowTap(shape = cardShape(), onClick = onClick).background(c.card).padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
            ) {
                Box(Modifier.size(38.dp).background(color.copy(alpha = 0.16f), RoundedCornerShape(12.dp)), Alignment.Center) { Icon(icon, 21.dp, color) }
                Column(Modifier.weight(1f)) {
                    Label(title, t.headline, maxLines = 1)
                    Label(text, t.footnote, color = c.secondary, maxLines = 2)
                }
                Icon(Icons.Forward, 13.dp, c.tertiary)
            }
            tile(
                Icons.Phone, if (peers.isEmpty()) c.blue else c.green, if (peers.isEmpty()) "Подключить телефон" else peers.values.joinToString { it.name },
                if (peers.isEmpty()) "Прогресс станет общим" else "Прогресс общий", Modifier.weight(1f),
            ) { app.nav.select(Tab.SETTINGS) }
            tile(
                Icons.Desktop, if (ide != null) c.ide else c.orange, "Задания в RustRover", if (ide != null) "Открыть проект с заданиями" else "RustRover не найден — укажите путь", Modifier.weight(1f),
            ) {
                val task = app.upNext()
                if (ide == null || task == null) app.nav.select(Tab.SETTINGS) else scope.launch { openInRustRover(task)?.let { app.overlay.toast(it, Icons.Warning) } }
            }
        }
    }

    /** Задание, с которого логично продолжить. */
    private fun App.upNext(): Task? = Stats.nextTask(store.value, practice) ?: practice.tasks.firstOrNull()

    override fun connectionSettings(app: App, list: LazyListScope) {
        list.item("phones") { Phones() }
        list.item("rust") { Rust() }
    }

    @Composable
    private fun Phones() {
        val c = Look.colors
        val t = Look.type
        val settings by app.settings.state.collectAsState()
        val peers by server.peers.collectAsState()
        val port by server.port.collectAsState()
        val hosts = remember(port) { Wire.localAddresses() }
        val code = settings.code.orEmpty()
        Group("Телефон", footer = "Телефон и ПК должны быть в одной сети. Данные зашифрованы этим кодом: без него подключиться нельзя." + if (isWindows) " Если Windows спросит про доступ к сети — разрешите." else "") {
            Row(Modifier.fillMaxWidth().padding(18.dp), Arrangement.spacedBy(20.dp), Alignment.CenterVertically) {
                if (port == 0) Box(Modifier.size(150.dp).background(c.fill, RoundedCornerShape(14.dp)), Alignment.Center) { Icon(Icons.Warning, 30.dp, c.orange) }
                else QrCode(remember(code, hosts, port, settings.name) { Pairing(code, hosts, port, settings.name).toUri() }, 150.dp)
                Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                    Label(if (port == 0) "Сеть занята" else "Сканируйте с телефона", t.headline)
                    Label(
                        if (port == 0) "Не вышло открыть порт ${Wire.PORT}: его занимает другая программа. Закройте её и перезапустите приложение."
                        else "«Rust по шагам» на Android → «Настройки» → «Сканировать QR-код». Или введите код вручную:",
                        t.footnote, color = c.secondary,
                    )
                    SelectionContainer { Label(code, t.headline.copy(fontFamily = t.mono, fontWeight = FontWeight.Bold), Modifier.padding(top = 4.dp)) }
                    if (port != 0) Label("Адрес: " + (hosts.joinToString { "$it:$port" }.ifEmpty { "нет сети" }), t.caption, color = c.secondary)
                }
            }
            peers.values.forEach { Cell(it.name, icon = Icons.Phone, iconColor = c.green, trailing = { Tag("подключён", c.green) }) }
            Cell("Проверять код с телефона", subtitle = "Программы с телефона запускаются на этом ПК", icon = Icons.Play, iconColor = c.accent, trailing = {
                Switch(settings.remoteRun, "Проверять код с телефона") { v -> app.settings.update { it.copy(remoteRun = v) } }
            })
            Cell("Работать в фоне", subtitle = "Закрытое окно прячется в трей, телефон остаётся на связи", icon = Icons.Moon, iconColor = Color(0xFF5E5CE6), trailing = {
                Switch(settings.background, "Работать в фоне") { v -> app.settings.update { it.copy(background = v) } }
            })
            Cell("Сменить код", icon = Icons.Sync, iconColor = Color(0xFF8E8E93), line = false) {
                app.overlay.ask("Сменить код связи?", "Все привязанные телефоны отключатся, их придётся подключить заново.", "Сменить", true) {
                    val fresh = Secret.newCode()
                    app.settings.update { it.copy(code = fresh) }
                    scope.launch { server.setCode(fresh) }
                }
            }
        }
    }

    @Composable
    private fun Rust() {
        val c = Look.colors
        val local by rustc.collectAsState()
        val ide by rustRover.collectAsState()
        val known by ready.collectAsState()
        val w by workspace.collectAsState()
        Group("Rust и RustRover", footer = "Задания лежат в проекте Cargo. Сохраните файл в RustRover — решение проверится само и отметится здесь и на телефоне.") {
            Cell(
                "Компилятор", icon = Icons.CodeFill, iconColor = c.accent, value = local?.version?.substringBefore(" (") ?: if (known) null else "ищу…",
                subtitle = if (known && local == null) "Rust не установлен: пока код проверяет Rust Playground. Нажмите, чтобы открыть rustup.rs" else null,
                onClick = if (known && local == null) ({ openUrl("https://rustup.rs") }) else null,
            )
            Cell("RustRover", subtitle = ide?.path ?: if (known) "Не найден. Нажмите, чтобы указать программу" else "ищу…", icon = Icons.Desktop, iconColor = c.ide, chevron = true) { pickIde() }
            Cell("Папка с заданиями", subtitle = w?.dir?.path ?: folder().path, icon = Icons.Folder, iconColor = c.blue, line = false, trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Btn("Открыть", { openFolder(folder()) }, kind = Fill.GRAY, small = true)
                    Btn("Сменить", ::pickFolder, kind = Fill.GRAY, small = true)
                }
            })
        }
        Gap(0.dp)
    }

    private fun pickIde() {
        val f = FileDialog(null as Frame?, "Где находится RustRover", FileDialog.LOAD).apply { isVisible = true }
        val path = f.file?.let { File(f.directory, it).path } ?: return
        val found = RustRover.find(path)
        if (found == null || found.path != path && !found.path.startsWith(path)) return app.overlay.toast("Это не похоже на RustRover.", Icons.Warning)
        app.settings.update { it.copy(rustRover = path) }
        rustRover.value = found
    }

    private fun pickFolder() = EventQueue.invokeLater {
        runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }
        val chooser = JFileChooser(folder().parentFile).apply {
            dialogTitle = "Папка для проекта с заданиями"
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        }
        if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return@invokeLater
        val dir = chooser.selectedFile
        // Чужую папку файлами не засыпаем: заводим внутри свою.
        val target = if (Workspace.fits(dir)) dir else File(dir, "rust-steps")
        if (!Workspace.fits(target)) return@invokeLater app.overlay.toast("Папка «${target.name}» уже занята другим проектом.", Icons.Warning)
        app.settings.update { it.copy(workspace = target.path) }
        watch()
    }
}

/** QR-код для привязки: тёмное на белом в любой теме, иначе камера его не прочтёт. */
@Composable
fun QrCode(text: String, size: Dp) {
    val m = remember(text) { QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0)) }
    Box(Modifier.size(size).clip(RoundedCornerShape(14.dp)).background(Color.White).padding(10.dp).semantics { contentDescription = "QR-код для подключения телефона" }) {
        Canvas(Modifier.size(size - 20.dp)) {
            val k = this.size.width / m.width
            // Соседние точки рисуем одной полосой: между квадратами не должно быть щелей.
            for (y in 0 until m.height) {
                var x = 0
                while (x < m.width) {
                    if (!m[x, y]) { x++; continue }
                    val from = x
                    while (x < m.width && m[x, y]) x++
                    drawRect(Color.Black, Offset(from * k, y * k), Size((x - from) * k + 0.3f, k + 0.3f))
                }
            }
        }
    }
}
