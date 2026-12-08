package ua.chudo.scanner.ui.common

import android.annotation.SuppressLint
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.annotation.DrawableRes
import androidx.compose.ui.res.painterResource
import ua.chudo.scanner.R
import ua.chudo.scanner.ui.theme.Mine
import ua.chudo.scanner.ui.theme.MineColors

/*
 * Елементи дизайну з «ЧудоСкан — прототип.html» (08.12): великий заголовок 34, підписи груп капсом,
 * групи-картки 16 з рядками й квадратними значками 36, перемикач, сегменти, чипи, кругла «Назад».
 * Та сама копія — `ui/common/ProtoParts.kt` на Android.
 */

/** Сіра заливка сегментів і степерів (у прототипі `--fill`). */
internal val MineColors.fill: Color get() = if (dark) Color(0xFF2C2E33) else Color(0xFFE6E7EB)

/** Великий заголовок екрана 34 жирним і сірий підпис під ним. */
// Підпис другим аргументом — як у shared-версії: LargeTitle("Каталог", "Категорії…").
@SuppressLint("ModifierParameter")
@Composable
internal fun LargeTitle(title: String, sub: String? = null, modifier: Modifier = Modifier, inset: Dp = 16.dp) {
    val m = Mine.colors
    Column(modifier.fillMaxWidth().padding(start = inset, end = inset, top = 4.dp)) {
        Text(title, fontSize = 34.sp, lineHeight = 41.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.2.sp, color = m.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        sub?.let { Text(it, fontSize = 15.sp, lineHeight = 20.sp, color = m.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis) }
    }
}

/** Підпис групи: 13 напівжирним капсом, відступ 16 від краю картки. */
@Composable
internal fun GroupLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(), modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 6.dp),
        fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.3.sp, color = Mine.colors.textSecondary,
    )
}

/** Група — біла картка з кутами 16. */
@Composable
internal fun GroupCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Mine.colors.card), content = content)
}

/** Роздільник між рядками групи: тонка лінія з відступом 14 зліва. */
@Composable
internal fun GroupDivider(start: Dp = 14.dp) {
    Box(Modifier.padding(start = start).fillMaxWidth().height(0.5.dp).background(Mine.colors.outline))
}

/** Квадратний значок 36 з кутами 10 на тональному тлі. */
@Composable
internal fun IconTile(@DrawableRes icon: Int, bg: Color = Mine.colors.accentTone, tint: Color = Mine.colors.link, size: Dp = 36.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 10 / 36)).background(bg), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(size * 20 / 36), tint = tint)
    }
}

/** Стрілка «›» у кінці рядка. */
@Composable
internal fun RowChevron() {
    Icon(painterResource(R.drawable.ic_redesign_chevron_right), null, Modifier.size(20.dp), tint = Mine.colors.outline)
}

/**
 * Рядок групи: значок, назва 16 і підпис 13, праворуч — [trailing] (типово «›»).
 * [onClick] = null — рядок не натискається (напр. з перемикачем).
 */
@Composable
internal fun GroupRow(
    title: String,
    sub: String? = null,
    @DrawableRes icon: Int? = null,
    iconBg: Color = Mine.colors.accentTone,
    iconTint: Color = Mine.colors.link,
    subColor: Color = Mine.colors.textSecondary,
    titleColor: Color = Mine.colors.text,
    // null — типово «›», якщо рядок натискається.
    trailing: (@Composable RowScope.() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { IconTile(it, iconBg, iconTint) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, fontSize = 16.sp, lineHeight = 20.sp, color = titleColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
            sub?.let { Text(it, fontSize = 13.sp, lineHeight = 17.sp, color = subColor, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        if (trailing != null) trailing() else if (onClick != null) RowChevron()
    }
}

/** Перемикач як у прототипі: зелений, 51×31. */
@Composable
internal fun ProtoSwitch(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Box(modifier.toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)) { ProtoSwitchLook(checked) }
}

/** Вигляд перемикача без натискання — коли натискається весь рядок. */
@Composable
internal fun ProtoSwitchLook(checked: Boolean) {
    val m = Mine.colors
    val track by animateColorAsState(if (checked) Color(0xFF34C759) else if (m.dark) Color(0xFF39393D) else Color(0xFFE9E9EB))
    val x by animateDpAsState(if (checked) 22.dp else 2.dp)
    Box(Modifier.size(51.dp, 31.dp).clip(RoundedCornerShape(16.dp)).background(track)) {
        Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(x.roundToPx(), 2.dp.roundToPx()) }.size(27.dp).shadow(2.dp, CircleShape).background(Color.White, CircleShape))
    }
}

