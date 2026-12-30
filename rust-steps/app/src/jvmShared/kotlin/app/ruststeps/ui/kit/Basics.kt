package app.ruststeps.ui.kit

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun Label(
    text: String, style: TextStyle = Look.type.text, modifier: Modifier = Modifier, color: Color = Look.colors.label,
    maxLines: Int = Int.MAX_VALUE, align: TextAlign = TextAlign.Unspecified,
) = BasicText(text, modifier, style.merge(color = color, textAlign = align), overflow = TextOverflow.Ellipsis, maxLines = maxLines)

@Composable
fun Label(
    text: AnnotatedString, style: TextStyle = Look.type.text, modifier: Modifier = Modifier, color: Color = Look.colors.label,
    maxLines: Int = Int.MAX_VALUE,
) = BasicText(text, modifier, style.merge(color = color), overflow = TextOverflow.Ellipsis, maxLines = maxLines)

@Composable
fun Icon(icon: ImageVector, size: Dp = Look.size.icon, color: Color = Look.colors.secondary, modifier: Modifier = Modifier, about: String? = null) =
    Image(icon, about, modifier.size(size), colorFilter = ColorFilter.tint(color))

/** Последнее действие было с клавиатуры: только тогда видна рамка вокруг выбранного элемента. */
val LocalKeyboard = staticCompositionLocalOf<State<Boolean>> { mutableStateOf(false) }

/** Нажатие: элемент темнеет под пальцем и под мышью, а с клавиатуры получает рамку. */
fun Modifier.tap(enabled: Boolean = true, about: String? = null, role: Role? = Role.Button, shape: Shape = Corner, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val hovered by source.collectIsHoveredAsState()
    val focused = source.collectIsFocusedAsState().value && LocalKeyboard.current.value
    val veil by animateFloatAsState(if (!enabled) 0f else if (pressed) 0.12f else if (hovered) 0.05f else 0f, tween(if (pressed) 40 else 160))
    val ink = Look.colors.label
    val ring = Look.colors.blue.solid
    clip(shape).drawWithContent {
        drawContent()
        if (veil > 0f) drawRect(ink.copy(alpha = veil))
        if (focused) drawOutline(shape.createOutline(size, layoutDirection, this), ring, style = Stroke(4.dp.toPx()))
    }.clickable(source, null, enabled, null, role, onClick).then(if (about != null) Modifier.semantics { contentDescription = about } else Modifier)
}

enum class Fill { SOLID, OUTLINE, GHOST }

@Composable
fun Btn(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, kind: Fill = Fill.SOLID, icon: ImageVector? = null,
    enabled: Boolean = true, small: Boolean = false, tone: Tone = Look.colors.blue, busy: Boolean = false,
) {
    val c = Look.colors
    val solid = kind == Fill.SOLID
    val ink = if (!enabled) c.tertiary else if (solid) Color.White else tone.ink
    val back = if (!solid) Color.Transparent else if (enabled) tone.button else c.fill
    Row(
        modifier.tap(enabled && !busy, onClick = onClick).height(if (small) Look.size.small else Look.size.button).background(back, Corner)
            .then(if (kind == Fill.OUTLINE) Modifier.border(1.dp, c.outline, Corner) else Modifier).padding(horizontal = if (small) 12.dp else if (kind == Fill.GHOST) 12.dp else 20.dp),
        Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        if (busy) Spinner(16.dp, ink) else if (icon != null) Icon(icon, if (small) 16.dp else 18.dp, ink)
        Label(text, if (small) Look.type.smallStrong else Look.type.strong, color = ink, maxLines = 1)
    }
}

/** Кнопка из одного значка. */
@Composable
fun IconBtn(icon: ImageVector, about: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Look.colors.secondary, enabled: Boolean = true, size: Dp = Look.size.touch, glyph: Dp = Look.size.icon) =
    Box(modifier.tap(enabled, about, onClick = onClick).size(size), Alignment.Center) { Icon(icon, glyph, if (enabled) color else Look.colors.faint) }

