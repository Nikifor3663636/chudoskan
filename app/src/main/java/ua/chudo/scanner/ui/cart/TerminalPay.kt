package ua.chudo.scanner.ui.cart

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ua.chudo.scanner.R
import ua.chudo.scanner.data.Cart
import ua.chudo.scanner.data.terminalAmount
import ua.chudo.scanner.ui.common.ProtoButton
import ua.chudo.scanner.ui.common.RoundButton
import ua.chudo.scanner.ui.theme.Mine

/** Кроки на екрані термінала, як у прототипі. */
internal val TERMINAL_STEPS = listOf("Введіть суму на терміналі магазину", "Покупець прикладає картку", "Позначте результат нижче")

/**
 * «Сума для термінала» на весь екран, як у прототипі: велика сума, три кроки, «Не пройшла» / «Оплачено».
 * «Оплачено» — [onPaid] (кошик очищується) і зелена галочка «Оплачено · N ₴ · кошик очищено».
 */
@Composable
fun TerminalPay(amountKop: Long, onClose: () -> Unit, onPaid: () -> Unit, onDone: () -> Unit) {
    var paid by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = { if (paid) onDone() else onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val m = Mine.colors
        Column(Modifier.fillMaxSize().background(m.bg).safeDrawingPadding()) {
            if (paid) PaidState(amountKop, onDone) else {
                Row(Modifier.fillMaxWidth().padding(12.dp)) { RoundButton(R.drawable.ic_redesign_arrow_left, "Назад", onClose) }
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(84.dp).background(m.accentTone, RoundedCornerShape(24.dp)), contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_redesign_credit_card), null, Modifier.size(40.dp), tint = m.accent)
                    }
                    Text("Сума для термінала", Modifier.padding(top = 14.dp), fontSize = 18.sp, color = m.textSecondary)
                    val (number, word) = terminalAmount(amountKop)
                    Text(number, fontSize = 72.sp, lineHeight = 80.sp, fontWeight = FontWeight.ExtraBold, color = m.text, textAlign = TextAlign.Center)
                    Text(word, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = m.textSecondary)
                    Column(
                        Modifier.padding(top = 22.dp).fillMaxWidth().background(m.card, RoundedCornerShape(18.dp)).padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TERMINAL_STEPS.forEachIndexed { i, step ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("${i + 1}", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = m.accent)
                                Text(step, fontSize = 18.sp, lineHeight = 24.sp, color = m.text)
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ProtoButton("Не пройшла", onClose, Modifier.weight(1f), bg = m.field, color = m.text)
                    ProtoButton("Оплачено", { onPaid(); paid = true }, Modifier.weight(1.4f), icon = R.drawable.ic_redesign_check)
                }
            }
        }
    }
}

@Composable
private fun PaidState(amountKop: Long, onDone: () -> Unit) {
    val m = Mine.colors
    // Галочка «вискакує», як у прототипі.
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val pop by animateFloatAsState(if (shown) 1f else 0.3f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow), label = "pop")
    Column(Modifier.fillMaxSize().padding(30.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(110.dp).scale(pop).background(Color(0xFF34C759), CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_redesign_check), null, Modifier.size(60.dp), tint = Color.White)
        }
        Text("Оплачено", Modifier.padding(top = 20.dp), fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = m.text)
        Text("${Cart.money(amountKop)} · кошик очищено", Modifier.padding(top = 6.dp), fontSize = 17.sp, color = m.textSecondary, textAlign = TextAlign.Center)
        Spacer(Modifier.size(28.dp))
        ProtoButton("Готово", onDone, Modifier.fillMaxWidth())
    }
}
