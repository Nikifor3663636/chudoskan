package ua.chudo.shared.ui

import ua.chudo.shared.keyboardTarget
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
import ua.chudo.shared.res.ic_redesign_download
import ua.chudo.shared.reloadApp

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
import ua.chudo.shared.data.summary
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
    return if (frac == 0) "$grouped грн" else "$grouped,${frac.toString().padStart(2, '0')} грн"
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
            AsyncImage(p.image, null, Modifier.size(72.dp).clip(RoundedCornerShape(10.dp)).background(Color.White).padding(4.dp), contentScale = ContentScale.Fit)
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
                OutlinedTextField(filter, { filter = it }, Modifier.fillMaxWidth().keyboardTarget(), singleLine = true, placeholder = { Text("Пошук міста") })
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
        AsyncImage(h.image, null, Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(Color.White).padding(3.dp), contentScale = ContentScale.Fit)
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
    val accept: (String) -> Unit = { code ->
        if (!done) {
            done = true
            if (onCode != null) onCode(code) else nav.replace(Screen.ScanResult(code))
        }
    }
    // Браузер: відео камери — окремий шар поверх застосунку. На весь екран воно закривало «Закрити» й «Ввести вручну»,
    // тож у вебі камера — лише у вікні між кнопкою зверху й підказкою знизу (як на головному сканері).
    val web = cameraInWindow(ua.chudo.shared.platformName)
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (!web) BarcodeScannerView(Modifier.fillMaxSize(), onCode = accept, onUnavailable = { error = it })
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
            IconButton(onClick = { nav.back() }, modifier = Modifier.background(Color.Black.copy(alpha = 0.45f), CircleShape)) {
                Icon(Icons.Rounded.Close, "Закрити", tint = Color.White)
            }
            if (web) Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 16.dp)) {
                BarcodeScannerView(Modifier.fillMaxSize(), onCode = accept, onUnavailable = { error = it })
            } else Spacer(Modifier.weight(1f))
            Text(error ?: "Наведи рамку на штрихкод", color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.align(Alignment.CenterHorizontally))
            Spacer(Modifier.height(12.dp))
            AppButton(onClick = { nav.back() }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Ввести вручну") }
        }
    }
}

/** Дані цінника з картки: ціна магазину (а немає — сайту), назва з сайту + 1С (штрихкод, код, артикул) — як TagData на Android. */
fun productTag(p: ProductDetails, net: ua.chudo.shared.data.NetAvailability?, barcode: String?, storePrice: Double? = null): ua.chudo.shared.print.PriceTag =
    ua.chudo.shared.print.TagData.merge(
        ua.chudo.shared.print.TagData.Site(p.name, p.article, p.price?.finalPrice, p.price?.regularPrice),
        net?.let { ua.chudo.shared.print.TagData.OneC(it.barcode, it.item.name, it.item.code, it.item.article) },
        barcode,
        storePrice,
    )

// ---------- Профиль ----------

