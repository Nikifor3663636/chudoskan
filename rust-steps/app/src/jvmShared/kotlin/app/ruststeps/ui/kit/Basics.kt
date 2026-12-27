package app.ruststeps.ui.kit

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

@Composable
fun Label(
    text: String, style: TextStyle = Look.type.body, modifier: Modifier = Modifier, color: Color = Look.colors.label,
    maxLines: Int = Int.MAX_VALUE, align: TextAlign = TextAlign.Unspecified,
) = BasicText(text, modifier, style.merge(color = color, textAlign = align), overflow = TextOverflow.Ellipsis, maxLines = maxLines)

@Composable
fun Label(
    text: AnnotatedString, style: TextStyle = Look.type.body, modifier: Modifier = Modifier, color: Color = Look.colors.label,
    maxLines: Int = Int.MAX_VALUE,
) = BasicText(text, modifier, style.merge(color = color), overflow = TextOverflow.Ellipsis, maxLines = maxLines)

@Composable
fun Icon(icon: ImageVector, size: Dp = Look.size.icon, color: Color = Look.colors.label, modifier: Modifier = Modifier, about: String? = null) =
    Image(icon, about, modifier.size(size), colorFilter = ColorFilter.tint(color))

/** Нажатие в стиле iOS: элемент тускнеет, а не расходится кругами. */
fun Modifier.tap(enabled: Boolean = true, about: String? = null, role: Role? = Role.Button, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val alpha by animateFloatAsState(if (!enabled) 0.35f else if (pressed) 0.45f else 1f, tween(if (pressed) 60 else 220))
    alpha(alpha).clickable(source, null, enabled, null, role, onClick).then(if (about != null) Modifier.semantics { contentDescription = about } else Modifier)
}

/** Нажатие на строку списка: подсвечивается фон, на ПК — и при наведении. */
fun Modifier.rowTap(selected: Boolean = false, shape: Shape? = null, onClick: () -> Unit): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val fill = Look.colors.fill
    val k = when { selected -> 1f; pressed -> 1f; hovered || focused -> 0.5f; else -> 0f }
    val color by animateColorAsState(fill.copy(alpha = fill.alpha * k), tween(if (pressed) 40 else 200))
    (if (shape != null) clip(shape) else this).background(color).clickable(source, null, role = Role.Button, onClick = onClick)
}

/** Заливка кнопки. */
enum class Fill { FILLED, TINTED, GRAY, PLAIN }

