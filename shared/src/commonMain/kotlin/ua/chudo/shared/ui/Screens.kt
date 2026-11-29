package ua.chudo.shared.ui

import ua.chudo.shared.res.ic_redesign_external_link
import ua.chudo.shared.res.ic_redesign_scan_barcode
import ua.chudo.shared.res.ic_redesign_shopping_cart
import ua.chudo.shared.res.ic_redesign_printer
import ua.chudo.shared.res.ic_redesign_chevron_left

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.ButtonDefaults
import ua.chudo.shared.res.ic_redesign_users
import ua.chudo.shared.res.ic_redesign_history
import ua.chudo.shared.res.ic_redesign_store
import ua.chudo.shared.res.ic_redesign_settings
import ua.chudo.shared.res.ic_redesign_lock
import ua.chudo.shared.res.ic_redesign_check
import ua.chudo.shared.res.ic_redesign_log_out
import ua.chudo.shared.res.ic_redesign_chevron_right

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Store
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.BarcodeScannerView
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.auth.authMessage
import ua.chudo.shared.core.Core
import ua.chudo.shared.core.Price
import ua.chudo.shared.core.ProductDetails
import ua.chudo.shared.core.ProductSummary
import ua.chudo.shared.core.ShopAvailability
import ua.chudo.shared.core.StockStatus
import ua.chudo.shared.data.BlockedException
import ua.chudo.shared.data.HistoryItem
import ua.chudo.shared.data.HttpException
import ua.chudo.shared.data.NetworkAvailability
import ua.chudo.shared.data.LookupResult
import ua.chudo.shared.data.Via
import ua.chudo.shared.data.isNetworkFailure
import ua.chudo.shared.data.ThemePreference
import ua.chudo.shared.openUrl
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_file_spreadsheet
import ua.chudo.shared.res.logo_wordmark

// ---------- Общие элементы ----------

