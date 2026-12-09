package ua.chudo.scanner.ui.profile

import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.draw.alpha
import androidx.annotation.DrawableRes
import ua.chudo.scanner.ui.common.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ua.chudo.scanner.R
import ua.chudo.scanner.chudoApp
import ua.chudo.scanner.data.Backend
import ua.chudo.scanner.data.Employee
import ua.chudo.scanner.data.OfflineStockSnapshot
import ua.chudo.scanner.data.ScannerOptions
import ua.chudo.scanner.ui.theme.Mine

@Composable
fun ScannerSettingsScreen(employee: Employee, onBack: () -> Unit) {
    val app = LocalContext.current.chudoApp
    val prefs = app.prefs
    val scope = rememberCoroutineScope()
    var snapshot by remember(employee) { mutableStateOf<OfflineStockSnapshot?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(employee) {
        try {
            snapshot = app.offlineStock.load(employee)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            error = "Не вдалося прочитати збережені залишки."
        } finally {
            loading = false
        }
    }
    fun changeCache(save: Boolean) {
        scope.launch {
            loading = true
            error = null
            try {
                if (save) snapshot = app.offlineStock.download(employee, app.networkLookup)
                else { app.offlineStock.remove(employee); snapshot = null }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "Не вдалося оновити офлайн-залишки."
            } finally {
                loading = false
            }
        }
    }
    // Повна копія каталогу сайту: скільки товарів, коли оновлено, «Оновити зараз» (будь-яка мережа).
    var site by remember { mutableStateOf(SiteCopyUi(0, 0, app.siteCatalog.syncedAt, loading = true)) }
    suspend fun readSite() = SiteCopyUi(app.siteCatalog.count(), app.siteCatalog.withDetails(), app.siteCatalog.syncedAt)
    LaunchedEffect(Unit) { site = runCatching { readSite() }.getOrElse { site.copy(loading = false) } }
    fun syncSite() {
        scope.launch {
            site = site.copy(loading = true, error = null)
            site = try {
                app.siteCatalog.sync()
                readSite()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                site.copy(loading = false, error = "Не вдалося оновити копію сайту: ${e.message ?: "немає зв’язку"}")
            }
        }
    }
    // Пакет фото всіх товарів: скільки вже на телефоні, «Завантажити фото» (лише по Wi-Fi).
    val photos by app.photoPack.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { app.photoPack.refreshState() }
    fun syncPhotos() {
        scope.launch {
            try { app.photoPack.sync() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { }
        }
    }
    val options by prefs.scanner.collectAsStateWithLifecycle()
    ScannerSettingsContent(
        options = options,
        onBack = onBack,
        onOptions = prefs::setScanner,
        offline = if (Backend.isSupabase) OfflineSettingsUi(snapshot?.rows?.size, loading, error) else null,
        onOffline = ::changeCache,
        site = if (Backend.isSupabase) site else null,
        onSiteSync = ::syncSite,
        photos = if (Backend.isSupabase) photos else null,
        onPhotosSync = ::syncPhotos,
    )
}

/** Рядок «Фото товарів»: скільки збережено й скільки займають. */
internal fun photoPackDetail(p: ua.chudo.scanner.data.PhotoPackState): String {
    val mb = p.bytes / (1024 * 1024)
    return when {
        p.running -> "Завантаження… ${p.saved} з ${p.total.coerceAtLeast(p.saved)} · $mb МБ"
        p.saved == 0 -> "Ще не завантажено. Саме завантажиться по Wi-Fi (~300 МБ на телефоні)"
        else -> "${p.saved} фото · $mb МБ · докачується саме по Wi-Fi"
    }
}

internal data class OfflineSettingsUi(val rows: Int?, val loading: Boolean, val error: String? = null)

/** Копія сайту на телефоні: товарів, з повними картками, коли востаннє оновлено (0 — ще ні разу). */
internal data class SiteCopyUi(
    val products: Int,
    val withDetails: Int,
    val syncedAt: Long,
    val loading: Boolean = false,
    val error: String? = null,
) {
    val detail: String get() = when {
        loading && products == 0 -> "Завантаження… Перший раз — кілька десятків МБ, краще по Wi-Fi"
        loading -> "Оновлення…"
        products == 0 -> "Ще не завантажено. Сама завантажиться по Wi-Fi або натисніть «Оновити зараз»"
        else -> "$products товарів, з них $withDetails з описом · оновлено " +
            java.text.SimpleDateFormat("d.MM, HH:mm", java.util.Locale("uk")).format(java.util.Date(syncedAt)) +
            " · сама оновлюється по Wi-Fi"
    }
}

@Composable
internal fun ScannerSettingsContent(
    options: ScannerOptions,
    onBack: () -> Unit,
    onOptions: (ScannerOptions) -> Unit,
    offline: OfflineSettingsUi?,
    onOffline: (Boolean) -> Unit,
    site: SiteCopyUi? = null,
    onSiteSync: () -> Unit = {},
    photos: ua.chudo.scanner.data.PhotoPackState? = null,
    onPhotosSync: () -> Unit = {},
) {
    val m = Mine.colors
    Column(Modifier.fillMaxSize().background(m.bg).statusBarsPadding().verticalScroll(rememberScrollState())) {
        ProtoTopBar(onBack = onBack)
        LargeTitle("Сканер і офлайн")
        GroupLabel("Сканер", Modifier.padding(start = 16.dp))
        GroupCard(Modifier.padding(horizontal = 16.dp)) {
            Setting(R.drawable.ic_redesign_bell, "Звук при успішному скані", "Гучний «пік», як у сканера на касі", options.sound) { onOptions(options.copy(sound = it)) }
            GroupDivider(start = 62.dp)
            Setting(R.drawable.ic_redesign_circle_dot, "Вібрація", "Сильна, відчутно навіть у кишені", options.vibrate) { onOptions(options.copy(vibrate = it)) }
            GroupDivider(start = 62.dp)
            Setting(R.drawable.ic_redesign_scan_line, "Сканувати підряд", "Камера не закривається після скану", options.continuous) { onOptions(options.copy(continuous = it)) }
        }
        if (offline != null) {
            GroupLabel("Офлайн", Modifier.padding(start = 16.dp))
            GroupCard(Modifier.padding(horizontal = 16.dp)) {
                Setting(
                    R.drawable.ic_redesign_database,
                    "Зберігати залишки свого магазину",
                    when {
                        offline.loading -> "Завантаження…"
                        offline.rows != null -> "${offline.rows} товарів · оновлюється сама, коли є інтернет"
                        else -> "Завантажте копію залишків для пошуку й сканування без мережі"
                    },
                    offline.rows != null,
                    enabled = !offline.loading,
                    onChange = onOffline,
                )
            }
            if (offline.rows != null) TextButton(
                onClick = { onOffline(true) }, enabled = !offline.loading, modifier = Modifier.padding(horizontal = 16.dp),
            ) { Text("Оновити копію", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (offline.loading) m.textTertiary else m.info) }
            offline.error?.let { Text(it, Modifier.padding(16.dp), fontSize = 15.sp, color = m.warningText) }
        }
        if (site != null) {
            GroupLabel("Копія сайту", Modifier.padding(start = 16.dp))
            GroupCard(Modifier.padding(horizontal = 16.dp)) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Копія сайту без інтернету", color = m.text, fontSize = 16.sp, lineHeight = 20.sp)
                    Text(site.detail, color = m.textSecondary, fontSize = 13.sp, lineHeight = 17.sp)
                    Text("Пошук, каталог і картки — по всіх товарах сайту", color = m.textSecondary, fontSize = 13.sp, lineHeight = 17.sp)
                }
            }
            TextButton(onClick = onSiteSync, enabled = !site.loading, modifier = Modifier.padding(horizontal = 16.dp)) {
                Text("Оновити зараз", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (site.loading) m.textTertiary else m.info)
            }
            site.error?.let { Text(it, Modifier.padding(16.dp), fontSize = 15.sp, color = m.warningText) }
        }
        if (photos != null) {
            GroupLabel("Фото товарів", Modifier.padding(start = 16.dp))
            GroupCard(Modifier.padding(horizontal = 16.dp)) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Фото всіх товарів на телефоні", color = m.text, fontSize = 16.sp, lineHeight = 20.sp)
                    Text(photoPackDetail(photos), color = m.textSecondary, fontSize = 13.sp, lineHeight = 17.sp)
                    Text("Списки, залишки й пошук — одразу з фото, і без інтернету теж", color = m.textSecondary, fontSize = 13.sp, lineHeight = 17.sp)
                }
            }
            TextButton(onClick = onPhotosSync, enabled = !photos.running, modifier = Modifier.padding(horizontal = 16.dp)) {
                Text("Завантажити фото зараз", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (photos.running) m.textTertiary else m.info)
            }
            photos.error?.let { Text(it, Modifier.padding(16.dp), fontSize = 15.sp, color = m.warningText) }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun Setting(@DrawableRes icon: Int, title: String, detail: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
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
