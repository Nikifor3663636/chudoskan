package ua.chudo.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.produceState
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.auth.HighlightSort
import ua.chudo.shared.auth.PriceRange
import ua.chudo.shared.auth.ProductHighlight
import ua.chudo.shared.data.LookupResult
import ua.chudo.shared.res.Res
import androidx.compose.foundation.lazy.itemsIndexed
import ua.chudo.shared.res.ic_redesign_chevron_left
import ua.chudo.shared.res.ic_redesign_package
import ua.chudo.shared.res.ic_redesign_package_search

/** Скільки записів у сторінці «Новинок» (як ProductHighlights.PAGE_SIZE на Android). */
private const val PAGE_SIZE = 50

/**
 * «Новинки» або «Акції» — окремі екрани, як на Android 3.3.28: шапка з назвою, поле пошуку-пігулка,
 * рядки товарів (новинки) або картки акцій із таблиці мережі.
 */
@Composable
internal fun HighlightsScreen(nav: Navigator, kind: String = "new") {
    val m = Mine.colors
    val promo = kind == "promo"
    Column(Modifier.fillMaxSize().background(m.bg).safeDrawingPadding()) {
        HighlightsHeader(if (promo) "Акції" else "Новинки") { nav.back() }
        if (promo) PromoList(nav) else NewProductsList(nav)
    }
}

