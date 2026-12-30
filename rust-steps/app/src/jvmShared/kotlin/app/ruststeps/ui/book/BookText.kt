package app.ruststeps.ui.book

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import app.ruststeps.LocalApp
import app.ruststeps.core.Block
import app.ruststeps.core.Run
import app.ruststeps.core.RunResult
import app.ruststeps.ui.kit.Badge
import app.ruststeps.ui.kit.Icon
import app.ruststeps.ui.kit.IconBtn
import app.ruststeps.ui.kit.Icons
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.Line
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.Palette
import app.ruststeps.ui.kit.Spinner
import app.ruststeps.ui.kit.Type
import kotlinx.coroutines.launch

/** Как показывать текст книги: размер и что делать со ссылкой. */
@Immutable
class Reading(val scale: Float, val open: (href: String) -> Unit)

private val CodeCorner = RoundedCornerShape(6.dp)

private fun TextStyle.times(k: Float) = copy(fontSize = fontSize * k, lineHeight = lineHeight * k)

/** Код внутри строки. */
private fun code(c: Palette, t: Type, back: Boolean = true) = SpanStyle(c.inline, 0.92.em, fontFamily = t.mono, background = if (back) c.fill else Color.Unspecified, fontFeatureSettings = "calt 0")

@Composable
private fun List<Run>.styled(r: Reading): AnnotatedString {
    val c = Look.colors
    val t = Look.type
    return remember(this, r, c, t) {
        buildAnnotatedString {
            for (run in this@styled) {
                val style = (if (run.style and Run.CODE != 0) code(c, t) else SpanStyle()).merge(
                    SpanStyle(fontWeight = if (run.style and Run.BOLD != 0) FontWeight.Bold else null, fontStyle = if (run.style and Run.ITALIC != 0) FontStyle.Italic else null),
                )
                val href = run.href
                if (href == null) withStyle(style) { append(run.text) }
                else withLink(LinkAnnotation.Clickable(href, TextLinkStyles(SpanStyle(color = c.blue.ink))) { r.open(href) }) { withStyle(style.copy(color = c.blue.ink)) { append(run.text) } }
            }
        }
    }
}

/** Простой текст, где `в обратных кавычках` — код: так записаны вопросы и задания. На цветной плашке [back] не нужен. */
@Composable
fun inlineCode(text: String, back: Boolean = true): AnnotatedString {
    val c = Look.colors
    val t = Look.type
    return remember(text, back, c, t) {
        buildAnnotatedString { text.split('`').forEachIndexed { i, part -> if (i % 2 == 0) append(part) else withStyle(code(c, t, back)) { append(part) } } }
    }
}

/** Отступ над блоком. */
private fun above(b: Block): Dp = when (b.t) {
    "h" -> if (b.l <= 3) 32.dp else 24.dp
    "code", "img", "table", "note" -> 16.dp
    "cap" -> 8.dp
    "hr" -> 28.dp
    else -> 14.dp
}

@Composable
fun BlockView(b: Block, r: Reading, modifier: Modifier = Modifier, first: Boolean = false) {
    val c = Look.colors
    val t = Look.type
    val body = t.body.times(r.scale)
    Box(modifier.fillMaxWidth().padding(top = if (first) 0.dp else above(b))) {
        when (b.t) {
            "h" -> SelectionContainer {
                val style = when { b.l <= 2 -> t.heading.times(1.1f); b.l == 3 -> t.heading; else -> t.section }
                Label(b.r.styled(r), style.times(r.scale.coerceAtMost(1.3f)), Modifier.semantics { heading() })
            }
            "p" -> SelectionContainer { Label(b.r.styled(r), body) }
            "cap" -> Label(b.r.styled(r), t.small.times(r.scale), Modifier.fillMaxWidth(), c.secondary)
            "code" -> CodeCard(b, r.scale)
            "img" -> Picture(b)
            "list" -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                b.items.forEachIndexed { i, item ->
                    Row {
                        Label(b.start?.let { "${it + i}." } ?: "•", body, Modifier.widthIn(min = if (b.start != null) 28.dp else 20.dp).padding(end = 8.dp), c.secondary)
                        Column(Modifier.weight(1f)) { item.forEachIndexed { n, x -> BlockView(x, r, first = n == 0) } }
                    }
                }
            }
            "note" -> Row(Modifier.clip(CodeCorner).background(c.blue.tint).padding(16.dp), Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Info, 20.dp, c.blue.solid, Modifier.padding(top = 3.dp))
                Column(Modifier.weight(1f)) { b.b.forEachIndexed { n, x -> BlockView(x, r, first = n == 0) } }
            }
            "table" -> Table(b, r)
            "hr" -> Line()
        }
    }
}

@Composable
private fun Picture(b: Block) {
    val image = Library.image(b.src)
    // Рисунки книги чёрные на белом: в тёмной теме оставляем им белую подложку.
    Box(Modifier.fillMaxWidth().clip(CodeCorner).background(Color.White).padding(if (Look.colors.dark) 16.dp else 0.dp), Alignment.Center) {
        if (image == null) Box(Modifier.fillMaxWidth().aspectRatio(1.4f)) else {
            // Рисунки подготовлены в двойном размере.
            Image(image, b.alt, Modifier.widthIn(max = (image.width / 2.2f).dp).fillMaxWidth().aspectRatio(image.width.toFloat() / image.height))
        }
    }
}

