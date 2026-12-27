package app.ruststeps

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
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
import app.ruststeps.ui.kit.Btn
import app.ruststeps.ui.kit.Cell
import app.ruststeps.ui.kit.Field
import app.ruststeps.ui.kit.Fill
import app.ruststeps.ui.kit.Group
import app.ruststeps.ui.kit.Icon
import app.ruststeps.ui.kit.Icons
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.LocalOverlay
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.Spinner
import app.ruststeps.ui.kit.Tag
import app.ruststeps.ui.kit.cardShape
import app.ruststeps.ui.kit.rowTap
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Телефон: код проверяет привязанный ПК, а без него — Rust Playground. */
abstract class Phone(val sync: SyncClient) : Device {
    override val desktop = false
    override val link: StateFlow<Link> get() = sync.link

    /** Сканер QR-кода; `null` — отменили, исключение — сканера нет. */
    abstract suspend fun scan(): String?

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
        Row(
            Modifier.fillMaxWidth().rowTap(shape = cardShape()) { if (link.phase == Link.Phase.NONE) app.overlay.sheet("Подключить ПК") { PairSheet(app) } else if (!link.online) sync.retryNow() }
                .background(c.card).padding(16.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            LinkIcon(link)
            Column(Modifier.weight(1f)) {
                Label(title(link, app.settings.value.desktopName), Look.type.headline, maxLines = 1)
                Label(about(link), Look.type.footnote, color = c.secondary)
            }
            if (link.phase == Link.Phase.CONNECTING) Spinner() else if (link.online) Tag("на связи", c.green) else Icon(Icons.Forward, 14.dp, c.tertiary)
        }
    }

    private fun title(link: Link, name: String?) = when (link.phase) {
        Link.Phase.NONE -> "Подключить ПК"
        else -> link.desktop?.name ?: name ?: "Компьютер"
    }

    private fun about(link: Link) = when (link.phase) {
        Link.Phase.NONE -> "Прогресс станет общим, а задания можно будет решать в RustRover"
        Link.Phase.CONNECTING -> "Ищу компьютер в вашей сети…"
        Link.Phase.ONLINE -> link.desktop?.let { d ->
            if (d.rustc != null && d.remoteRun) "Код с телефона проверяет компьютер" else "Прогресс общий, код проверяет Rust Playground"
        }.orEmpty()
        Link.Phase.OFFLINE -> link.message ?: "Не на связи. Прогресс сохранится и передастся позже"
    }

    override fun connectionSettings(app: App, list: LazyListScope) {
        list.item("link") {
            val link by link.collectAsState()
            val settings by app.settings.state.collectAsState()
            val c = Look.colors
            Group("Компьютер", footer = if (link.phase == Link.Phase.NONE) "Установите «Rust по шагам» на ПК и откройте там «Настройки»: телефон подключится по QR-коду через домашний Wi-Fi." else "Телефон и ПК должны быть в одной сети. Всё, что они передают друг другу, зашифровано.") {
                if (link.phase == Link.Phase.NONE) {
                    Cell("Сканировать QR-код", icon = Icons.Qr, iconColor = c.blue, chevron = true) { scanAndPair(app) }
                    Cell("Ввести код вручную", icon = Icons.Keyboard, iconColor = Color(0xFF8E8E93), chevron = true, line = false) { app.overlay.sheet("Подключить ПК") { PairSheet(app) } }
                } else {
                    Cell(title(link, settings.desktopName), subtitle = about(link), leading = { LinkIcon(link) }, trailing = { if (link.phase == Link.Phase.CONNECTING) Spinner() })
                    link.desktop?.takeIf { link.online }?.let { d ->
                        Cell("Компилятор", value = d.rustc?.substringBefore(" (") ?: "не найден", icon = Icons.CodeFill, iconColor = c.accent)
                        Cell("RustRover", value = if (d.rustRover) "готов" else "не найден", icon = Icons.Desktop, iconColor = c.ide)
                    }
                    if (!link.online) Cell("Подключиться снова", icon = Icons.Sync, iconColor = c.blue) { sync.retryNow() }
                    Cell("Отвязать компьютер", color = c.red, icon = Icons.Unlink, iconColor = c.red, line = false) {
                        app.overlay.ask("Отвязать компьютер?", "Прогресс останется и на телефоне, и на ПК, но перестанет передаваться между ними.", "Отвязать", true) { sync.unpair() }
                    }
                }
            }
        }
    }