/** Кнопка-капсула. */
@Composable
fun Btn(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, kind: Fill = Fill.FILLED, icon: ImageVector? = null,
    enabled: Boolean = true, small: Boolean = false, color: Color = Look.colors.accent, busy: Boolean = false,
) {
    val c = Look.colors
    val back = when (kind) {
        Fill.FILLED -> color
        Fill.TINTED -> color.copy(alpha = if (c.dark) 0.22f else 0.13f)
        Fill.GRAY -> c.fill
        Fill.PLAIN -> Color.Transparent
    }
    val ink = when (kind) { Fill.FILLED -> if (c.dark && color == c.accent) Color.Black else Color.White; Fill.GRAY -> c.label; else -> color }
    val height = if (small) Look.size.button * 0.68f else Look.size.button
    Row(
        modifier.tap(enabled && !busy, onClick = onClick).height(height).background(back, CircleShape)
            .padding(horizontal = if (small) 14.dp else 20.dp),
        Arrangement.spacedBy(if (small) 6.dp else 8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        if (busy) Spinner(if (small) 14.dp else 18.dp, ink)
        else if (icon != null) Icon(icon, if (small) 16.dp else 20.dp, ink)
        Label(text, if (small) Look.type.subhead.copy(fontWeight = FontWeight.SemiBold) else Look.type.headline, color = ink, maxLines = 1)
    }
}

/** Круглая «стеклянная» кнопка в шапке. */
@Composable
fun RoundBtn(icon: ImageVector, about: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Look.colors.label, enabled: Boolean = true) = Box(
    modifier.tap(enabled, about, onClick = onClick).size(Look.size.round).glass(CircleShape), Alignment.Center,
) { Icon(icon, Look.size.icon, color, about = about) }

/** Что лежит под «стеклом»: списки экранов отмечают себя источником размытия. */
val LocalHaze = staticCompositionLocalOf<HazeState?> { null }

/** «Стекло»: размытый фон, светлая кромка, мягкая тень. */
fun Modifier.glass(shape: Shape): Modifier = composed {
    val c = Look.colors
    val haze = LocalHaze.current
    val surface = if (haze == null) Modifier.background(c.glass.copy(alpha = 0.96f), shape)
    else Modifier.hazeEffect(haze, HazeStyle(c.background, HazeTint(c.glass), 18.dp, 0f, HazeTint(c.glass.copy(alpha = 0.96f))))
    shadow(if (c.dark) 0.dp else 8.dp, shape, ambientColor = Color(0x33000000), spotColor = Color(0x26000000)).clip(shape).then(surface).border(0.8.dp, c.glassEdge, shape)
}

@Composable
fun Hairline(modifier: Modifier = Modifier, inset: Dp = 0.dp) {
    val color = Look.colors.separator
    Canvas(modifier.fillMaxWidth().height(1.dp).padding(start = inset)) {
        // Одна физическая точка экрана, как в iOS, а не одна единица dp.
        drawRect(color, Offset(0f, size.height - 1f), Size(size.width, 1f))
    }
}

@Composable
fun Spinner(size: Dp = 20.dp, color: Color = Look.colors.secondary) {
    val turn = rememberInfiniteTransition()
    val step by turn.animateFloat(0f, 8f, infiniteRepeatable(tween(800, easing = LinearEasing)))
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        for (i in 0 until 8) {
            val age = ((step.toInt() - i) % 8 + 8) % 8
            rotate(i * 45f) {
                drawLine(color.copy(alpha = color.alpha * (1f - age * 0.11f)), Offset(w / 2, w * 0.08f), Offset(w / 2, w * 0.28f), w * 0.1f, StrokeCap.Round)
            }
        }
    }
}

/** Переключатель iOS. */
@Composable
fun Switch(on: Boolean, about: String, onChange: (Boolean) -> Unit) {
    val c = Look.colors
    val desktop = Look.size.desktop
    val h = if (desktop) 22.dp else 30.dp
    val w = if (desktop) 42.dp else 60.dp
    val knobW = if (desktop) 24.dp else 36.dp
    val pad = 2.dp
    val x by animateDpAsState(if (on) w - knobW - pad else pad, spring(0.75f, 600f))
    val back by animateColorAsState(if (on) (if (c.dark) c.green else Color(0xFF34C759)) else c.fill)
    val source = remember { MutableInteractionSource() }
    Box(
        Modifier.size(w, h).background(back, CircleShape)
            .toggleable(on, source, null, role = Role.Switch, onValueChange = onChange).semantics { contentDescription = about },
        Alignment.CenterStart,
    ) {
        Box(Modifier.offset(x = x).size(knobW, h - pad * 2).shadow(2.dp, CircleShape).background(Color.White, CircleShape))
    }
}

