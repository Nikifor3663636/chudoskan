package app.ruststeps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.ruststeps.core.CodeRunner
import app.ruststeps.core.Link
import app.ruststeps.core.Pairing
import app.ruststeps.core.Playground
import app.ruststeps.core.Secret
import app.ruststeps.core.SyncClient
import app.ruststeps.core.Task
import app.ruststeps.core.Wire
import app.ruststeps.ui.kit.Badge
import app.ruststeps.ui.kit.Btn
import app.ruststeps.ui.kit.Card
import app.ruststeps.ui.kit.Cell
import app.ruststeps.ui.kit.Field
import app.ruststeps.ui.kit.Fill
import app.ruststeps.ui.kit.Group
import app.ruststeps.ui.kit.Icon
import app.ruststeps.ui.kit.Icons
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.LocalOverlay
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.Notice
import app.ruststeps.ui.kit.Spinner
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Телефон: код проверяет привязанный ПК, а без него — Rust Playground. */
abstract class Phone(val sync: SyncClient) : Device {
    override val desktop = false
    override val link: StateFlow<Link> get() = sync.link

    /** Сканер QR-кода; `null` — отменили, исключение — сканера нет или, если это [ScannerLoading], пока нет. */
    abstract suspend fun scan(): String?

    class ScannerLoading : Exception()

    protected open fun playground(): CodeRunner = Playground()

    override fun runners(): List<CodeRunner> {
        val pc = link.value.takeIf { it.online }?.desktop?.let { it.remoteRun && it.rustc != null } == true
        return listOfNotNull(sync.runner.takeIf { pc }, playground())
    }

    @Composable
    override fun rustRoverReady(): Boolean = link.collectAsState().value.let { it.online && it.desktop?.rustRover == true }

    override suspend fun openInRustRover(task: Task) = sync.openInRustRover(task.id)

