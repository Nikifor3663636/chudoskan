package app.ruststeps.ui.topic

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.ruststeps.ui.book.highlight
import app.ruststeps.ui.kit.IconBtn
import app.ruststeps.ui.kit.Icons
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.Line
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.tap

/** Редактор кода: номера строк, подсветка, строки с ошибками отмечены. С [fill] занимает всю высоту и прокручивается сам. */
@Composable
fun Editor(
    state: EditorState, onChange: (String) -> Unit, modifier: Modifier = Modifier, errors: Set<Int> = emptySet(), fill: Boolean = false,
    onSubmit: () -> Unit = {}, onFocus: (Boolean) -> Unit = {},
) {
    val c = Look.colors
    val code = Look.type.code
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    LaunchedEffect(focused) { onFocus(focused) }
    fun edit(change: () -> Unit) {
        val before = state.text
        change()
        if (state.text != before) onChange(state.text)
    }
    val changed by rememberUpdatedState(onChange)
    val lines = state.text.count { it == '\n' } + 1
    BoxWithConstraints(modifier.fillMaxWidth().background(c.card)) {
        val height = if (fill) maxHeight else 0.dp
        Row((if (fill) Modifier.verticalScroll(rememberScrollState()) else Modifier).fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = height)) {
            Label(
                remember(lines, errors, c) {
                    buildAnnotatedString {
                        for (n in 1..lines) {
                            withStyle(SpanStyle(color = if (n in errors) c.red.ink else c.tertiary, fontWeight = if (n in errors) FontWeight.Bold else null)) { append("$n") }
                            if (n < lines) append('\n')
                        }
                    }
                },
                code.copy(textAlign = TextAlign.End), Modifier.background(c.gutter).fillMaxHeight().padding(horizontal = 10.dp, vertical = 12.dp).widthIn(min = 20.dp),
            )
            BasicTextField(
                state.field,
                Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 24.dp, top = 12.dp, bottom = 12.dp).widthIn(min = 900.dp)
                    .semantics { contentDescription = "Редактор кода" }
                    .onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val command = e.isCtrlPressed || e.isMetaPressed
                        when {
                            e.key == Key.Tab && !command -> edit { state.indent(e.isShiftPressed) }
                            command && (e.key == Key.Enter || e.key == Key.NumPadEnter) -> onSubmit()
                            command && e.key == Key.Slash -> edit { state.comment() }
                            command && (e.key == Key.Y || e.key == Key.Z && e.isShiftPressed) -> edit { state.redo() }
                            command && e.key == Key.Z -> edit { state.undo() }
                            else -> return@onPreviewKeyEvent false
                        }
                        true
                    },
                inputTransformation = remember(state) {
                    InputTransformation {
                        state.typed(this)
                        if (toString() != originalText.toString()) changed(toString())
                    }
                },
                outputTransformation = remember(c) {
                    OutputTransformation { highlight(toString(), "rust", c).spanStyles.forEach { addStyle(it.item, it.start, it.end) } }
                },
                textStyle = code.copy(color = c.syntax.plain), cursorBrush = SolidColor(c.blue.solid), interactionSource = source,
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii),
            )
        }
    }
}

/** Символы Rust, которых не найти на клавиатуре телефона с одного касания. */
@Composable
fun SymbolBar(state: EditorState, onChange: (String) -> Unit, onHide: () -> Unit, onRun: () -> Unit, modifier: Modifier = Modifier) {
    val c = Look.colors
    Column(modifier.fillMaxWidth().background(c.card)) {
        Line()
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Icons.Down, "Скрыть клавиатуру", onHide, glyph = 18.dp)
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                for (s in listOf("Tab", "{}", "()", "[]", ";", ":", "&", "\"\"", "<>", "=", "!", "->", "=>", "||", "*", "_", "#", "?", "'", "/", ".", ",", "+", "-", "%")) Box(
                    Modifier.tap(about = if (s == "Tab") "Отступ" else s) { if (s == "Tab") state.indent(false) else state.insert(s); onChange(state.text) }.height(48.dp).widthIn(min = 44.dp).padding(horizontal = 10.dp),
                    Alignment.Center,
                ) { Label(s, if (s == "Tab") Look.type.small else Look.type.code.copy(fontSize = 16.sp), maxLines = 1) }
            }
            IconBtn(Icons.Undo, "Отменить", { state.undo(); onChange(state.text) }, enabled = state.canUndo, glyph = 18.dp)
            Box(Modifier.width(1.dp).height(48.dp).background(c.border))
            IconBtn(Icons.Play, "Проверить", onRun, color = c.blue.ink, size = 48.dp, glyph = 18.dp)
        }
    }
}
