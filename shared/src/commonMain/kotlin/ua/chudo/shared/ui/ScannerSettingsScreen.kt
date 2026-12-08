package ua.chudo.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ua.chudo.shared.auth.Employee
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_chevron_left
import ua.chudo.shared.res.ic_redesign_bell
import ua.chudo.shared.res.ic_redesign_circle_dot
import ua.chudo.shared.res.ic_redesign_scan_line
import ua.chudo.shared.res.ic_redesign_database
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha

/** «Сканер і офлайн» як на Android: звук, вібрація, підряд; залишки свого магазину без інтернету. */
@Composable
fun ScannerSettingsScreen(employee: Employee, nav: Navigator) {
    val graph = LocalGraph.current
    val options by graph.prefs.scanner.collectAsState()
    val snapshot by graph.offlineStock.snapshot.collectAsState()
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun offline(save: Boolean) {
        loading = true; error = null
        scope.launch {
            try {
                if (save) graph.offlineStock.download(employee.shopId) else graph.offlineStock.remove(employee.shopId)
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                error = e.message ?: "Не вдалося оновити офлайн-залишки"
            } finally { loading = false }
        }
    }
    androidx.compose.runtime.LaunchedEffect(employee.shopId) { graph.offlineStock.load(employee.shopId) }

    // Як у прототипі: кругла «Назад», великий заголовок, групи-картки з синіми значками й зеленими перемикачами.
    val m = Mine.colors
    Column(Modifier.fillMaxSize().background(m.bg).safeDrawingPadding().verticalScroll(rememberScrollState())) {
        ProtoTopBar(onBack = { nav.back() })
        LargeTitle("Сканер і офлайн")
        GroupLabel("Сканер", Modifier.padding(start = 16.dp))
        GroupCard(Modifier.padding(horizontal = 16.dp)) {
            Setting(Res.drawable.ic_redesign_bell, "Звук після скану", "Гучний «пік», як у сканера на касі", options.sound) { graph.prefs.setScanner(options.copy(sound = it)) }
            GroupDivider()
            Setting(Res.drawable.ic_redesign_circle_dot, "Вібрація", "Сильна, відчутно навіть у кишені", options.vibrate) { graph.prefs.setScanner(options.copy(vibrate = it)) }
            GroupDivider()
            Setting(Res.drawable.ic_redesign_scan_line, "Сканувати підряд", "Камера не закривається після скану", options.continuous) { graph.prefs.setScanner(options.copy(continuous = it)) }
        }
        GroupLabel("Офлайн", Modifier.padding(start = 16.dp))
        val rows = snapshot?.rows?.size
        GroupCard(Modifier.padding(horizontal = 16.dp)) {
            Setting(
                Res.drawable.ic_redesign_database,
                "Залишки без інтернету",
                when {
                    loading -> "Завантаження…"
                    rows != null -> "Збережено $rows позицій · оновлюється сама, коли є інтернет"
                    else -> "Завантажте копію залишків для пошуку й сканування без мережі"
                },
                rows != null, enabled = !loading, onChange = ::offline,
            )
        }
        if (rows != null) TextButton(onClick = { offline(true) }, enabled = !loading, modifier = Modifier.padding(horizontal = 16.dp)) {
            Text("Оновити копію", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (loading) m.textTertiary else m.info)
        }
        error?.let { Text(it, Modifier.padding(16.dp), fontSize = 15.sp, color = m.warningText) }
        SiteCopyBlock()
    }
}

/** Повна копія сайту на пристрої (як «Копія сайту без інтернету» на Android): скільки товарів, «Оновити зараз». */
@OptIn(kotlin.time.ExperimentalTime::class)
@Composable
private fun SiteCopyBlock() {
    val copy = LocalGraph.current.siteCopy ?: return
    val m = Mine.colors
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<Triple<Int, Int, Long>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    androidx.compose.runtime.LaunchedEffect(Unit) { status = runCatching { copy.status() }.getOrNull() }
    val (count, withDetails, at) = status ?: Triple(0, 0, 0L)
    GroupLabel("Копія сайту", Modifier.padding(start = 16.dp))
    Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(m.card).padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text("Копія сайту без інтернету", color = m.text, fontSize = 16.sp, lineHeight = 20.sp)
        Text(
            when {
                busy && count == 0 -> "Завантаження… Перший раз — кілька десятків МБ, краще по Wi-Fi"
                busy -> "Оновлення…"
                count == 0 -> "Ще не завантажено. Натисніть «Оновити зараз» (краще по Wi-Fi), далі оновлюється сама"
                else -> "$count товарів, з них $withDetails з описом · оновлено ${ua.chudo.shared.formatDateTime(at)}"
            },
            color = m.textSecondary, fontSize = 13.sp, lineHeight = 17.sp,
        )
        Text("Пошук, каталог і картки — по всіх товарах сайту; фото — лише ті, що вже відкривали", color = m.textSecondary, fontSize = 13.sp, lineHeight = 17.sp)
    }
    TextButton(
        onClick = {
            busy = true; error = null
            scope.launch {
                try {
                    copy.sync(kotlin.time.Clock.System.now().toEpochMilliseconds())
                    status = copy.status()
                } catch (e: CancellationException) { throw e } catch (e: Exception) {
                    error = "Не вдалося оновити копію сайту: ${e.message ?: "немає зв’язку"}"
                } finally { busy = false }
            }
        },
        enabled = !busy, modifier = Modifier.padding(horizontal = 16.dp),
    ) { Text("Оновити зараз", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (busy) m.textTertiary else m.info) }
    error?.let { Text(it, Modifier.padding(16.dp), fontSize = 16.sp, color = m.warningText) }
}

@Composable
private fun Setting(icon: org.jetbrains.compose.resources.DrawableResource, title: String, detail: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon, m.infoTint, m.info)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, color = m.text, fontSize = 16.sp, lineHeight = 20.sp)
            Text(detail, color = m.textSecondary, fontSize = 13.sp, lineHeight = 17.sp)
        }
        // Сам перемикач лише показує стан: натискається весь рядок.
        Box(Modifier.alpha(if (enabled) 1f else 0.5f)) { ProtoSwitchLook(checked) }
    }
}
