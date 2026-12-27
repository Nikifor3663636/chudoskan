package ua.chudo.scanner.ui.cart

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import ua.chudo.scanner.R
import ua.chudo.scanner.data.CartColleague
import ua.chudo.scanner.data.JobTitle
import ua.chudo.scanner.ui.common.GroupLabel
import ua.chudo.scanner.ui.common.ProtoButton
import ua.chudo.scanner.ui.common.fill
import ua.chudo.scanner.ui.common.initials
import ua.chudo.scanner.ui.theme.Mine

/** Стан шторки «Кому переслати кошик?». */
data class SendCartUi(
    val people: List<CartColleague>,
    /** «3 товари · 2 589 грн». */
    val summary: String,
    val selected: String? = null,
    val sending: Boolean = false,
    val error: String? = null,
    /** Кому щойно надіслано — показуємо «Кошик надіслано». */
    val sentTo: CartColleague? = null,
)

/** Каса — окремою групою зверху, решта колег — нижче. */
fun cartPeopleGroups(people: List<CartColleague>): List<Pair<String, List<CartColleague>>> {
    val (cashiers, others) = people.partition { it.job == JobTitle.CASHIER }
    return listOf("Каса" to cashiers, "Колеги" to others).filter { it.second.isNotEmpty() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SendCartSheet(ui: SendCartUi, onSelect: (String) -> Unit, onSend: () -> Unit, onDismiss: () -> Unit) {
    val m = Mine.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = m.sheet, contentColor = m.text, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) { SendCartContent(ui, onSelect, onSend, onDismiss) }
}

@Composable
fun SendCartContent(ui: SendCartUi, onSelect: (String) -> Unit = {}, onSend: () -> Unit = {}, onDone: () -> Unit = {}) {
    val m = Mine.colors
    if (ui.sentTo != null) {
        Column(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(80.dp).background(m.successTint, CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_redesign_circle_check), null, Modifier.size(44.dp), tint = m.success)
            }
            Text("Кошик надіслано", Modifier.padding(top = 8.dp), fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
            Text(ui.sentTo.name, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Text(
                "${ui.summary}\nКошик з'явиться в «Сповіщеннях».",
                fontSize = 16.sp, lineHeight = 22.sp, color = m.textSecondary, textAlign = TextAlign.Center,
            )
            ProtoButton("Готово", onDone, Modifier.padding(top = 14.dp))
        }
        return
    }
    Column(Modifier.fillMaxWidth()) {
        Text("Кому переслати кошик?", Modifier.padding(horizontal = 20.dp), fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
        Text(ui.summary, Modifier.padding(start = 20.dp, end = 20.dp, top = 2.dp), fontSize = 16.sp, lineHeight = 22.sp, color = m.textSecondary)
        if (ui.people.isEmpty()) {
            Text(
                "У вашому магазині ще немає колег у застосунку. Покажіть кошик касиру з екрана.",
                Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 40.dp), fontSize = 16.sp, lineHeight = 22.sp,
            )
            return@Column
        }
        // Список гортається, кнопка — завжди внизу, під великим пальцем.
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            cartPeopleGroups(ui.people).forEach { (title, people) ->
                GroupLabel(title, Modifier.padding(start = 16.dp))
                Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(m.bg)) {
                    people.forEachIndexed { i, p ->
                        if (i > 0) HorizontalDivider(Modifier.padding(start = 70.dp), color = m.line)
                        ColleagueRow(p, p.uid == ui.selected, enabled = !ui.sending) { onSelect(p.uid) }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ui.error?.let { Text(it, Modifier.padding(horizontal = 4.dp), fontSize = 15.sp, lineHeight = 20.sp, color = m.onDanger) }
            ProtoButton(
                when { ui.sending -> "Надсилаю…"; ui.selected == null -> "Оберіть людину"; else -> "Переслати кошик" },
                onSend, enabled = ui.selected != null && !ui.sending,
            )
        }
    }
}

@Composable
private fun ColleagueRow(p: CartColleague, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().background(if (selected) m.accentTone else Color.Transparent)
            .selectable(selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 68.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).background(if (selected) m.accent else m.fill, CircleShape), contentAlignment = Alignment.Center) {
            Text(initials(p.name), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (selected) m.onAccent else m.text)
        }
        Column(Modifier.weight(1f)) {
            Text(p.name, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, color = m.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(p.job?.title ?: "Співробітник", fontSize = 14.sp, lineHeight = 18.sp, color = m.textSecondary)
        }
        Box(
            Modifier.size(26.dp).then(if (selected) Modifier.background(m.accent, CircleShape) else Modifier.border(2.dp, m.outline, CircleShape)),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Icon(painterResource(R.drawable.ic_redesign_check), null, Modifier.size(16.dp), tint = m.onAccent)
        }
    }
}