/** Значок в бледном кружке и число рядом: серия, время, проценты. */
@Composable
fun Chip(text: String, tone: Tone, about: String, onClick: () -> Unit, modifier: Modifier = Modifier, mark: @Composable () -> Unit) = Row(
    modifier.tap(about = about, onClick = onClick).height(Look.size.touch).padding(horizontal = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
) {
    Box(Modifier.size(28.dp).background(tone.tint, CircleShape), Alignment.Center) { mark() }
    Label(text, Look.type.small.copy(fontFeatureSettings = "tnum"), maxLines = 1)
}

@Composable
fun Badge(text: String, tone: Tone = Look.colors.gray, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    Row(modifier.background(tone.tint, SmallCorner).padding(horizontal = 8.dp, vertical = 4.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        if (icon != null) Icon(icon, 12.dp, tone.ink)
        Label(text, Look.type.caption, color = tone.ink, maxLines = 1)
    }
}

@Composable
fun Line(modifier: Modifier = Modifier, inset: Dp = 0.dp) = Box(modifier.fillMaxWidth().padding(start = inset).height(1.dp).background(Look.colors.border))

@Composable
fun Spinner(size: Dp = 24.dp, color: Color = Look.colors.blue.solid) {
    val turn by rememberInfiniteTransition().animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)))
    Canvas(Modifier.size(size)) {
        val w = this.size.width * 0.12f
        drawArc(color, turn, 270f, false, Offset(w / 2, w / 2), Size(this.size.width - w, this.size.height - w), style = Stroke(w, cap = StrokeCap.Round))
    }
}