private fun flag(f: String) = when (f) {
    "nocompile" -> "Не компилируется"
    "panics" -> "Паникует"
    "wrong" -> "Работает не так, как задумано"
    else -> f
}

@Composable
private fun CodeCard(b: Block, scale: Float) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var result by remember(b) { mutableStateOf<RunResult?>(null) }
    var busy by remember(b) { mutableStateOf(false) }
    CodeBox(b.text, b.lang, scale, b.file, b.flags.map(::flag), busy, if (b.run == 0) null else {
        {
            busy = true
            scope.launch {
                result = app.run(b.full ?: b.text, false)
                busy = false
            }
        }
    }) {
        AnimatedVisibility(result != null) { result?.let { Output(it, scale) { result = null } } }
    }
}

/** Блок кода с копированием и, если это программа, запуском. */
@Composable
fun CodeBox(
    text: String, lang: String, scale: Float = 1f, title: String? = null, flags: List<String> = emptyList(), busy: Boolean = false,
    onRun: (() -> Unit)? = null, modifier: Modifier = Modifier, below: @Composable () -> Unit = {},
) {
    val c = Look.colors
    val t = Look.type
    @Suppress("DEPRECATION") val clipboard = LocalClipboardManager.current
    var copied by remember(text) { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().clip(CodeCorner).background(c.code).border(1.dp, c.border, CodeCorner)) {
        Row(Modifier.fillMaxWidth().height(38.dp).padding(start = 12.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Label(title ?: when (lang) { "rust" -> "Rust"; "console", "cmd", "powershell" -> "Терминал"; "toml" -> "TOML"; "html" -> "HTML"; else -> "Текст" }, t.caption, Modifier.weight(1f), c.tertiary, 1)
            IconBtn(if (copied) Icons.Check else Icons.Copy, "Скопировать код", { clipboard.setText(AnnotatedString(text)); copied = true }, color = if (copied) c.green.solid else c.tertiary, size = 36.dp, glyph = 17.dp)
            if (onRun != null) if (busy) Box(Modifier.size(36.dp), Alignment.Center) { Spinner(16.dp) } else IconBtn(Icons.Play, "Запустить", onRun, color = c.blue.ink, size = 36.dp, glyph = 15.dp)
        }
        if (flags.isNotEmpty()) Row(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp), Arrangement.spacedBy(8.dp)) { flags.forEach { Badge(it, c.orange) } }
        SelectionContainer {
            Label(remember(text, lang, c) { highlight(text, lang, c) }, t.code.times(scale),
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 12.dp), c.syntax.plain)
        }
        below()
    }
}

/** Что напечатала программа — под её кодом. */
@Composable
private fun Output(r: RunResult, scale: Float, onClose: () -> Unit) {
    val c = Look.colors
    Column(Modifier.fillMaxWidth().background(c.card)) {
        Line()
        Row(Modifier.padding(start = 12.dp, end = 2.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Icon(if (r.ok) Icons.Check else Icons.Info, 14.dp, if (r.ok) c.green.solid else c.orange.solid)
            Label((if (r.ok) "Вывод" else if (r.kind == RunResult.Kind.COMPILE) "Не компилируется" else "Ошибка") + if (r.where.isEmpty()) "" else " · ${r.where}", Look.type.caption, Modifier.weight(1f), c.secondary)
            IconBtn(Icons.Close, "Скрыть вывод", onClose, size = 36.dp, glyph = 14.dp)
        }
        SelectionContainer {
            Label(remember(r, c) { console(r.output.ifBlank { "Программа ничего не напечатала." }, c) }, Look.type.code.times(scale * 0.93f),
                Modifier.horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 12.dp))
        }
    }
}

/** Таблица: ширина столбцов — по содержимому, широкая прокручивается вбок. */
@Composable
private fun Table(b: Block, r: Reading) {
    val c = Look.colors
    val columns = b.rows.maxOf { it.size }
    Box(Modifier.clip(CodeCorner).background(c.card).border(1.dp, c.border, CodeCorner).horizontalScroll(rememberScrollState())) {
        Layout({
            b.rows.forEachIndexed { y, row ->
                for (x in 0 until columns) Box(Modifier.background(if (y == 0) c.fill else Color.Transparent).border(0.5.dp, c.border).padding(horizontal = 12.dp, vertical = 9.dp)) {
                    Label(row.getOrNull(x).orEmpty().styled(r), (if (y == 0) Look.type.smallStrong else Look.type.small).times(r.scale))
                }
            }
        }) { cells, _ ->
            val limit = 300.dp.roundToPx()
            val widths = IntArray(columns) { x -> b.rows.indices.maxOf { y -> cells[y * columns + x].maxIntrinsicWidth(Constraints.Infinity) }.coerceIn(48.dp.roundToPx(), limit) }
            val heights = IntArray(b.rows.size) { y -> (0 until columns).maxOf { x -> cells[y * columns + x].minIntrinsicHeight(widths[x]) } }
            val placed = cells.mapIndexed { i, m -> m.measure(Constraints.fixed(widths[i % columns], heights[i / columns])) }
            layout(widths.sum(), heights.sum()) {
                var y = 0
                heights.forEachIndexed { row, h ->
                    var x = 0
                    widths.forEachIndexed { col, w -> placed[row * columns + col].place(x, y); x += w }
                    y += h
                }
            }
        }
    }
}