@Composable
fun ProfileScreen(employee: Employee, nav: Navigator) {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var changePassword by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }
    var editName by remember { mutableStateOf(false) }
    val theme by graph.prefs.theme.collectAsStateWithLifecycle()
    val m = Mine.colors
    Column(
        Modifier.fillMaxSize().background(m.bg).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Профіль", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.headlineMedium, color = m.text)
        // Хто я — як на Android: ініціали, ім'я, посада, магазин, телефон; натискання — змінити ім'я.
        Surface(onClick = { editName = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = m.card, contentColor = m.text) {
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(60.dp).background(m.accentTone, CircleShape), contentAlignment = Alignment.Center) {
                    Text(initials(employee.name), fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = m.link)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(employee.name, fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(roleLine(employee), fontSize = 16.sp, lineHeight = 21.sp, color = m.link, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    employee.shop.ifBlank { graph.prefs.allRegions.firstOrNull { it.code == employee.region }?.name.orEmpty() }.takeIf(String::isNotBlank)?.let {
                        Text(it, fontSize = 16.sp, lineHeight = 21.sp, color = m.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (employee.phone.isNotBlank()) Text(maskPhone(formatPhone(employee.phone)), fontSize = 16.sp, color = m.textTertiary)
                }
                Icon(painterResource(Res.drawable.ic_redesign_chevron_right), "Змінити ім’я", Modifier.size(24.dp), tint = m.textTertiary)
            }
        }
        ProfileSection("Робота")
        ProfileGroup {
            ProfileRow(Res.drawable.ic_redesign_printer, "Принтери", "Підключити й налаштувати") { nav.go(Screen.Printers) }
            ProfileDivider()
            // Адміністрування мережі — у вебадмінці (той самий вхід), відкриваємо її.
            if (employee.superAdmin) {
                ProfileRow(Res.drawable.ic_redesign_users, "Адміністрування мережі", "Магазини, співробітники") { openUrl(ADMIN_URL) }
                ProfileDivider()
            }
            // Анкети — лише адмін мережі (з 04.12); адмін магазину сам скидає паролі свого магазину (з 07.12).
            if (managesStaff(employee) && graph.auth.isSupabase) {
                ProfileRow(Res.drawable.ic_redesign_users, "Мій магазин", "Співробітники, запити") { nav.go(Screen.MyShop) }
                ProfileDivider()
            } else if (resetsPasswords(employee) && graph.auth.isSupabase) {
                ProfileRow(Res.drawable.ic_redesign_users, "Запити на пароль", "Скинути пароль співробітнику магазину") { nav.go(Screen.MyShop) }
                ProfileDivider()
            }
            ProfileRow(Res.drawable.ic_redesign_users, "Колектив магазину", "Хто працює в магазині й на якій посаді") { nav.go(Screen.Team) }
            ProfileDivider()
            ProfileRow(Res.drawable.ic_redesign_history, "Історія операцій", "Друк, замовлення, скани") { nav.go(Screen.History) }
        }
        ProfileSection("Застосунок")
        ProfileGroup {
            ProfileRow(Res.drawable.ic_redesign_settings, "Сканер і офлайн", "Звук, вібрація, залишки без інтернету") { nav.go(Screen.ScannerSettings) }
            ProfileDivider()
            ProfileRow(Res.drawable.ic_redesign_history, "Зміни", "Що нового в застосунку") { nav.go(Screen.Changes) }
            ProfileDivider()
            ProfileRow(Res.drawable.ic_redesign_lock, "Змінити пароль", null) { changePassword = true }
            ProfileDivider()
            // Веб-застосунок на iPhone: прив'язка телефону ключем входу (Face ID).
            if (graph.deviceKey.supported && graph.auth.isSupabase) {
                val key by graph.deviceKey.state.collectAsStateWithLifecycle()
                LaunchedEffect(employee.uid) { graph.deviceKey.check(employee.uid) }
                ProfileRow(Res.drawable.ic_redesign_lock, "Прив'язка телефону (Face ID)", key.summary()) { nav.go(Screen.DeviceKey) }
                ProfileDivider()
            }
            ProfileRow(Res.drawable.ic_redesign_download, "Перевірити оновлення", "Версія $APP_VERSION", chevron = false) {
                // Веб оновлюється сам: перезавантажуємо сторінку, щоб узяти останню версію.
                message = "У вас остання версія."
                reloadApp()
            }
        }
        ProfileSection("Тема")
        // Сегменти як на Android: висота кнопки, вибраний — тональний з галочкою.
        Row(Modifier.fillMaxWidth().height(ButtonHeight).clip(RoundedCornerShape(50)).border(1.dp, m.outline, RoundedCornerShape(50)).selectableGroup()) {
            ThemePreference.entries.forEachIndexed { i, mode ->
                val active = mode == theme
                if (i > 0) Box(Modifier.fillMaxHeight().width(1.dp).background(m.outline))
                Row(
                    Modifier.weight(1f).fillMaxHeight().background(if (active) m.accentTone else Color.Transparent)
                        .selectable(active, role = Role.Tab, onClick = { graph.prefs.setTheme(mode) }),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (active) Icon(painterResource(Res.drawable.ic_redesign_check), null, Modifier.padding(end = 6.dp).size(22.dp), tint = m.link)
                    Text(mode.title, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = if (active) m.link else m.textSecondary, maxLines = 1)
                }
            }
        }
        message?.let { Text(it, fontSize = 16.sp, color = m.textSecondary) }
        // «Вийти» — окремо й унизу, щоб не натиснути випадково.
        androidx.compose.material3.OutlinedButton(
            onClick = { confirmLogout = true }, modifier = Modifier.padding(top = 4.dp).fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(50), border = androidx.compose.foundation.BorderStroke(1.dp, m.outline),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = m.logout),
        ) {
            Icon(painterResource(Res.drawable.ic_redesign_log_out), null, Modifier.size(24.dp))
            Spacer(Modifier.width(8.dp))
            Text("Вийти", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
        Text("Магазин і місто змінює адміністратор.", Modifier.fillMaxWidth(), fontSize = 15.sp, color = m.textTertiary, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        CopyrightText(Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp, bottom = 16.dp))
    }
    if (editName) {
        var name by remember { mutableStateOf(employee.name) }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { editName = false },
            title = { Text("Ім'я та прізвище") },
            text = {
                Column {
                    OutlinedTextField(name, { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth().keyboardTarget())
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (name.isBlank()) return@TextButton
                    scope.launch {
                        try { graph.auth.updateName(name); editName = false }
                        catch (e: CancellationException) { throw e }
                        catch (e: Exception) { error = e.authMessage() }
                    }
                }) { Text("Зберегти") }
            },
            dismissButton = { TextButton(onClick = { editName = false }) { Text("Скасувати") } },
        )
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
                    Text(
                        "Забув поточний пароль — попроси адміністратора скинути його.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
internal fun ProfileSection(label: String) {
    Text(label, Modifier.padding(start = 4.dp, top = 8.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Mine.colors.textSecondary)
}

/** Група рядків — картка 16 dp, як на Android. */
@Composable
private fun ProfileGroup(content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = Mine.colors.card, contentColor = Mine.colors.text) { Column { content() } }
}

@Composable
private fun ProfileDivider() = HorizontalDivider(Modifier.padding(start = 76.dp), color = Mine.colors.line)

/** Рядок профілю як на Android: від 72 dp, значок у колі 44 dp, назва 18 sp, підпис 15 sp. */
@Composable
private fun ProfileRow(icon: org.jetbrains.compose.resources.DrawableResource, label: String, value: String?, chevron: Boolean = true, onClick: () -> Unit) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).background(m.accentTone, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(24.dp), tint = m.link)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Medium, color = m.text)
            value?.let { Text(it, fontSize = 15.sp, lineHeight = 20.sp, color = m.textTertiary, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
        if (chevron) Icon(painterResource(Res.drawable.ic_redesign_chevron_right), null, Modifier.size(24.dp), tint = m.textTertiary)
    }
}

/** Вебадмінка (залишки мережі, співробітники, журнал) — той самий вхід, що й у застосунку. */
const val ADMIN_URL = "https://nikifor3663636.github.io/chudoskan/stock/"

/**
 * Анкети й колектив веде лише адмін мережі (рішення власника 04.12).
 * Адмін магазину підключає «ЧудоСкан Друк» і скидає паролі свого магазину ([resetsPasswords]).
 */
fun managesStaff(e: ua.chudo.shared.auth.Employee): Boolean = e.superAdmin

/** Тимчасовий пароль за запитом «Забули пароль?»: адмін магазину — своєму магазину (з 07.12), адмін мережі — будь-кому. */
fun resetsPasswords(e: ua.chudo.shared.auth.Employee): Boolean = e.admin || e.superAdmin

/** Порожній список «Запити на пароль» адміна магазину (той самий текст, що на Android). */
const val NO_PASSWORD_REQUESTS =
    "Нових запитів немає. Коли співробітник вашого магазину натисне «Забули пароль?» на вході, запит з'явиться тут."