/** Кружок или квадратик варианта ответа. */
@Composable
fun Mark(on: Boolean, many: Boolean, tone: Tone = Look.colors.blue) {
    val c = Look.colors
    Canvas(Modifier.size(20.dp)) {
        val w = 2.dp.toPx()
        val color = if (on) tone.solid else c.tertiary
        val at = Offset(w / 2 + 1.dp.toPx(), w / 2 + 1.dp.toPx())
        val s = Size(size.width - at.x * 2, size.height - at.y * 2)
        if (!many) {
            drawCircle(color, s.width / 2, style = Stroke(w))
            if (on) drawCircle(color, 4.5.dp.toPx())
        } else {
            val r = CornerRadius(2.5.dp.toPx())
            if (!on) drawRoundRect(color, at, s, r, Stroke(w)) else {
                drawRoundRect(color, at - Offset(w / 2, w / 2), Size(s.width + w, s.height + w), r)
                fun p(x: Float, y: Float) = Offset(size.width * x, size.height * y)
                val tick = Path().apply { p(.27f, .51f).let { moveTo(it.x, it.y) }; p(.43f, .67f).let { lineTo(it.x, it.y) }; p(.74f, .34f).let { lineTo(it.x, it.y) } }
                drawPath(tick, c.card, style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

@Composable
fun Switch(on: Boolean, about: String, onChange: (Boolean) -> Unit) {
    val c = Look.colors
    val x by animateDpAsState(if (on) 19.dp else 3.dp, tween(140))
    val back by animateColorAsState(if (on) c.blue.button else c.faint, tween(140))
    val source = remember { MutableInteractionSource() }
    Box(
        Modifier.size(40.dp, 24.dp).background(back, CircleShape)
            .toggleable(on, source, null, role = Role.Switch, onValueChange = onChange).semantics { contentDescription = about },
        Alignment.CenterStart,
    ) { Box(Modifier.offset(x = x).size(18.dp).background(Color.White, CircleShape)) }
}

/** Несколько вариантов в одной рамке, выбранный подкрашен. */
@Composable
fun <T> Choice(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val c = Look.colors
    Row(modifier.widthIn(max = if (Look.size.desktop) 420.dp else Dp.Infinity).fillMaxWidth().height(if (Look.size.desktop) 36.dp else 42.dp).clip(Corner).border(1.dp, c.outline, Corner)) {
        options.forEachIndexed { i, (value, name) ->
            val on = value == selected
            val source = remember { MutableInteractionSource() }
            val hovered by source.collectIsHoveredAsState()
            if (i > 0) Box(Modifier.fillMaxHeight().width(1.dp).background(c.outline))
            Box(
                Modifier.weight(1f).fillMaxHeight().background(if (on) c.blue.tint else if (hovered) c.fill else Color.Transparent)
                    .selectable(on, source, null, role = Role.Tab) { onSelect(value) }.padding(horizontal = 4.dp),
                Alignment.Center,
            ) { Label(name, if (on) Look.type.smallStrong else Look.type.small, color = if (on) c.blue.ink else c.secondary, maxLines = 1) }
        }
    }
}

@Composable
fun Field(
    value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, icon: ImageVector? = null,
    style: TextStyle = Look.type.text, single: Boolean = true, minHeight: Dp = Look.size.button,
    options: KeyboardOptions = KeyboardOptions(imeAction = if (single) ImeAction.Done else ImeAction.Default), onDone: (() -> Unit)? = null,
) {
    val c = Look.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    BasicTextField(
        value, onChange, modifier.semantics { contentDescription = placeholder }, textStyle = style.merge(color = c.label), singleLine = single,
        cursorBrush = SolidColor(c.blue.solid), keyboardOptions = options, interactionSource = source,
        keyboardActions = KeyboardActions { onDone?.invoke() ?: defaultKeyboardAction(options.imeAction) },
        decorationBox = { input ->
            Row(
                Modifier.background(c.card, Corner).border(1.dp, if (focused) c.blue.solid else c.outline, Corner)
                    .padding(horizontal = 12.dp, vertical = if (single) 0.dp else 12.dp).heightIn(min = minHeight),
                Arrangement.spacedBy(8.dp), if (single) Alignment.CenterVertically else Alignment.Top,
            ) {
                if (icon != null) Icon(icon, 20.dp, c.tertiary)
                Box(Modifier.weight(1f), if (single) Alignment.CenterStart else Alignment.TopStart) {
                    if (value.isEmpty()) Label(placeholder, style, color = c.tertiary, maxLines = if (single) 1 else 4)
                    input()
                }
                if (icon != null && value.isNotEmpty()) Icon(Icons.Clear, 18.dp, c.tertiary, Modifier.tap(about = "Очистить") { onChange("") })
            }
        },
    )
}

/** Полоса пройденного. */
@Composable
fun Meter(value: Float, modifier: Modifier = Modifier, height: Dp = 4.dp, tone: Tone = Look.colors.blue) {
    val k by animateFloatAsState(value.coerceIn(0f, 1f), tween(400))
    val track = if (Look.colors.dark) Look.colors.outline else Look.colors.border
    Canvas(modifier.fillMaxWidth().height(height).semantics { progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(0f, 1f), 0f..1f) }) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        if (k > 0) drawRoundRect(tone.solid, size = Size((size.width * k).coerceAtLeast(size.height), size.height), cornerRadius = r)
    }
}

/** Кольцо пройденного: место есть только для маленького значка. */
@Composable
fun Ring(value: Float, size: Dp = 16.dp, stroke: Dp = 2.5.dp, tone: Tone = Look.colors.blue) {
    val track = Look.colors.faint
    Canvas(Modifier.size(size)) {
        val w = stroke.toPx()
        val s = Size(this.size.width - w, this.size.height - w)
        drawArc(track, 0f, 360f, false, Offset(w / 2, w / 2), s, style = Stroke(w))
        if (value > 0) drawArc(tone.solid, -90f, 360f * value.coerceAtMost(1f), false, Offset(w / 2, w / 2), s, style = Stroke(w))
    }
}

@Composable
fun Gap(size: Dp) = Spacer(Modifier.size(size))

/** Значок с подписью: время, число тем. */
@Composable
fun Fact(icon: ImageVector, text: String, modifier: Modifier = Modifier, color: Color = Look.colors.secondary) =
    Row(modifier, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Icon(icon, 16.dp, color)
        Label(text, Look.type.small, color = color, maxLines = 1)
    }

/** Занимает оставшееся место в строке. */
@Composable
fun RowScope.Push() = Spacer(Modifier.weight(1f))

/** Ширина кнопки: на телефоне во всю строку, на ПК — по тексту. */
fun Modifier.buttonWidth(wide: Boolean) = if (wide) widthIn(min = 160.dp) else fillMaxWidth()