@Composable
private fun NewProductsList(nav: Navigator) {
    val graph = LocalGraph.current
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(HighlightSort.POPULAR) }
    var priceFrom by rememberSaveable { mutableStateOf<Int?>(null) }
    var priceTo by rememberSaveable { mutableStateOf<Int?>(null) }
    val price = PriceRange(priceFrom, priceTo)
    var priceOpen by remember { mutableStateOf(false) }
    var prices by remember { mutableStateOf<IntRange?>(null) }
    var rows by remember { mutableStateOf(emptyList<ProductHighlight>()) }
    var openProduct by remember { mutableStateOf<ProductHighlight?>(null) }
    var loading by remember { mutableStateOf(true) }
    var failure by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var offset by remember { mutableIntStateOf(0) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(attempt) {
        // Немає зв'язку або сервер ще без цін — чипа «Ціна» просто не буде.
        try { prices = graph.auth.highlightPrices("new") } catch (e: CancellationException) { throw e } catch (_: Exception) {}
    }

    LaunchedEffect(query, sort, price, offset, attempt) {
        if (offset == 0) {
            rows = emptyList()
            more = false
        }
        loading = true
        failure = false
        try {
            if (offset == 0 && query.isNotBlank()) delay(250)
            val page = graph.auth.highlightPage("new", query.trim(), offset, sort, price)
            rows = (rows + page).distinct()
            more = page.size == PAGE_SIZE
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failure = true
        } finally {
            loading = false
        }
    }

    LaunchedEffect(openProduct) {
        val row = openProduct ?: return@LaunchedEffect
        val code = row.article.ifBlank { row.barcode }
        ProductBrowse.ofCodes(rows.map { it.article.ifBlank { it.barcode } })
        val result = try {
            graph.repo.lookup(code)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        openProduct = null
        if (result is LookupResult.Single) nav.go(Screen.Product(result.urlKey, row.barcode.ifBlank { null }, code))
        else nav.go(Screen.Results(code))
    }

    if (priceOpen) prices?.let { all ->
        PriceSheet(all, price, sort, onApply = { p, order -> priceFrom = p.from; priceTo = p.to; sort = order ?: sort.takeUnless { it.byPrice } ?: HighlightSort.POPULAR; offset = 0; priceOpen = false }, onDismiss = { priceOpen = false })
    }

    val own = rememberShopStock(rows.map { it.article })
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Box(Modifier.padding(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 12.dp)) {
                MineSearchField(query, { query = it; offset = 0 }, "Назва, штрихкод або артикул", onSubmit = {})
            }
        }
        item {
            // Чипи гортаються вбік: на вузькому екрані й з великим шрифтом назви не обрізаються.
            androidx.compose.foundation.lazy.LazyRow(
                Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
            ) {
                items(HighlightSort.entries.filter { !it.byPrice }) { ProtoChip(it.title, it == sort, { sort = it; offset = 0 }) }
                if (prices != null) item { ProtoChip(ua.chudo.shared.auth.priceChipLabel(price, sort), !price.any || sort.byPrice, { priceOpen = true }) }
            }
        }
        if (failure && rows.isEmpty()) item {
            HighlightState("Не вдалося завантажити список.") { TextButton({ attempt++ }) { Text("Повторити") } }
        } else if (!loading && rows.isEmpty()) item {
            HighlightState(if (query.isNotBlank()) "За цим запитом товарів немає." else "Активних новинок поки немає.")
        }

        // Одразу відкриваємо картку товару, без проміжного вікна.
        // Новинки — великими плитками по дві в ряд (на прохання власника).
        items(newGridRows(rows)) { pair ->
            Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { row -> NewTile(row, own[ua.chudo.shared.data.stockArticleKey(row.article)], Modifier.weight(1f)) { if (openProduct == null) openProduct = row } }
                if (pair.size == 1) Box(Modifier.weight(1f))
            }
        }
        if (loading) item { HighlightLoading() }
        if (failure && rows.isNotEmpty()) item {
            Text("Не вдалося завантажити наступні товари.", Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
        if (more && !loading) item {
            TextButton({ offset = rows.size }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Показати ще") }
        }
    }

}

/** Заголовок як M3 Top App Bar: «Назад» 48 dp і назва — «Новинки» або «Акції», без перемикача між ними. */
@Composable
internal fun HighlightsHeader(title: String, onBack: () -> Unit) {
    Column(Modifier.padding(bottom = 10.dp)) {
        ProtoTopBar(onBack = onBack)
        LargeTitle(title)
    }
}

@Composable
private fun HighlightProductRow(product: ProductHighlight, onClick: () -> Unit) {
    val m = Mine.colors
    val codes = listOfNotNull(
        product.article.takeIf { it.isNotBlank() }?.let { "арт. $it" },
        product.barcode.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    // Фото — із сайту за артикулом / штрихкодом / назвою (кеш спільний із «Залишками»).
    val graph = LocalGraph.current
    val image by produceState(graph.images.cached(product.barcode, product.article, product.name), product.barcode, product.article) {
        value = graph.images.image(product.barcode, product.article, product.name)
    }
    HighlightListRow(product.name, codes, Res.drawable.ic_redesign_package, onClick, image) {
        // «Новинка» — зелена мітка, як на сайті й у картці товару.
        CardLabels(listOf(ua.chudo.shared.data.CardLabel.NEW))
    }
}

@Composable
private fun HighlightListRow(title: String, detail: String, icon: DrawableResource, onClick: () -> Unit, image: String? = null, trailing: @Composable () -> Unit) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val shape = RoundedCornerShape(10.dp)
        Box(Modifier.size(52.dp).background(m.surface, shape).border(1.dp, m.line, shape), contentAlignment = Alignment.Center) {
            if (image != null) coil3.compose.AsyncImage(image, null, Modifier.fillMaxSize().clip(shape).background(androidx.compose.ui.graphics.Color.White).padding(4.dp), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
            else Icon(painterResource(icon), null, Modifier.size(22.dp), tint = m.textTertiary)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 15.sp, lineHeight = 19.5.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, color = m.text)
            if (detail.isNotBlank()) Text(detail, fontSize = 13.sp, color = m.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

@Composable
internal fun HighlightBadge(label: String, background: Color, color: Color) {
    Box(Modifier.height(22.dp).background(background, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun HighlightLoading() {
    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(24.dp), color = Mine.colors.accent, strokeWidth = 2.dp)
    }
}

/** Порожній стан / помилка: по центру вільного місця під пошуком, крупний текст. */
@Composable
internal fun LazyItemScope.HighlightState(message: String, action: @Composable () -> Unit = {}) {
    val m = Mine.colors
    Column(
        Modifier.fillMaxWidth().fillParentMaxHeight(0.7f).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Box(Modifier.size(80.dp).background(m.surface, CircleShape).border(1.dp, m.line, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(Res.drawable.ic_redesign_package_search), null, Modifier.size(36.dp), tint = m.textSecondary)
        }
        Text(message, fontSize = 19.sp, lineHeight = 25.sp, fontWeight = FontWeight.Medium, color = m.textSecondary, textAlign = TextAlign.Center)
        action()
    }
}

/** Новинки — по дві в ряд. */
fun <T> newGridRows(rows: List<T>): List<List<T>> = rows.chunked(2)

/** Велика плитка новинки: квадратне фото, назва до двох рядків, артикул, ціна, мітки «NEW» і знижки. */
@Composable
private fun NewTile(product: ProductHighlight, own: Double?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val m = Mine.colors
    Column(
        modifier.clip(RoundedCornerShape(20.dp)).background(m.card).clickable(onClick = onClick).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
            ProductPhoto(null, maxWidth, barcode = product.barcode, article = product.article, name = product.name, radius = 14.dp)
            Box(Modifier.align(Alignment.TopStart).padding(6.dp)) { CardLabels(listOf(ua.chudo.shared.data.CardLabel.NEW), discount = product.discount) }
        }
        Text(
            product.name, Modifier.heightIn(min = 42.dp), fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold,
            color = m.text, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        product.article.takeIf { it.isNotBlank() }?.let {
            Text("арт. $it", fontSize = 14.sp, color = m.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        TilePrice(product)
        ShopMark(own)
    }
}

/** Ціна на плитці, як на сайті: стара закреслена над новою червоною. Місце під стару є завжди, щоб ціни в ряду стояли рівно. */
@Composable
private fun TilePrice(product: ProductHighlight) {
    val now = product.sitePrice ?: return
    val old = product.oldPrice
    Column {
        Text(
            old?.let { "${ua.chudo.shared.print.PriceFormat.tag(it).first} грн" }.orEmpty(), fontSize = 13.sp, lineHeight = 17.sp, color = Mine.colors.textSecondary,
            textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough, maxLines = 1,
        )
        Text(
            "${ua.chudo.shared.print.PriceFormat.tag(now).first} грн", fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.ExtraBold,
            color = if (old != null) SiteColors.salePrice else Mine.colors.text, maxLines = 1,
        )
    }
}
