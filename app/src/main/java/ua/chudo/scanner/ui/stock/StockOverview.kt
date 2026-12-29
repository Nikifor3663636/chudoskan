package ua.chudo.scanner.ui.stock

import androidx.compose.foundation.shape.CircleShape
import ua.chudo.scanner.ui.common.*
import ua.chudo.scanner.data.internet
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.chudo.scanner.R
import ua.chudo.scanner.data.SbStockRow
import ua.chudo.scanner.data.ShopStockInfo
import ua.chudo.scanner.data.StoreDoc
import ua.chudo.scanner.data.StoreItem
import ua.chudo.scanner.ui.theme.Mine
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Порядок магазинів у «Залишки по магазинах»: свій першим, далі магазини свого міста,
 * далі решта — за містом; усередині — за номером ЧО.
 */
fun storeOrder(stores: Map<String, StoreDoc>, own: String?): List<Pair<String, StoreDoc>> {
    val ownCity = own?.let { stores[it]?.city?.trim()?.lowercase() }
    fun num(code: String) = code.toIntOrNull() ?: Int.MAX_VALUE
    return stores.entries.sortedWith(
        compareBy<Map.Entry<String, StoreDoc>> { it.key != own }
            .thenBy { ownCity == null || it.value.city.trim().lowercase() != ownCity }
            .thenBy { it.value.city.trim().lowercase() }
            .thenBy { num(it.key) }.thenBy { it.key },
    ).map { it.key to it.value }
}

/**
 * Які магазини показувати в «Залишки по магазинах»: співробітник і адмін магазину — лише свій;
 * адмін мережі й адмін залишків ([seesAll]) — усі. Свій магазин не прив'язано — порожньо.
 */
fun visibleStores(order: List<Pair<String, StoreDoc>>, own: String?, seesAll: Boolean): List<Pair<String, StoreDoc>> =
    if (seesAll) order else order.filter { it.first == own }

/** Хто бачить залишки всіх магазинів мережі. */
val ua.chudo.scanner.data.Employee.seesAllStores: Boolean get() = superAdmin || stockAdmin

/**
 * Залишки інших магазинів (міста, мережі, «Усі N шт у мережі») — лише адміну мережі й адміну залишків.
 * Співробітник і адмін магазину бачать тільки «У вашому магазині N шт». Фільтр лише в інтерфейсі.
 */
val ua.chudo.scanner.data.Employee.seesNetworkStock: Boolean get() = seesAllStores

/** «Оновлено» — без дати й часу (рішення власника 04.12). */
fun updatedTitle(at: Date?): String {
    at ?: return "Залишки ще не завантажено"
    return "Оновлено"
}

/** «21 870» з нерозривним пробілом. */
fun groupThousands(n: Int): String = String.format(Locale.forLanguageTag("uk"), "%,d", n).replace(',', ' ').replace(' ', ' ')

@Composable
fun StockTitle(shop: String) {
    val m = Mine.colors
    LargeTitle("Залишки", shop.ifBlank { null }, Modifier.padding(top = 12.dp, bottom = 12.dp))
}

/** `.banner.neutral`: лише «Оновлено 01.12» — без часу, кількості товарів і магазинів (рішення власника 04.12). */
@Composable
fun StockBanner(info: ShopStockInfo?, stores: Int, modifier: Modifier = Modifier) {
    val m = Mine.colors
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.fillMaxWidth().background(m.card, shape).padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).background(if (info != null) m.success else m.outline, CircleShape))
        Text(updatedTitle(info?.updatedAt), fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, color = m.text)
    }
}

/** Магазини мережі великими пігулками: свій — «Мій · ЧО 22». Гортаються вбік. */
@Composable
fun StoreChips(stores: List<Pair<String, StoreDoc>>, own: String?, selected: String?, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    val m = Mine.colors
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        stores.forEach { (code, store) ->
            val active = code == selected
            Surface(
                Modifier.height(52.dp).selectable(active, role = Role.Tab, onClick = { onPick(code) }),
                shape = RoundedCornerShape(24.dp), color = if (active) m.accentTone else m.card,
            ) {
                Column(Modifier.padding(horizontal = 14.dp), verticalArrangement = Arrangement.Center) {
                    Text(
                        (if (code == own) "Мій · " else "") + "ЧО $code", fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                        color = if (active) m.link else m.text, maxLines = 1,
                    )
                    if (store.city.isNotBlank()) Text(store.city, fontSize = 12.sp, color = m.textTertiary, maxLines = 1)
                }
            }
        }
    }
}

