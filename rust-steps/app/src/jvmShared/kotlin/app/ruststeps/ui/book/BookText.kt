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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import app.ruststeps.LocalApp
import app.ruststeps.core.Block
import app.ruststeps.core.Run
import app.ruststeps.core.RunResult
import app.ruststeps.ui.kit.Icon
import app.ruststeps.ui.kit.Icons
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.Spinner
import app.ruststeps.ui.kit.Tag
import app.ruststeps.ui.kit.tap
import kotlinx.coroutines.launch

/** Как показывать текст книги: размер и что делать со ссылкой. */
@Immutable
class Reading(val scale: Float, val open: (href: String) -> Unit)

private fun TextStyle.times(k: Float) = copy(fontSize = fontSize * k, lineHeight = lineHeight * k)

@Composable
private fun body(r: Reading) = Look.type.body.copy(lineHeight = Look.type.body.fontSize * 1.55f).times(r.scale)

@Composable
private fun List<Run>.styled(r: Reading): AnnotatedString {
    val c = Look.colors
    val mono = Look.type.mono
    return remember(this, r, c) {
        buildAnnotatedString {
            for (run in this@styled) {
                val style = SpanStyle(
                    fontWeight = if (run.style and Run.BOLD != 0) FontWeight.SemiBold else null,
                    fontStyle = if (run.style and Run.ITALIC != 0) FontStyle.Italic else null,
                    fontFamily = if (run.style and Run.CODE != 0) mono else null,
                    fontSize = if (run.style and Run.CODE != 0) 0.93.em else TextUnit.Unspecified,
                )
                val href = run.href
                if (href == null) withStyle(style) { append(run.text) }
                else withLink(LinkAnnotation.Clickable(href, TextLinkStyles(SpanStyle(color = c.accent))) { r.open(href) }) { withStyle(style) { append(run.text) } }
            }
        }
    }
}

/** Простой текст, где `в обратных кавычках` — код: так записаны вопросы и задания. */
@Composable
fun inlineCode(text: String): AnnotatedString {
    val mono = Look.type.mono
    return remember(text) {
        buildAnnotatedString {
            text.split('`').forEachIndexed { i, part ->
                if (i % 2 == 0) append(part) else withStyle(SpanStyle(fontFamily = mono, fontSize = 0.93.em)) { append(part) }
            }
        }
    }
}

/** Отступ над блоком. */
private fun above(b: Block): Dp = when (b.t) {
    "h" -> if (b.l <= 3) 34.dp else 26.dp
    "code", "img", "table", "note" -> 18.dp
    "cap" -> 8.dp
    "hr" -> 24.dp
    else -> 14.dp
}

@Composable
fun BlockView(b: Block, r: Reading, modifier: Modifier = Modifier, first: Boolean = false) {
    val c = Look.colors
    val t = Look.type
    Box(modifier.fillMaxWidth().padding(top = if (first) 0.dp else above(b))) {
        when (b.t) {
            "h" -> SelectionContainer {
                val style = when { b.l <= 2 -> t.title1; b.l == 3 -> t.title2; else -> t.title3 }
                Label(b.r.styled(r), style.times(r.scale.coerceAtMost(1.3f)), Modifier.semantics { heading() })
            }
            "p" -> SelectionContainer { Label(b.r.styled(r), body(r)) }
            "cap" -> Label(b.r.styled(r), t.footnote.times(r.scale), Modifier.fillMaxWidth(), c.secondary)
            "code" -> CodeCard(b, r.scale)
            "img" -> Picture(b)
            "list" -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                b.items.forEachIndexed { i, item ->
                    Row {
                        val mark = b.start?.let { "${it + i}." } ?: "•"
                        Label(mark, body(r).copy(fontWeight = if (b.start != null) FontWeight.SemiBold else FontWeight.Bold), Modifier.widthIn(min = if (b.start != null) 30.dp else 20.dp).padding(end = 8.dp), c.accent)
                        Column(Modifier.weight(1f)) { item.forEachIndexed { n, x -> BlockView(x, r, first = n == 0) } }
                    }
                }
            }
            "note" -> Row(Modifier.clip(RoundedCornerShape(16.dp)).background(c.tint).padding(16.dp), Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Info, 20.dp, c.accent, Modifier.padding(top = 3.dp))
                Column(Modifier.weight(1f)) { b.b.forEachIndexed { n, x -> BlockView(x, r, first = n == 0) } }
            }
            "table" -> Table(b, r)
            "hr" -> Box(Modifier.fillMaxWidth(), Alignment.Center) { Label("⁂", t.title3, color = c.tertiary) }
        }
    }
}