    @Composable
    override fun ConnectionCard(app: App) {
        val link by link.collectAsState()
        val c = Look.colors
        Card(onClick = { if (link.phase == Link.Phase.NONE) app.overlay.sheet("Подключить ПК") { PairSheet(app) } else if (!link.online) sync.retryNow() }) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                Icon(Icons.Desktop, 24.dp, tone(link).solid)
                Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                    Label(title(link, app.settings.value.desktopName), Look.type.strong, maxLines = 1)
                    Label(about(link), Look.type.small, color = c.secondary)
                }
                if (link.phase == Link.Phase.CONNECTING) Spinner(20.dp) else if (link.online) Badge("на связи", c.green) else Icon(Icons.Next, 14.dp, c.tertiary)
            }
        }
    }

    @Composable
    private fun tone(link: Link) = Look.colors.let { c -> when (link.phase) { Link.Phase.ONLINE -> c.green; Link.Phase.OFFLINE -> c.orange; else -> c.gray } }

    private fun title(link: Link, name: String?) = when (link.phase) {
        Link.Phase.NONE -> "Подключить ПК"
        else -> link.desktop?.name ?: name ?: "Компьютер"
    }

    private fun about(link: Link) = when (link.phase) {
        Link.Phase.NONE -> "Общий прогресс и задания в RustRover"
        Link.Phase.CONNECTING -> "Поиск компьютера в сети…"
        Link.Phase.ONLINE -> link.desktop?.let { d ->
            if (d.rustc != null && d.remoteRun) "Код с телефона проверяет компьютер" else "Прогресс общий, код проверяет Rust Playground"
        }.orEmpty()
        Link.Phase.OFFLINE -> link.message ?: "Не на связи. Прогресс передастся позже"
    }

    override fun connectionSettings(app: App, list: LazyListScope) {
        list.item("link") {
            val link by link.collectAsState()
            val settings by app.settings.state.collectAsState()
            val c = Look.colors
            Group("Компьютер", footer = if (link.phase == Link.Phase.NONE) "Установите «Rust по шагам» на ПК и откройте там «Настройки»: телефон подключится по QR-коду через домашний Wi-Fi." else "Телефон и ПК должны быть в одной сети. Всё, что они передают друг другу, зашифровано.") {
                if (link.phase == Link.Phase.NONE) {
                    Cell("Сканировать QR-код", icon = Icons.Qr, chevron = true) { scanAndPair(app) }
                    Cell("Ввести код вручную", icon = Icons.Keyboard, chevron = true, line = false) { app.overlay.sheet("Подключить ПК") { PairSheet(app) } }
                } else {
                    Cell(title(link, settings.desktopName), subtitle = about(link), icon = Icons.Desktop, trailing = { if (link.phase == Link.Phase.CONNECTING) Spinner(20.dp) else if (link.online) Badge("на связи", c.green) })
                    link.desktop?.takeIf { link.online }?.let { d ->
                        Cell("Компилятор", value = d.rustc?.substringBefore(" (") ?: "не найден", icon = Icons.Practice)
                        Cell("RustRover", value = if (d.rustRover) "готов" else "не найден", icon = Icons.Code)
                    }
                    if (!link.online) Cell("Подключиться снова", icon = Icons.Sync) { sync.retryNow() }
                    Cell("Отвязать компьютер", color = c.red.ink, icon = Icons.Unlink, line = false) {
                        app.overlay.ask("Отвязать компьютер?", "Прогресс останется на обоих устройствах, но перестанет передаваться между ними.", "Отвязать", true) { sync.unpair() }
                    }
                }
            }
        }
    }

    fun scanAndPair(app: App) = app.scope.launch {
        val text = runCatching { scan() }.getOrElse { e ->
            val why = if (e is ScannerLoading) "Google Play ещё загружает сканер. Попробуйте через минуту или введите код с экрана ПК." else "Сканер на этом телефоне недоступен. Введите код с экрана ПК."
            app.overlay.sheet("Подключить ПК") { PairSheet(app, why) }
            return@launch
        } ?: return@launch
        parse(app, text)?.let { pair(app, it) }
    }

    /** Ссылка из QR-кода, считанного обычной камерой. Открыть её может и веб-страница, поэтому переспрашиваем. */
    fun openLink(app: App, uri: String) {
        val p = parse(app, uri) ?: return
        app.overlay.ask("Подключить «${p.name}»?", "Телефон и этот компьютер обменяются прогрессом, заметками и решениями. Соглашайтесь, только если сами считали код с экрана своего ПК.", "Подключить") {
            app.scope.launch { pair(app, p) }
        }
    }

    private fun parse(app: App, uri: String) = Pairing.parse(uri).also { if (it == null) app.overlay.toast("Это не код «Rust по шагам»") }

    private suspend fun pair(app: App, p: Pairing) {
        app.overlay.toast("Подключение к «${p.name}»…")
        val error = sync.pair(p)
        app.overlay.closeSheet()
        app.overlay.toast(error ?: PAIRED)
    }

    /** Ручной ввод: код с экрана ПК, а адрес — только если компьютер не нашёлся сам. */
    @Composable
    private fun PairSheet(app: App, message: String? = null) {
        val c = Look.colors
        val t = Look.type
        val overlay = LocalOverlay.current
        val scope = rememberCoroutineScope()
        var code by remember { mutableStateOf("") }
        var address by remember { mutableStateOf("") }
        var error by remember { mutableStateOf(message) }
        var busy by remember { mutableStateOf(false) }
        LaunchedEffect(code) { if (code.isNotEmpty()) error = null }
        Label("На ПК откройте «Rust по шагам» → «Настройки». Там есть QR-код и такой же код буквами.", t.small, color = c.secondary)
        Btn("Сканировать QR-код", { overlay.closeSheet(); scanAndPair(app) }, Modifier.fillMaxWidth(), Fill.OUTLINE, Icons.Qr)
        Field(
            code, { code = it.uppercase().take(24) }, "Код: XXXX-XXXX-XXXX-XXXX", Modifier.fillMaxWidth(), style = t.text.copy(fontFamily = t.mono),
            options = KeyboardOptions(KeyboardCapitalization.Characters, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
        )
        Field(address, { address = it.trim() }, "Адрес ПК, если не находится сам", Modifier.fillMaxWidth(), options = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done))
        error?.let { Notice(c.orange, Icons.Info, null) { Label(it, t.small) } }
        Btn(if (busy) "Подключение…" else "Подключить", {
            busy = true
            scope.launch {
                val host = address.substringBefore(':')
                val port = address.substringAfter(':', "").toIntOrNull()?.takeIf { it in 1..65535 } ?: Wire.PORT
                error = sync.pair(Pairing(code, listOfNotNull(host.ifEmpty { null }), port, ""))
                busy = false
                if (error == null) {
                    overlay.closeSheet()
                    overlay.toast(PAIRED)
                }
            }
        }, Modifier.fillMaxWidth(), enabled = Secret.isComplete(code), busy = busy)
    }
}

private const val PAIRED = "Готово: прогресс теперь общий"
