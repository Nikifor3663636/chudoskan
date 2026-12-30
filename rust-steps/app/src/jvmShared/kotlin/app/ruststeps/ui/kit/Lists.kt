package app.ruststeps.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Плоская карточка с тонкой рамкой. */
@Composable
fun Modifier.card(border: Color = Look.colors.border, width: Dp = 1.dp) = clip(Corner).background(Look.colors.card).border(width, border, Corner)

@Composable
fun Card(
    modifier: Modifier = Modifier, padding: Dp = Look.size.pad, about: String? = null, border: Color = Look.colors.border, onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = Column((if (onClick != null) modifier.tap(about = about, onClick = onClick) else modifier).fillMaxWidth().card(border).padding(padding), content = content)

/** Заголовок и карточка со строками. */
@Composable
fun Group(header: String? = null, footer: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(modifier.fillMaxWidth()) {
    if (header != null) Label(header, Look.type.section, Modifier.padding(bottom = 12.dp).semantics { heading() })
    Column(Modifier.fillMaxWidth().card(), content = content)
    if (footer != null) Label(footer, Look.type.small, Modifier.padding(top = 8.dp), Look.colors.secondary)
}

/** Строка в карточке. */
@Composable
fun Cell(
    title: String, modifier: Modifier = Modifier, subtitle: String? = null, value: String? = null, icon: ImageVector? = null,
    color: Color = Look.colors.label, chevron: Boolean = false, line: Boolean = true, trailing: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null,
) {
    val c = Look.colors
    Column(modifier.fillMaxWidth()) {
        Row(
            (if (onClick != null) Modifier.tap(shape = RectangleShape, onClick = onClick) else Modifier).fillMaxWidth().heightIn(min = Look.size.row).padding(horizontal = 16.dp, vertical = 10.dp),
            Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
        ) {
            if (icon != null) Icon(icon, color = if (color == c.label) c.secondary else color)
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Label(title, color = color)
                if (subtitle != null) Label(subtitle, Look.type.small, color = c.secondary)
            }
            if (value != null) Label(value, Look.type.small, color = c.secondary, maxLines = 1)
            trailing?.invoke()
            if (chevron) Icon(Icons.Next, 14.dp, c.tertiary)
        }
        if (line) Line()
    }
}

/** Карточка темы: заливка слева показывает, сколько пройдено; у текущей темы синяя рамка. */
@Composable
fun TopicCard(
    title: String, done: Float, modifier: Modifier = Modifier, current: Boolean = false, about: String? = null,
    badges: (@Composable () -> Unit)? = null, onClick: () -> Unit,
) {
    val c = Look.colors
    val wash = c.green.solid.copy(alpha = if (c.dark) 0.12f else 0.07f)
    Row(
        modifier.tap(about = about, onClick = onClick).fillMaxWidth().card(if (current) c.blue.solid else c.border)
            .drawBehind { if (done > 0f && done < 1f) drawRect(wash, size = Size(size.width * done, size.height)) }.padding(Look.size.pad),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
            Label(title, color = if (current) c.label else c.secondary)
            badges?.invoke()
        }
        if (done >= 1f) Icon(Icons.Check, 18.dp, c.green.solid, about = "Пройдено") else if (current) Icon(Icons.Next, 18.dp, c.blue.solid)
    }
}

/** Цветная плашка: верно, неверно, проверяется, важное замечание. */
@Composable
fun Notice(tone: Tone, icon: ImageVector?, title: String?, modifier: Modifier = Modifier, busy: Boolean = false, content: (@Composable ColumnScope.() -> Unit)? = null) =
    Row(modifier.fillMaxWidth().background(tone.tint, Corner).padding(12.dp), Arrangement.spacedBy(8.dp)) {
        Box(Modifier.heightIn(min = 22.dp), Alignment.Center) { if (busy) Spinner(18.dp, tone.solid) else if (icon != null) Icon(icon, 20.dp, tone.solid) }
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            if (title != null) Label(title, Look.type.strong, color = tone.ink)
            content?.invoke(this)
        }
    }

/** Пустое место: что здесь будет и что сделать. */
@Composable
fun Empty(title: String, text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) = Column(
    modifier.fillMaxWidth().padding(vertical = 48.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
) {
    Label(title, Look.type.section, align = TextAlign.Center)
    Label(text, Look.type.small, color = Look.colors.secondary, align = TextAlign.Center)
    if (action != null) Box(Modifier.padding(top = 8.dp)) { action() }
}
