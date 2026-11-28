package ua.chudo.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Вкладки нижньої панелі (кнопка сканера — між Каталогом і Залишками), як на Android. */
enum class MainTab(val label: String, val icon: ImageVector, val screen: Screen) {
    HOME("Головна", Icons.Rounded.Home, Screen.Home),
    CATALOG("Каталог", Icons.Rounded.GridView, Screen.Catalog),
    STOCK("Залишки", Icons.Rounded.Inventory2, Screen.Stock),
    PROFILE("Профіль", Icons.Rounded.Person, Screen.Profile),
    ;

    companion object {
        /** Вкладка, якій належить екран верхнього рівня; `null` — панель не показуємо (сканер, картка…). */
        fun of(screen: Screen): MainTab? = entries.firstOrNull { it.screen == screen }
    }
}

/** Висота панелі: великі вкладки під великий палець. */
private val BarHeight = 92.dp

/** Нижня навігація: вкладки з пігулкою-індикатором, по центру — кнопка сканера фірмового кольору. */
@Composable
fun BottomBar(selected: MainTab?, onTab: (MainTab) -> Unit, onScan: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Column {
            HorizontalDivider()
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().height(BarHeight).padding(horizontal = 4.dp).selectableGroup(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Tab(MainTab.HOME, selected, onTab)
                Tab(MainTab.CATALOG, selected, onTab)
                Cell(
                    Modifier.clickable(role = Role.Button, onClickLabel = "Сканувати товар", onClick = onScan),
                    pill = MaterialTheme.colorScheme.primary, icon = Icons.Rounded.QrCodeScanner,
                    tint = MaterialTheme.colorScheme.onPrimary, label = "Скан", bold = false,
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Tab(MainTab.STOCK, selected, onTab)
                Tab(MainTab.PROFILE, selected, onTab)
            }
        }
    }
}

@Composable
private fun RowScope.Tab(tab: MainTab, selected: MainTab?, onTab: (MainTab) -> Unit) {
    val active = tab == selected
    val c = MaterialTheme.colorScheme
    Cell(
        Modifier.selectable(active, role = Role.Tab, onClick = { onTab(tab) }),
        pill = if (active) c.primary.copy(alpha = 0.14f) else Color.Transparent, icon = tab.icon,
        tint = if (active) c.primary else c.onSurfaceVariant, label = tab.label,
        labelColor = if (active) c.onSurface else c.onSurfaceVariant, bold = active,
    )
}

@Composable
private fun RowScope.Cell(modifier: Modifier, pill: Color, icon: ImageVector, tint: Color, label: String, labelColor: Color, bold: Boolean) {
    Column(
        Modifier.weight(1f).fillMaxHeight().then(modifier),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Box(Modifier.size(width = 64.dp, height = 44.dp).clip(RoundedCornerShape(50)).background(pill), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(28.dp), tint = tint)
        }
        Text(label, maxLines = 1, softWrap = false, fontSize = 14.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium, color = labelColor)
    }
}
