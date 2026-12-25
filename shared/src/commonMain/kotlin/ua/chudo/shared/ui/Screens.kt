package ua.chudo.shared.ui

import ua.chudo.shared.NativeCover
import ua.chudo.shared.res.ic_redesign_search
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
import ua.chudo.shared.res.ic_redesign_moon
import ua.chudo.shared.res.ic_redesign_sun
import androidx.compose.ui.graphics.graphicsLayer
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
import ua.chudo.shared.res.ic_redesign_sparkles

// ---------- Общие элементы ----------

@Composable
/** Шапка як у прототипі: кругла «Назад» і дії, під ними великий заголовок; [onBack] = null — без «Назад». */
internal fun TopBar(title: String, onBack: ((() -> Unit))?, actions: @Composable () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        ProtoTopBar(onBack) { actions() }
        LargeTitle(title)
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
        Text(money(price.finalPrice), style = if (big) PriceStyle else MaterialTheme.typography.titleMedium, color = if (price.regularPrice > price.finalPrice + 0.001) SiteColors.salePrice else MaterialTheme.colorScheme.primary)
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

/** Рядок товару як `prow` у прототипі: фото 48, назва й наявність, ціна праворуч (стара — закреслена під нею). Обгортка — [GroupItem]. */
@Composable
internal fun ProductCard(p: ProductSummary, own: Double? = null, onClick: () -> Unit) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        ProductPhoto(p.image, 52.dp, article = p.article.orEmpty(), name = p.name)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(p.name, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, color = m.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            RowBadges(p)
            // Знаємо про свій магазин — пишемо про нього; «на сайті» — сірим, щоб не сплутати з магазином.
            val (text, color) = if (own != null) "" to m.textSecondary else when (p.stock) {
                StockStatus.IN_STOCK -> "Є на сайті" to m.textSecondary
                StockStatus.OUT_OF_STOCK -> "Немає онлайн" to m.textSecondary
                StockStatus.UNKNOWN -> (p.article?.let { "арт. $it" } ?: "") to m.textSecondary
            }
            Text(listOfNotNull(p.article?.let { "арт. $it" }.takeIf { own != null || p.stock != StockStatus.UNKNOWN }, text).filter(String::isNotBlank).joinToString(" · "),
                fontSize = 13.sp, lineHeight = 17.sp, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            ShopMark(own)
        }
        val price = p.price
        if (price == null) Text("—", fontSize = 15.sp, color = m.textSecondary)
        else Column(horizontalAlignment = Alignment.End) {
            Text(money(price.finalPrice), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = if (price.regularPrice > price.finalPrice + 0.001) SiteColors.salePrice else m.text, maxLines = 1)
            if (price.regularPrice > price.finalPrice + 0.001) Text(money(price.regularPrice), fontSize = 12.sp, color = m.textSecondary, textDecoration = TextDecoration.LineThrough, maxLines = 1)
        }
    }
}

fun Throwable.uiMessage(): String = when (this) {
    is BlockedException -> "Сайт тимчасово не пускає застосунок. Спробуй пізніше або відкрий товар у браузері."
    is HttpException -> "Помилка сайту ($code). Спробуй ще раз пізніше."
    else -> authMessage()
}

/** Міста для шторки: вибране — першим, далі в порядку з довідника; [filter] — частина назви. */
internal fun regionsForPicker(all: List<ua.chudo.shared.core.Region>, selected: String, filter: String): List<ua.chudo.shared.core.Region> {
    val q = filter.trim()
    return all.filter { q.isEmpty() || it.name.contains(q, ignoreCase = true) }
        .sortedBy { it.code != selected }
}

/** Висота шторки вибору міста — частка екрана. */
internal const val PICKER_HEIGHT = 0.92f