/** Товар у вибраному магазині: назва, артикул; праворуч ціна (магазину, а без неї — на сайті) і кількість. */
@Composable
fun StoreItemRow(
    item: StoreItem, image: String? = null, price: RowPrice? = null, index: Int = 0, count: Int = 1,
    /** Позначка для пакета цінників; `null` — без неї. */
    check: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) = GroupItem(index, count) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 68.dp)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        check?.invoke()
        Box(
            Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(Color.White, RoundedCornerShape(10.dp)).border(1.dp, m.line, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (image != null) ua.chudo.scanner.ui.common.ProductImage(image, Modifier.fillMaxSize())
            else Icon(painterResource(R.drawable.ic_redesign_package), null, Modifier.size(22.dp), tint = m.textTertiary)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.item.name.ifBlank { item.barcode }, fontSize = 15.sp, lineHeight = 19.5.sp, fontWeight = FontWeight.Medium, color = m.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            ua.chudo.scanner.ui.product.StockBadges(item.item.code, item.item.article, item.barcode, price?.value)
            Text(
                listOf(ua.chudo.scanner.data.cleanArticle(item.item.article).takeIf(String::isNotBlank)?.let { "арт. $it" })
                    .filterNotNull().joinToString(" · "),
                fontSize = 13.sp, color = m.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            price?.let { RowPriceText(it) }
            Text(ua.chudo.scanner.data.stockLabel(item.qty, ua.chudo.scanner.data.StockCounts.visible, ::qtyText), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = m.success)
        }
    }
}

/** Ціна в рядку товару: магазину (1С) або, якщо її немає, — на сайті ([fromSite]); [old] — закреслена звичайна сайту. */
data class RowPrice(val value: Double, val fromSite: Boolean, val old: Double? = null)

/** «1 999 грн», для ціни з сайту — як на сайті й з підписом «на сайті». */
@Composable
fun RowPriceText(price: RowPrice) {
    val m = Mine.colors
    Column(horizontalAlignment = Alignment.End) {
        if (price.fromSite) {
            ua.chudo.scanner.ui.product.SitePrice(price.value, price.old)
            Text("на сайті", fontSize = 11.sp, color = m.textTertiary, maxLines = 1)
        } else Text(highlightPrice(price.value), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = m.text, maxLines = 1)
    }
}

/**
 * Ціна для рядка залишків: магазину (файл цін 1С); немає — свіжа ціна сайту того самого товару (за кодом 1С у фото).
 * Сайт товару не знає — ціна інтернет-магазину з 1С; сайт не відповів — копія сайту на телефоні. `null` — ніде немає.
 */
internal suspend fun rowPrice(app: ua.chudo.scanner.ChudoApp, code: String, article: String, barcode: String = ""): RowPrice? {
    suspend fun <T> opt(read: suspend () -> T): T? = try { read() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
    fun site(p: ua.chudo.scanner.data.InternetPrice) = RowPrice(p.price, fromSite = true, old = p.old)
    if (code.isNotBlank()) opt { app.networkLookup.storePrice(code) }?.let { return RowPrice(it, fromSite = false) }
    val one = ua.chudo.scanner.data.parseOneCArticle(article)
    val marks = ua.chudo.scanner.data.StockMarks
    var answered = false
    if (app.hasInternet()) {
        if (code.isNotBlank()) {
            answered = app.stockMarks.load(code, article, barcode)
            app.stockMarks.found.value[marks.key(code)]?.price.internet()?.let { return site(it) }
        } else if (one.article.isNotEmpty()) {
            val found = opt { app.repository.search(one.article, 10) }
            answered = found != null
            val key = ua.chudo.scanner.data.OfflineGraphql.key(one.article)
            found.orEmpty().firstOrNull { ua.chudo.scanner.data.OfflineGraphql.key(it.article.orEmpty()) == key }?.price.internet()?.let { return site(it) }
        }
    }
    if (!answered) opt { app.siteCatalog.price(listOfNotNull(code, one.photo), one.article) }?.let { return RowPrice(it, fromSite = true) }
    // Товару немає на сайті — ціна інтернет-магазину з 1С.
    if (code.isNotBlank()) opt { app.networkLookup.onlinePrice(code) }?.takeIf { it > 0 }?.let { return RowPrice(it, fromSite = true) }
    return null
}

@Composable
fun StockListMessage(text: String, loading: Boolean = false) {
    val m = Mine.colors
    GroupItem(0, 1) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (loading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = m.accent)
            if (text.isNotEmpty()) Text(text, fontSize = 14.sp, color = m.textSecondary)
        }
    }
}

/** Заголовок розділу `.sec-h` з лінією під ним. */
@Composable
fun StockSection(text: String) {
    val m = Mine.colors
    GroupLabel(text, Modifier.padding(start = 16.dp))
}

@Composable
fun StockLinkRow(@DrawableRes icon: Int, title: String, sub: String, onClick: () -> Unit) = GroupItem(0, 1) {
    GroupRow(title, sub, icon, iconBg = Mine.colors.successTint, iconTint = Mine.colors.success, onClick = onClick)
}

/** «Завантажуємо товари магазину… 3 000». */
internal fun storeLoadingText(loaded: Int): String =
    "Завантажуємо товари магазину…" + if (loaded > 0) " ${groupThousands(loaded)}" else ""