@Composable
private fun Picture(b: Block) {
    val image = Library.image(b.src)
    // Рисунки книги чёрные на белом: в тёмной теме оставляем им белую подложку.
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White).padding(16.dp), Alignment.Center) {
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
    text: String, lang: String, scale: Float = 1f, file: String? = null, flags: List<String> = emptyList(), busy: Boolean = false,
    onRun: (() -> Unit)? = null, modifier: Modifier = Modifier, below: @Composable () -> Unit = {},
) {
    val c = Look.colors
    val t = Look.type
    @Suppress("DEPRECATION") val clipboard = LocalClipboardManager.current
    var copied by remember(text) { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    Column(modifier.fillMaxWidth().clip(shape).background(if (c.dark) c.code else Color.White).border(0.8.dp, c.separator, shape)) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 6.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) {
            Label(file ?: when (lang) { "rust" -> "Rust"; "console", "cmd", "powershell" -> "Терминал"; "toml" -> "TOML"; "html" -> "HTML"; else -> "Текст" },
                t.caption.copy(fontWeight = FontWeight.Medium), Modifier.weight(1f), c.secondary, 1)
            Box(Modifier.tap(about = "Скопировать код") { clipboard.setText(AnnotatedString(text)); copied = true }.size(34.dp), Alignment.Center) {
                Icon(if (copied) Icons.Check else Icons.Copy, 17.dp, if (copied) c.green else c.secondary)
            }
            if (onRun != null) Box(Modifier.tap(!busy, "Запустить", onClick = onRun).size(34.dp), Alignment.Center) {
                if (busy) Spinner(16.dp) else Box(Modifier.size(26.dp).background(c.tint, CircleShape), Alignment.Center) { Icon(Icons.Play, 13.dp, c.accent) }
            }
        }
        if (flags.isNotEmpty()) Row(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 4.dp), Arrangement.spacedBy(6.dp)) { flags.forEach { Tag(it, c.orange, icon = Icons.Warning) } }
        SelectionContainer {
            Label(remember(text, lang, c) { highlight(text, lang, c) }, t.code.times(scale),
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 14.dp), c.syntax.plain)
        }
        below()
    }
}

/** Что напечатала программа — под её кодом. */
@Composable
private fun Output(r: RunResult, scale: Float, onClose: () -> Unit) {
    val c = Look.colors
    Column(Modifier.fillMaxWidth().background(c.fill).padding(start = 14.dp, end = 6.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val (icon, color) = if (r.ok) Icons.CheckCircle to c.green else Icons.Warning to c.orange
            Icon(icon, 15.dp, color)
            Label((if (r.ok) "Вывод" else if (r.kind == RunResult.Kind.COMPILE) "Не скомпилировалось" else "Не вышло") + if (r.where.isEmpty()) "" else " · ${r.where}", Look.type.caption, Modifier.weight(1f), c.secondary)
            Box(Modifier.tap(about = "Скрыть вывод", onClick = onClose).size(34.dp), Alignment.Center) { Icon(Icons.Close, 12.dp, c.secondary) }
        }
        SelectionContainer {
            Label(remember(r, c) { console(r.output.ifBlank { "Программа ничего не напечатала." }, c) }, Look.type.code.times(scale * 0.93f), Modifier.horizontalScroll(rememberScrollState()).padding(end = 8.dp))
        }
    }
}

/** Таблица: ширина столбцов — по содержимому, широкая прокручивается вбок. */
@Composable
private fun Table(b: Block, r: Reading) {
    val c = Look.colors
    val shape = RoundedCornerShape(14.dp)
    val columns = b.rows.maxOf { it.size }
    Box(Modifier.clip(shape).background(c.card).border(0.8.dp, c.separator, shape).horizontalScroll(rememberScrollState())) {
        Layout({
            b.rows.forEachIndexed { y, row ->
                for (x in 0 until columns) Box(Modifier.background(if (y == 0) c.fill else Color.Transparent).border(0.4.dp, c.separator).padding(horizontal = 12.dp, vertical = 9.dp)) {
                    val style = Look.type.subhead.times(r.scale)
                    Label(row.getOrNull(x).orEmpty().styled(r), if (y == 0) style.copy(fontWeight = FontWeight.SemiBold) else style)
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