@Composable
/** Шапка 64 dp; [onBack] = null — екран-вкладка, без стрілки «Назад». */
internal fun TopBar(title: String, onBack: (() -> Unit)?, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад") }
        else Spacer(Modifier.width(12.dp))
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

private fun money(v: Double): String {
    val whole = v.toLong()
    val frac = ((v - whole) * 100 + 0.5).toInt()
    val grouped = whole.toString().reversed().chunked(3).joinToString(" ").reversed()
    return if (frac == 0) "$grouped ₴" else "$grouped,${frac.toString().padStart(2, '0')} ₴"
}

@Composable
internal fun PriceLine(price: Price?, big: Boolean = false) {
    if (price == null) { Text("Ціна недоступна", color = OutOfStockGrey); return }
    Row(verticalAlignment = Alignment.Bottom) {
        Text(money(price.finalPrice), style = if (big) PriceStyle else MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        if (price.regularPrice > price.finalPrice + 0.001) {
            Spacer(Modifier.width(8.dp))
            Text(money(price.regularPrice), color = OutOfStockGrey, textDecoration = TextDecoration.LineThrough)
        }
    }
}

@Composable
private fun StockBadge(stock: StockStatus) {
    val (text, color) = when (stock) {
        StockStatus.IN_STOCK -> "Є на сайті" to InStockGreen
        StockStatus.OUT_OF_STOCK -> "Немає онлайн" to OutOfStockGrey
        StockStatus.UNKNOWN -> "Невідомо" to OutOfStockGrey
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = color)
    }
}

@Composable
internal fun ProductCard(p: ProductSummary, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(p.image, null, Modifier.size(72.dp).clip(RoundedCornerShape(10.dp)).background(Color.White), contentScale = ContentScale.Fit)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(p.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                p.article?.let { Text("Арт. $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                PriceLine(p.price)
                StockBadge(p.stock)
            }
        }
    }
}

fun Throwable.uiMessage(): String = when (this) {
    is BlockedException -> "Сайт тимчасово не пускає застосунок. Спробуй пізніше або відкрий товар у браузері."
    is HttpException -> "Помилка сайту ($code). Спробуй ще раз пізніше."
    else -> authMessage()
}

@Composable
fun RegionPicker(selected: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val graph = LocalGraph.current
    var filter by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Місто для наявності") },
        text = {
            Column {
                OutlinedTextField(filter, { filter = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Пошук міста") })
                LazyColumn(Modifier.height(360.dp)) {
                    items(graph.prefs.allRegions.filter { it.name.contains(filter.trim(), ignoreCase = true) }, key = { it.code }) { r ->
                        Text(
                            r.name, Modifier.fillMaxWidth().clickable { onPick(r.code) }.padding(vertical = 12.dp, horizontal = 4.dp),
                            fontWeight = if (r.code == selected) FontWeight.Bold else FontWeight.Normal,
                            color = if (r.code == selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрити") } },
    )
}

@Composable
internal fun HistoryRow(h: HistoryItem, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(onClick = onClick).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
        AsyncImage(h.image, null, Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(Color.White), contentScale = ContentScale.Fit)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(h.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            h.article?.let { Text("Арт. $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

// ---------- Сканер ----------

@Composable
fun ScanScreen(nav: Navigator, onCode: ((String) -> Unit)? = null) {
    var error by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        BarcodeScannerView(
            Modifier.fillMaxSize(),
            onCode = { code ->
                if (!done) {
                    done = true
                    if (onCode != null) onCode(code) else nav.replace(Screen.ScanResult(code))
                }
            },
            onUnavailable = { error = it },
        )
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
            IconButton(onClick = { nav.back() }, modifier = Modifier.background(Color.Black.copy(alpha = 0.45f), CircleShape)) {
                Icon(Icons.Rounded.Close, "Закрити", tint = Color.White)
            }
            Spacer(Modifier.weight(1f))
            Text(error ?: "Наведи рамку на штрихкод", color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.align(Alignment.CenterHorizontally))
            Spacer(Modifier.height(12.dp))
            AppButton(onClick = { nav.back() }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Ввести вручну") }
        }
    }
}

/** Дані цінника з картки: сайт (назва, ціна) + 1С (штрихкод, код, артикул) — як TagData на Android. */
fun productTag(p: ProductDetails, net: ua.chudo.shared.data.NetAvailability?, barcode: String?): ua.chudo.shared.print.PriceTag =
    ua.chudo.shared.print.TagData.merge(
        ua.chudo.shared.print.TagData.Site(p.name, p.article, p.price?.finalPrice, p.price?.regularPrice),
        net?.let { ua.chudo.shared.print.TagData.OneC(it.barcode, it.item.name, it.item.code, it.item.article) },
        barcode,
    )

// ---------- Профиль ----------

@Composable
fun ProfileScreen(employee: Employee, nav: Navigator) {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var changePassword by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }
    val theme by graph.prefs.theme.collectAsStateWithLifecycle()
    val c = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().background(c.background).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Профіль", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.headlineMedium)
        // Хто я — як на Android: ініціали, ім'я, посада, магазин, телефон.
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = c.surface) {
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(60.dp).background(c.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                    Text(
                        employee.name.split(" ").filter(String::isNotBlank).take(2).joinToString("") { it.take(1).uppercase() },
                        fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = c.onPrimaryContainer,
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(employee.name, fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val role = listOfNotNull(employee.jobTitle?.title, "Адмін магазину".takeIf { employee.admin }, "Адмін мережі".takeIf { employee.superAdmin }).joinToString(" · ")
                    if (role.isNotBlank()) Text(role, fontSize = 16.sp, color = c.onPrimaryContainer, fontWeight = FontWeight.Medium, maxLines = 2)
                    employee.shop.ifBlank { graph.prefs.allRegions.firstOrNull { it.code == employee.region }?.name.orEmpty() }.takeIf(String::isNotBlank)?.let {
                        Text(it, fontSize = 16.sp, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (employee.phone.isNotBlank()) Text(formatPhone(employee.phone), fontSize = 16.sp, color = c.onSurfaceVariant)
                }
            }
        }
        ProfileSection("Робота")
        ProfileGroup {
            ProfileRow(Res.drawable.ic_redesign_printer, "Принтери", "Brother магазину, тестовий цінник") { nav.go(Screen.Printers) }
            ProfileDivider()
            // Як на Android: адмін мережі — «Адміністрування мережі», адмін залишків — «Завантажити звіт 1С».
            // У вебі ці розділи — у вебадмінці (той самий вхід), відкриваємо її.
            if (employee.superAdmin) {
                ProfileRow(Res.drawable.ic_redesign_users, "Адміністрування мережі", "Магазини, співробітники, журнал") { openUrl(ADMIN_URL) }
                ProfileDivider()
            }
            if (employee.stockAdmin || employee.superAdmin) {
                ProfileRow(Res.drawable.ic_redesign_file_spreadsheet, "Завантажити звіт 1С", "«Ведомость по партиям», .xlsx") { openUrl(ADMIN_URL) }
                ProfileDivider()
            }
            if ((employee.admin || employee.superAdmin) && graph.auth.isSupabase) {
                ProfileRow(Res.drawable.ic_redesign_users, "Мій магазин", "Співробітники, запити") { nav.go(Screen.MyShop) }
                ProfileDivider()
            }
            ProfileRow(Res.drawable.ic_redesign_users, "Колектив магазину", "Хто є хто в магазині") { nav.go(Screen.Team) }
            ProfileDivider()
            ProfileRow(Res.drawable.ic_redesign_history, "Історія операцій", "Друк, замовлення, скани") { nav.go(Screen.History) }
            ProfileDivider()
            ProfileRow(Res.drawable.ic_redesign_store, "Планування магазину", "Де товар у магазині") { nav.go(Screen.Layout) }
        }
        ProfileSection("Застосунок")
        ProfileGroup {
            ProfileRow(Res.drawable.ic_redesign_settings, "Сканер і офлайн", "Звук, вібрація, залишки без інтернету") { nav.go(Screen.ScannerSettings) }
            ProfileDivider()
            ProfileRow(Res.drawable.ic_redesign_lock, "Змінити пароль", null) { changePassword = true }
        }
        ProfileSection("Тема")
        // Сегменти як на Android: висота кнопки, вибраний — тональний з галочкою.
        Row(Modifier.fillMaxWidth().height(ButtonHeight).clip(RoundedCornerShape(50)).border(1.dp, c.outline, RoundedCornerShape(50)).selectableGroup()) {
            ThemePreference.entries.forEachIndexed { i, mode ->
                val active = mode == theme
                if (i > 0) Box(Modifier.fillMaxHeight().width(1.dp).background(c.outline))
                Row(
                    Modifier.weight(1f).fillMaxHeight().background(if (active) c.primaryContainer else Color.Transparent)
                        .selectable(active, role = Role.Tab, onClick = { graph.prefs.setTheme(mode) }),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (active) Icon(painterResource(Res.drawable.ic_redesign_check), null, Modifier.padding(end = 6.dp).size(22.dp), tint = c.onPrimaryContainer)
                    Text(mode.title, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = if (active) c.onPrimaryContainer else c.onSurfaceVariant, maxLines = 1)
                }
            }
        }
        message?.let { Text(it, fontSize = 16.sp, color = c.onSurfaceVariant) }
        // «Вийти» — окремо й унизу, щоб не натиснути випадково.
        AppOutlinedButton(
            onClick = { confirmLogout = true }, modifier = Modifier.padding(top = 4.dp).fillMaxWidth(),
            shape = RoundedCornerShape(50), colors = ButtonDefaults.outlinedButtonColors(contentColor = c.error),
        ) {
            Icon(painterResource(Res.drawable.ic_redesign_log_out), null, Modifier.size(24.dp))
            Spacer(Modifier.width(8.dp))
            Text("Вийти", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
        Text("Магазин і місто змінює адміністратор.", Modifier.padding(bottom = 16.dp), fontSize = 15.sp, color = c.onSurfaceVariant)
    }
    if (changePassword) {
        var current by remember { mutableStateOf("") }
        var new by remember { mutableStateOf("") }
        var repeat by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        var busy by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!busy) changePassword = false },
            title = { Text("Змінити пароль") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PasswordField(current, "Поточний пароль") { current = it }
                    PasswordField(new, "Новий пароль") { new = it }
                    PasswordField(repeat, "Повтори пароль") { repeat = it }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    error = if (current.isEmpty()) "Введи поточний пароль." else passwordProblem(new, repeat)
                    if (error == null) {
                        busy = true
                        scope.launch {
                            try { graph.auth.changePassword(current, new); changePassword = false; message = "Пароль змінено." }
                            catch (e: CancellationException) { throw e }
                            catch (e: Exception) { error = e.authMessage() }
                            finally { busy = false }
                        }
                    }
                }) { Text("Зберегти") }
            },
            dismissButton = { TextButton(onClick = { changePassword = false }) { Text("Скасувати") } },
        )
    }
    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("Вийти з акаунта?") },
            text = { Text(formatPhone(employee.phone)) },
            confirmButton = { TextButton(onClick = { confirmLogout = false; graph.auth.signOut() }) { Text("Вийти") } },
            dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("Скасувати") } },
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun ActionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, danger: Boolean = false, onClick: () -> Unit) {
    val color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = color)
        Spacer(Modifier.width(14.dp))
        Text(label, color = color)
    }
}

@Composable
private fun ProfileSection(label: String) {
    Text(label, Modifier.padding(start = 4.dp, top = 8.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Група рядків — картка 16 dp, як на Android. */
@Composable
private fun ProfileGroup(content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface) { Column { content() } }
}

@Composable
private fun ProfileDivider() = HorizontalDivider(Modifier.padding(start = 76.dp), color = MaterialTheme.colorScheme.outlineVariant)

/** Рядок профілю як на Android: від 72 dp, значок у колі 44 dp, назва 18 sp, підпис 15 sp. */
@Composable
private fun ProfileRow(icon: org.jetbrains.compose.resources.DrawableResource, label: String, value: String?, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).background(c.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(24.dp), tint = c.onPrimaryContainer)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Medium)
            value?.let { Text(it, fontSize = 15.sp, lineHeight = 20.sp, color = c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        Icon(painterResource(Res.drawable.ic_redesign_chevron_right), null, Modifier.size(24.dp), tint = c.onSurfaceVariant)
    }
}

/** Вебадмінка (залишки мережі, співробітники, журнал) — той самий вхід, що й у застосунку. */
const val ADMIN_URL = "https://nikifor3663636.github.io/chudoskan/stock/"
