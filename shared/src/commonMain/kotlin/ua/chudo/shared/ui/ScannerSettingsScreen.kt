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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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

    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())) {
        TopBar("Сканер і офлайн", onBack = { nav.back() })
        HorizontalDivider()
        Setting("Звук при успішному скані", "Гучний «пік», як у сканера на касі", options.sound) { graph.prefs.setScanner(options.copy(sound = it)) }
        Setting("Вібрація", "Сильна, відчутно навіть у кишені", options.vibrate) { graph.prefs.setScanner(options.copy(vibrate = it)) }
        Setting("Сканувати підряд", "Камера не закривається після скану", options.continuous) { graph.prefs.setScanner(options.copy(continuous = it)) }
        Row(Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Офлайн", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(Modifier.background(MaterialTheme.colorScheme.tertiaryContainer, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp)) {
                Text("Нове", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.tertiary)
            }
        }
        HorizontalDivider()
        val rows = snapshot?.rows?.size
        Setting(
            "Зберігати залишки свого магазину",
            when {
                loading -> "Завантаження…"
                rows != null -> "$rows товарів · оновлюється сама, коли є інтернет"
                else -> "Завантажте копію залишків для пошуку й сканування без мережі"
            },
            rows != null, enabled = !loading, onChange = ::offline,
        )
        if (rows != null) TextButton(onClick = { offline(true) }, enabled = !loading, modifier = Modifier.padding(horizontal = 8.dp)) {
            Text("Оновити копію", fontSize = 17.sp)
        }
        error?.let { Text(it, Modifier.padding(16.dp), fontSize = 16.sp, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable
private fun Setting(title: String, subtitle: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, null, enabled = enabled)
    }
    HorizontalDivider()
}