/** Шторка «Місто для наявності»: пошук, великі рядки під палець, вибране — першим і з галочкою. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun RegionPicker(selected: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val graph = LocalGraph.current
    val m = Mine.colors
    var filter by remember { mutableStateOf("") }
    val regions = regionsForPicker(graph.prefs.allRegions, selected, filter)
    NativeCover { androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = m.sheet, contentColor = m.text,
    ) {
        // Шторка майже на весь екран: пошук угорі, знайдені міста одразу під ним — вище клавіатури
        // (у вебі на iPhone застосунок не знає висоти клавіатури, і список унизу шторки вона закривала).
        Column(Modifier.fillMaxWidth().fillMaxHeight(PICKER_HEIGHT).padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            Text("Місто для наявності", Modifier.padding(start = 4.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = m.text)
            Text(
                "Покажемо, в яких магазинах міста товар є за даними сайту.", Modifier.padding(start = 4.dp, top = 4.dp, bottom = 14.dp),
                fontSize = 14.sp, lineHeight = 19.sp, color = m.textSecondary,
            )
            AuthTextInput(filter, { filter = it }, placeholder = "Пошук міста", leading = Res.drawable.ic_redesign_search)
            Spacer(Modifier.height(12.dp))
            if (regions.isEmpty()) {
                Text("Такого міста немає", Modifier.padding(start = 4.dp, top = 8.dp), fontSize = 16.sp, color = m.textSecondary)
            } else {
                val shape = RoundedCornerShape(16.dp)
                LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).clip(shape).background(m.bg, shape).selectableGroup()) {
                    items(regions, key = { it.code }) { r ->
                        val chosen = r.code == selected
                        if (r != regions.first()) HorizontalDivider(Modifier.padding(start = 16.dp), color = m.line)
                        Row(
                            Modifier.fillMaxWidth().selectable(chosen, role = Role.RadioButton) { onPick(r.code) }
                                .heightIn(min = 56.dp).padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                r.name, Modifier.weight(1f), fontSize = 17.sp,
                                fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal, color = if (chosen) m.accent else m.text,
                            )
                            if (chosen) Icon(painterResource(Res.drawable.ic_redesign_check), "Вибрано", Modifier.size(22.dp), tint = m.accent)
                        }
                    }
                }
            }
        }
    } }
}

@Composable
internal fun HistoryRow(h: HistoryItem, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(onClick = onClick).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
        ProductPhoto(h.image, 48.dp, article = h.article.orEmpty(), name = h.name, radius = 8.dp)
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

/** Тема одним дотиком: зараз темна — стане світла, і навпаки (з «як у системі» — протилежна до того, що видно). */
fun nextTheme(darkNow: Boolean): ThemePreference = if (darkNow) ThemePreference.LIGHT else ThemePreference.DARK

/** Кругла кнопка теми праворуч від заголовка: місяць — увімкнути темну, сонце — світлу; значок повертається при зміні. */
@Composable
private fun ThemeToggle(dark: Boolean, onClick: () -> Unit) {
    val m = Mine.colors
    val turn by androidx.compose.animation.core.animateFloatAsState(if (dark) 180f else 0f, androidx.compose.animation.core.tween(350), label = "theme")
    Surface(onClick = onClick, modifier = Modifier.size(48.dp), shape = CircleShape, color = m.card) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painterResource(if (dark) Res.drawable.ic_redesign_sun else Res.drawable.ic_redesign_moon),
                if (dark) "Світла тема" else "Темна тема",
                Modifier.size(24.dp).graphicsLayer { rotationZ = turn }, tint = m.text,
            )
        }
    }
}