/** Сегменти: сіра доріжка, вибраний — біла «капсула» з тінню, що їздить. */
@Composable
internal fun Segmented(items: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val m = Mine.colors
    BoxWithConstraints(modifier.fillMaxWidth().clip(RoundedCornerShape(25.dp)).background(m.fill).padding(3.dp)) {
        val w = maxWidth / items.size
        val x by animateDpAsState(w * selected)
        Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(x.roundToPx(), 0) }.width(w).height(44.dp).shadow(1.dp, RoundedCornerShape(22.dp)).background(m.card, RoundedCornerShape(22.dp)))
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            items.forEachIndexed { i, t ->
                Box(
                    Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(22.dp)).selectable(i == selected, role = Role.Tab) { onSelect(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(t, fontSize = 14.sp, fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Medium, color = m.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Чип-фільтр: 36 заввишки; вибраний — тональний з галочкою. Мінімум 44 для пальця дає [Modifier.heightIn] обгортки. */
@Composable
internal fun ProtoChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val m = Mine.colors
    Box(modifier.heightIn(min = 44.dp).selectable(selected, role = Role.Checkbox, onClick = onClick), contentAlignment = Alignment.Center) {
        Row(
            Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(if (selected) m.accentTone else m.card)
                .then(if (selected) Modifier else Modifier.border(1.dp, m.outline, RoundedCornerShape(18.dp))).padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selected) Icon(painterResource(R.drawable.ic_redesign_check), null, Modifier.size(16.dp), tint = m.link)
            Text(text, fontSize = 14.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, color = if (selected) m.link else m.text, maxLines = 1)
        }
    }
}

/** Кругла кнопка 44 на картці (назад, поділитися, сканувати). */
@Composable
internal fun RoundButton(@DrawableRes icon: Int, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = Mine.colors.text, bg: Color = Mine.colors.card) {
    Box(
        modifier.size(44.dp).clip(CircleShape).background(bg).clickable(onClickLabel = label, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(icon), label, Modifier.size(22.dp), tint = tint) }
}

/** Верх відкритого екрана: кругла «Назад» ліворуч, дії праворуч. */
@Composable
internal fun ProtoTopBar(onBack: (() -> Unit)?, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) RoundButton(R.drawable.ic_redesign_arrow_left, "Назад", onBack)
        Box(Modifier.weight(1f))
        actions()
    }
}

/** Мала «таблетка»-мітка (Нове, 1, інша ціна). */
@Composable
internal fun ProtoPill(text: String, bg: Color, color: Color, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(10.dp)).background(bg).padding(horizontal = 9.dp, vertical = 3.dp)) {
        Text(text, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
    }
}

/** Кнопка на всю ширину 54 з кутами-капсулою; [tone] — тональна, [plain] — біла. */
@Composable
internal fun ProtoButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null, enabled: Boolean = true,
    bg: Color = Mine.colors.accent, color: Color = Mine.colors.onAccent,
) {
    val m = Mine.colors
    Row(
        modifier.fillMaxWidth().height(54.dp).clip(Mine.pillShape).background(if (enabled) bg else m.fill)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        val c = if (enabled) color else m.textSecondary
        icon?.let { Icon(painterResource(it), null, Modifier.size(20.dp), tint = c) }
        Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Рядок [i] з [n] у групі-картці всередині LazyColumn: кути 16 лише в першого й останнього. */
internal fun groupItemShape(i: Int, n: Int): RoundedCornerShape {
    val top = if (i == 0) 16.dp else 0.dp
    val bottom = if (i == n - 1) 16.dp else 0.dp
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

/** Рядок групи в LazyColumn: відступи 16 з боків, біле тло з кутами за [groupItemShape], роздільник над усіма, крім першого. */
@Composable
internal fun GroupItem(i: Int, n: Int, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(groupItemShape(i, n)).background(Mine.colors.card)) {
        if (i > 0) GroupDivider()
        content()
    }
}

/** Кольори значків категорій каталогу по колу (тло, значок) — як у прототипі. */
@Composable
internal fun categoryTone(i: Int): Pair<Color, Color> {
    val m = Mine.colors
    val light = listOf(
        m.accentTone to m.link, Color(0xFFFCE4EC) to Color(0xFFAD1457), m.infoTint to m.info,
        Color(0xFFFFF4D6) to Color(0xFF8A5A00), m.successTint to m.success, Color(0xFFEDE7F6) to Color(0xFF5E35B1),
    )
    val dark = listOf(
        m.accentTone to m.link, Color(0xFF3A1626) to Color(0xFFF48FB1), m.infoTint to m.info,
        m.warningTint to m.warningText, m.successTint to m.success, Color(0xFF251D3A) to Color(0xFFB39DDB),
    )
    return (if (m.dark) dark else light)[i % light.size]
}
