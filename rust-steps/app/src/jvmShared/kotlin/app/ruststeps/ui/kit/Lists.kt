package app.ruststeps.ui.kit

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun cardShape(): Shape = RoundedCornerShape(Look.size.corner)

@Composable
fun Card(modifier: Modifier = Modifier, padding: Dp = 18.dp, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(cardShape()).background(Look.colors.card).animateContentSize().padding(padding), content = content)

/** Сгруппированный список: заголовок, карточка со строками, пояснение. */
@Composable
fun Group(header: String? = null, footer: String? = null, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val t = Look.type
    val c = Look.colors
    Column(modifier.fillMaxWidth()) {
        if (header != null) Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, bottom = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Label(header, t.subhead.copy(fontWeight = FontWeight.SemiBold), Modifier.weight(1f).semantics { heading() }, c.secondary)
            trailing?.invoke()
        }
        Column(Modifier.fillMaxWidth().clip(cardShape()).background(c.card), content = content)
        if (footer != null) Label(footer, t.footnote, Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp), c.secondary)
    }
}

/** Строка списка. */
@Composable
fun Cell(
    title: String, modifier: Modifier = Modifier, subtitle: String? = null, value: String? = null, icon: ImageVector? = null,
    iconColor: Color = Look.colors.accent, color: Color = Look.colors.label, chevron: Boolean = false, line: Boolean = true,
    selected: Boolean = false, leading: (@Composable () -> Unit)? = null, trailing: (@Composable () -> Unit)? = null, onClick: (() -> Unit)? = null,
) {
    val t = Look.type
    val c = Look.colors
    val hasLead = icon != null || leading != null
    val inset = if (Look.size.desktop) 14.dp else 16.dp
    Box(modifier.then(if (onClick != null) Modifier.rowTap(selected, onClick = onClick) else Modifier)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = Look.size.row).padding(horizontal = inset, vertical = if (subtitle != null) 9.dp else 7.dp),
            Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
        ) {
            if (icon != null) Box(Modifier.size(if (Look.size.desktop) 26.dp else 30.dp).background(iconColor, RoundedCornerShape(8.dp)), Alignment.Center) {
                Icon(icon, if (Look.size.desktop) 16.dp else 19.dp, Color.White)
            }
            leading?.invoke()
            Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                Label(title, t.body, color = color)
                if (subtitle != null) Label(subtitle, t.footnote, color = c.secondary)
            }
            if (value != null) Label(value, t.body, color = c.secondary, maxLines = 1)
            trailing?.invoke()
            if (chevron) Icon(Icons.Forward, 14.dp, c.tertiary)
        }
        if (line) Hairline(Modifier.align(Alignment.BottomCenter), if (hasLead) inset + (if (Look.size.desktop) 38.dp else 42.dp) else inset)
    }
}

/** Пустое место: значок, заголовок, пояснение. */
@Composable
fun Empty(icon: ImageVector, title: String, text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) = Column(
    modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally,
) {
    Icon(icon, 44.dp, Look.colors.tertiary)
    Label(title, Look.type.title3, align = TextAlign.Center)
    Label(text, Look.type.subhead, color = Look.colors.secondary, align = TextAlign.Center)
    if (action != null) Box(Modifier.padding(top = 8.dp)) { action() }
}