    fun scanAndPair(app: App) = app.scope.launch {
        val text = runCatching { scan() }.getOrElse {
            app.overlay.sheet("Подключить ПК") { PairSheet(app, "Сканер на этом телефоне недоступен. Введите код с экрана ПК.") }
            return@launch
        } ?: return@launch
        pair(app, text)
    }

    /** Ссылка из QR-кода: из сканера приложения или из обычной камеры. */
    fun pair(app: App, uri: String) = app.scope.launch {
        val p = Pairing.parse(uri)
        if (p == null) app.overlay.toast("Это не код «Rust по шагам».", Icons.Warning, Color(0xFFFF9F0A))
        else {
            app.overlay.toast("Подключаюсь к «${p.name.ifEmpty { "ПК" }}»…", Icons.Sync)
            val error = sync.pair(p)
            app.overlay.closeSheet()
            app.overlay.toast(error ?: "Готово: прогресс теперь общий", if (error == null) Icons.CheckCircle else Icons.Warning, if (error == null) Color(0xFF30D158) else Color(0xFFFF9F0A))
        }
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
        Label("На ПК откройте «Rust по шагам» → «Настройки». Там есть QR-код и такой же код буквами.", t.subhead, color = c.secondary)
        Btn("Сканировать QR-код", { overlay.closeSheet(); scanAndPair(app) }, Modifier.fillMaxWidth(), Fill.TINTED, Icons.Qr)
        Field(
            code, { code = it.uppercase().take(24) }, "Код: XXXX-XXXX-XXXX-XXXX", Modifier.fillMaxWidth(), Icons.Keyboard,
            style = t.body.copy(fontFamily = t.mono, fontWeight = FontWeight.Medium), shape = RoundedCornerShape(16.dp), back = c.card,
            options = KeyboardOptions(KeyboardCapitalization.Characters, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
        )
        Field(
            address, { address = it.trim() }, "Адрес ПК, если не находится сам", Modifier.fillMaxWidth(), Icons.Desktop, shape = RoundedCornerShape(16.dp), back = c.card,
            options = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
        )
        error?.let {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Warning, 17.dp, c.orange)
                Label(it, t.subhead, Modifier.weight(1f), c.orange)
            }
        }
        Btn(if (busy) "Подключаюсь…" else "Подключить", {
            busy = true
            scope.launch {
                val host = address.substringBefore(':')
                val port = address.substringAfter(':', "").toIntOrNull() ?: Wire.PORT
                error = sync.pair(Pairing(code, listOfNotNull(host.ifEmpty { null }), port, ""))
                busy = false
                if (error == null) {
                    overlay.closeSheet()
                    overlay.toast("Готово: прогресс теперь общий", Icons.CheckCircle, Color(0xFF30D158))
                }
            }
        }, Modifier.fillMaxWidth(), enabled = Secret.isComplete(code), busy = busy)
    }
}

@Composable
fun LinkIcon(link: Link) {
    val c = Look.colors
    val color = when (link.phase) {
        Link.Phase.ONLINE -> c.green
        Link.Phase.OFFLINE -> c.orange
        else -> c.blue
    }
    Box(Modifier.size(42.dp).background(color.copy(alpha = 0.16f), RoundedCornerShape(13.dp)), Alignment.Center) { Icon(Icons.Desktop, 23.dp, color) }
}
