package app.ruststeps.ui.practice

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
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
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.ruststeps.ui.book.highlight
import app.ruststeps.ui.kit.Icon
import app.ruststeps.ui.kit.Icons
import app.ruststeps.ui.kit.Label
import app.ruststeps.ui.kit.Look
import app.ruststeps.ui.kit.Palette
import app.ruststeps.ui.kit.glass
import app.ruststeps.ui.kit.tap

private class Colored(private val c: Palette) : VisualTransformation {
    override fun filter(text: androidx.compose.ui.text.AnnotatedString) = TransformedText(highlight(text.text, "rust", c), OffsetMapping.Identity)
}

/** Редактор кода: номера строк, подсветка, строки с ошибками помечены красным. */
@Composable
fun Editor(
    state: EditorState, onChange: (String) -> Unit, modifier: Modifier = Modifier, errors: Set<Int> = emptySet(),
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
    val lines = state.text.count { it == '\n' } + 1
    Row(modifier.fillMaxWidth()) {
        Label(
            remember(lines, errors, c) {
                buildAnnotatedString {
                    for (n in 1..lines) {
                        withStyle(SpanStyle(color = if (n in errors) c.red else c.tertiary, fontWeight = if (n in errors) FontWeight.Bold else null)) { append("$n") }
                        if (n < lines) append('\n')
                    }
                }
            },
            code.copy(textAlign = TextAlign.End), Modifier.padding(start = 10.dp, end = 10.dp).widthIn(min = 20.dp),
        )
        BasicTextField(
            state.value, { new -> edit { state.type(new) } },
            Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(end = 24.dp).widthIn(min = 900.dp)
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
            textStyle = code.copy(color = c.syntax.plain), cursorBrush = SolidColor(c.accent), interactionSource = source,
            visualTransformation = remember(c) { Colored(c) },
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii),
        )
    }
}

/** Символы Rust, которых не найти на клавиатуре телефона с одного касания. */
@Composable
fun SymbolBar(state: EditorState, onChange: (String) -> Unit, onHide: () -> Unit, onRun: () -> Unit, modifier: Modifier = Modifier) {
    val c = Look.colors
    Row(modifier.fillMaxWidth().height(50.dp).glass(RoundedCornerShape(18.dp)).padding(horizontal = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        @Composable
        fun small(icon: ImageVector, about: String, on: Boolean = true, run: () -> Unit) =
            Box(Modifier.tap(on, about) { run() }.size(38.dp), Alignment.Center) { Icon(icon, 18.dp, c.label) }
        small(Icons.Down, "Скрыть клавиатуру", run = onHide)
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(5.dp)) {
            for (s in listOf("⇥", "{}", "()", "[]", ";", ":", "&", "\"\"", "<>", "=", "!", "->", "=>", "||", "*", "_", "#", "?", "'", "/", ".", ",", "+", "-", "%")) {
                Box(
                    Modifier.tap(about = if (s == "⇥") "Отступ" else s) { if (s == "⇥") state.indent(false) else state.insert(s); onChange(state.text) }
                        .height(36.dp).widthIn(min = 36.dp).background(c.fill, RoundedCornerShape(9.dp)).padding(horizontal = 9.dp),
                    Alignment.Center,
                ) { Label(s, Look.type.code.copy(fontWeight = FontWeight.Bold), color = c.label, maxLines = 1) }
            }
        }
        small(Icons.Undo, "Отменить", state.canUndo) { state.undo(); onChange(state.text) }
        Box(Modifier.tap(about = "Проверить", onClick = onRun).size(38.dp).background(c.accent, CircleShape), Alignment.Center) {
            Icon(Icons.Play, 15.dp, if (c.dark) androidx.compose.ui.graphics.Color.Black else androidx.compose.ui.graphics.Color.White)
        }
    }
}