@Composable
fun ProfileScreen(employee: Employee, nav: Navigator) {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    var changePassword by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }
    var editName by remember { mutableStateOf(false) }
    val m = Mine.colors
    Column(
        Modifier.fillMaxSize().background(m.bg).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            LargeTitle("Профіль", modifier = Modifier.weight(1f), inset = 0.dp)
            ThemeToggle(m.dark) { graph.prefs.setTheme(nextTheme(m.dark)) }
        }
        // Хто я: ініціали в помаранчевому колі, ім'я, посада й телефон; натискання — змінити ім'я.
        val shop = employee.shop.ifBlank { graph.prefs.allRegions.firstOrNull { it.code == employee.region }?.name.orEmpty() }
        GroupCard(Modifier.padding(top = 12.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable(onClickLabel = "Змінити ім’я") { editName = true }.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(56.dp).background(m.accent, CircleShape), contentAlignment = Alignment.Center) {
                    Text(initials(employee.name), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = m.onAccent)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(employee.name, fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold, color = m.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(roleLine(employee), maskPhone(formatPhone(employee.phone)).takeIf { employee.phone.isNotBlank() }).joinToString(" · "),
                        fontSize = 14.sp, lineHeight = 19.sp, color = m.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    if (shop.isNotBlank()) Text(shop, fontSize = 14.sp, lineHeight = 19.sp, color = m.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                RowChevron()
            }
        }
        GroupLabel("Робота")
        GroupCard {
            GroupRow("Історія операцій", "Друк, замовлення, скани", Res.drawable.ic_redesign_history) { nav.go(Screen.History) }
            GroupDivider()
            GroupRow("Принтери", "Підключити й налаштувати", Res.drawable.ic_redesign_printer) { nav.go(Screen.Printers) }
            GroupDivider()
            GroupRow("Колектив магазину", "Хто працює в магазині й на якій посаді", Res.drawable.ic_redesign_users) { nav.go(Screen.Team) }
        }
        // Адміністрування: мережа — у вебадмінці; анкети — адмін мережі (з 04.12); паролі свого магазину — адмін магазину (з 07.12).
        val adminRows = buildList<Triple<String, String, () -> Unit>> {
            if (employee.superAdmin) add(Triple("Адміністрування мережі", "Магазини, співробітники") { openUrl(ADMIN_URL) })
            if (managesStaff(employee) && graph.auth.isSupabase) add(Triple("Мій магазин", "Співробітники, запити") { nav.go(Screen.MyShop) })
            else if (resetsPasswords(employee) && graph.auth.isSupabase) add(Triple("Запити на пароль", "Скинути пароль співробітнику магазину") { nav.go(Screen.MyShop) })
        }
        if (adminRows.isNotEmpty()) {
            GroupLabel("Мій магазин")
            GroupCard {
                adminRows.forEachIndexed { i, (t, s, go) ->
                    if (i > 0) GroupDivider()
                    GroupRow(t, s, Res.drawable.ic_redesign_users, iconBg = m.successTint, iconTint = m.success, onClick = go)
                }
            }
        }
        GroupLabel("Застосунок")
        GroupCard {
            GroupRow("Що нового", "Зміни в застосунку", Res.drawable.ic_redesign_sparkles) { nav.go(Screen.Changes) }
            GroupDivider()
            GroupRow("Сканер і офлайн", "Звук, вібрація, залишки без інтернету", Res.drawable.ic_redesign_settings, iconBg = m.infoTint, iconTint = m.info) { nav.go(Screen.ScannerSettings) }
            GroupDivider()
            GroupRow("Змінити пароль", null, Res.drawable.ic_redesign_lock, iconBg = m.infoTint, iconTint = m.info) { changePassword = true }
            // Веб-застосунок на iPhone: прив'язка телефону ключем входу (Face ID).
            if (graph.deviceKey.supported && graph.auth.isSupabase) {
                val key by graph.deviceKey.state.collectAsStateWithLifecycle()
                LaunchedEffect(employee.uid) { graph.deviceKey.check(employee.uid) }
                GroupDivider()
                GroupRow("Прив'язка телефону (${ua.chudo.shared.biometricName})", key.summary(), Res.drawable.ic_redesign_lock, iconBg = m.infoTint, iconTint = m.info) { nav.go(Screen.DeviceKey) }
            }
            GroupDivider()
            GroupRow("Перевірити оновлення", "Версія $APP_VERSION", Res.drawable.ic_redesign_download, iconBg = m.infoTint, iconTint = m.info, onClick = {
                // Веб оновлюється сам: перезавантажуємо сторінку, щоб узяти останню версію.
                message = "У вас остання версія."
                reloadApp()
            }, trailing = {})
        }
        message?.let { Text(it, Modifier.padding(top = 12.dp, start = 16.dp), fontSize = 15.sp, color = m.textSecondary) }
        // «Вийти» — окремо й унизу, щоб не натиснути випадково.
        ProtoButton("Вийти", { confirmLogout = true }, Modifier.padding(top = 18.dp), bg = m.card, color = m.logout)
        Text(
            "ЧудоСкан $APP_VERSION · магазин і місто змінює адміністратор", Modifier.fillMaxWidth().padding(top = 10.dp),
            fontSize = 13.sp, color = m.textSecondary, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        CopyrightText(Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp, bottom = 24.dp))
    }
    if (editName) {
        var name by remember { mutableStateOf(employee.name) }
        var error by remember { mutableStateOf<String?>(null) }
        NativeCover { AlertDialog(
            onDismissRequest = { editName = false },
            title = { Text("Ім'я та прізвище") },
            text = {
                Column {
                    AuthTextInput(name, { name = it }, placeholder = "Андрій Коваль")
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
        ) }
    }
    if (changePassword) {
        var current by remember { mutableStateOf("") }
        var new by remember { mutableStateOf("") }
        var repeat by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        var busy by remember { mutableStateOf(false) }
        NativeCover { AlertDialog(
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
        ) }
    }
    if (confirmLogout) {
        NativeCover { AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("Вийти з акаунта?") },
            text = { Text(formatPhone(employee.phone)) },
            confirmButton = { TextButton(onClick = { confirmLogout = false; graph.auth.signOut() }) { Text("Вийти") } },
            dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text("Скасувати") } },
        ) }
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
