package ua.chudo.scanner.ui.stock

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import ua.chudo.scanner.ui.common.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.chudo.scanner.R
import ua.chudo.scanner.ui.theme.Mine

/**
 * Куди повертає «Назад» на вкладці «Залишки»: товар відкрили зі списку магазину ([StockState.Idle])
 * чи з вибору кількох товарів ([StockState.Pick], [StockState.NetPick]) — туди й повертаємось.
 * Сам товар, помилки й завантаження в стек не потрапляють.
 */
class StockBackStack {
    private val stack = ArrayDeque<StockState>()

    /** Запам'ятати стан, з якого відкриваємо товар (якщо це список). */
    fun push(from: StockState) {
        if (from is StockState.Idle || from is StockState.Pick || from is StockState.NetPick) {
            if (stack.lastOrNull() != from) stack.addLast(from)
        }
    }

    /** Стан для «Назад»: останній список або, якщо нічого не запам'ятали, список магазину. */
    fun pop(): StockState = stack.removeLastOrNull() ?: StockState.Idle

    fun clear() = stack.clear()

    val size: Int get() = stack.size
}

/** Рядок «‹ Назад» над товаром — те саме, що системна кнопка «назад». */
@Composable
fun StockBackRow(onBack: () -> Unit) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClickLabel = "Назад до списку", onClick = onBack),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).background(m.card, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_redesign_arrow_left), null, Modifier.size(20.dp), tint = m.text)
        }
        Text("До списку", Modifier.padding(start = 4.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = m.text)
    }
}