/** Переключатель вариантов: белая «таблетка» переезжает под выбранный. */
@Composable
fun <T> Segments(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    val c = Look.colors
    val h = if (Look.size.desktop) 30.dp else 36.dp
    BoxWithConstraints(modifier.fillMaxWidth().height(h).background(c.fill, CircleShape).padding(2.dp)) {
        val w = maxWidth / options.size
        val at = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)
        val x by animateDpAsState(w * at, spring(0.85f, 500f))
        Box(
            Modifier.offset(x = x).width(w).fillMaxHeight().shadow(if (c.dark) 0.dp else 3.dp, CircleShape)
                .background(if (c.dark) Color(0xFF636366) else Color.White, CircleShape),
        )
        Row(Modifier.fillMaxSize()) {
            options.forEach { (value, name) ->
                val source = remember { MutableInteractionSource() }
                Box(
                    Modifier.weight(1f).fillMaxHeight().selectable(value == selected, source, null, role = Role.Tab) { onSelect(value) },
                    Alignment.Center,
                ) {
                    Label(name, Look.type.footnote.copy(fontWeight = if (value == selected) FontWeight.SemiBold else FontWeight.Medium), maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun Field(
    value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, icon: ImageVector? = null,
    style: TextStyle = Look.type.body, single: Boolean = true, shape: Shape = CircleShape, back: Color = Look.colors.fill,
    options: KeyboardOptions = KeyboardOptions(imeAction = if (single) ImeAction.Done else ImeAction.Default), onDone: (() -> Unit)? = null,
    minHeight: Dp = if (Look.size.desktop) 34.dp else 44.dp,
) {
    val c = Look.colors
    BasicTextField(
        value, onChange, modifier.semantics { contentDescription = placeholder }, textStyle = style.merge(color = c.label), singleLine = single,
        cursorBrush = SolidColor(c.accent), keyboardOptions = options, keyboardActions = KeyboardActions { onDone?.invoke() ?: defaultKeyboardAction(options.imeAction) },
        decorationBox = { input ->
            Row(
                Modifier.background(back, shape).padding(horizontal = 14.dp, vertical = if (single) 0.dp else 12.dp).heightIn(min = minHeight),
                Arrangement.spacedBy(8.dp), if (single) Alignment.CenterVertically else Alignment.Top,
            ) {
                if (icon != null) Icon(icon, 18.dp, c.secondary)
                Box(Modifier.weight(1f), Alignment.CenterStart) {
                    if (value.isEmpty()) Label(placeholder, style, color = c.secondary, maxLines = if (single) 1 else 4)
                    input()
                }
                if (icon != null && value.isNotEmpty()) Icon(Icons.Clear, 18.dp, c.secondary, Modifier.tap(about = "Очистить") { onChange("") })
            }
        },
    )
}

@Composable
fun Ring(value: Float, modifier: Modifier = Modifier, size: Dp = 24.dp, stroke: Dp = 3.dp, color: Color = Look.colors.accent, content: @Composable BoxScope.() -> Unit = {}) {
    val k by animateFloatAsState(value.coerceIn(0f, 1f), tween(700))
    val track = color.copy(alpha = if (Look.colors.dark) 0.24f else 0.16f)
    Box(
        modifier.size(size).semantics { progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(0f, 1f), 0f..1f) }.drawBehind {
            val w = stroke.toPx()
            val s = Size(this.size.width - w, this.size.height - w)
            drawArc(track, 0f, 360f, false, Offset(w / 2, w / 2), s, style = Stroke(w))
            if (k > 0) drawArc(color, -90f, 360f * k, false, Offset(w / 2, w / 2), s, style = Stroke(w, cap = StrokeCap.Round))
        },
        Alignment.Center, content = content,
    )
}

@Composable
fun Meter(value: Float, modifier: Modifier = Modifier, height: Dp = 6.dp, color: Color = Look.colors.accent) {
    val k by animateFloatAsState(value.coerceIn(0f, 1f), tween(600))
    val track = Look.colors.fill
    Canvas(modifier.fillMaxWidth().height(height).semantics { progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(0f, 1f), 0f..1f) }) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        if (k > 0) drawRoundRect(color, size = Size((size.width * k).coerceAtLeast(size.height), size.height), cornerRadius = r)
    }
}

@Composable
fun Tag(text: String, color: Color = Look.colors.secondary, modifier: Modifier = Modifier, icon: ImageVector? = null) = Row(
    modifier.background(color.copy(alpha = if (Look.colors.dark) 0.2f else 0.11f), CircleShape).padding(horizontal = 9.dp, vertical = 3.dp),
    Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
) {
    if (icon != null) Icon(icon, 12.dp, color)
    Label(text, Look.type.caption.copy(fontWeight = FontWeight.SemiBold), color = color, maxLines = 1)
}

@Composable
fun Gap(size: Dp) = Spacer(Modifier.size(size))
