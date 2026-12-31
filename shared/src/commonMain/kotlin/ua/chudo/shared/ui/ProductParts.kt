package ua.chudo.shared.ui

import ua.chudo.shared.NativeCover
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalClipboardManager
import ua.chudo.shared.copyOnTap
import ua.chudo.shared.nativeTextInputs
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.core.ProductDetails
import ua.chudo.shared.core.ShopAvailability
import ua.chudo.shared.core.StockStatus
import ua.chudo.shared.data.NetAvailability
import ua.chudo.shared.data.NetworkAvailability
import ua.chudo.shared.data.StockLevel
import ua.chudo.shared.data.stockLevel
import ua.chudo.shared.print.PriceFormat
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_chevron_down
import ua.chudo.shared.res.ic_redesign_image
import ua.chudo.shared.res.ic_redesign_package
import ua.chudo.shared.res.ic_redesign_printer
import ua.chudo.shared.res.ic_redesign_shopping_cart
import ua.chudo.shared.res.ic_redesign_x
import ua.chudo.shared.res.ic_redesign_copy
import ua.chudo.shared.res.ic_redesign_zoom_in

// Частини картки товару — 1:1 з Android 3.3.28 (ui/product/ProductScreen.kt).

/** Ціна в картці, як на Android: «649 грн», копійки лише якщо є. */
fun productPrice(price: Double): String = PriceFormat.tag(price).let { (whole, kop) -> if (kop == "00") "$whole грн" else "$whole,$kop грн" }

/**
 * Що показуємо під назвою товару: лише «Арт. 10954». Код 1С (BOC…) і штрихкод — тільки на цінниках.
 * [barcode] і [code1C] лишаються в підписі, щоб не міняти виклики.
 */
@Suppress("UNUSED_PARAMETER")
fun productCodes(article: String?, barcode: String?, code1C: String?): List<String> = listOfNotNull(
    article?.let { ua.chudo.shared.data.cleanArticle(it) }?.takeIf(String::isNotBlank)?.let { "Арт. $it" },
)

/** «12 товарів» — заголовок списку результатів, як на Android. */
fun goodsCount(n: Int): String = "$n " + goodsWord(n)

/** Акція з бази: «Акція діє до … включно» і акційна ціна, якщо вона інша, ніж на сайті. */
fun promoLines(endsOn: String?, promoPrice: Double?, sitePrice: Double?): List<String> = listOfNotNull(
    endsOn?.takeIf(String::isNotBlank)?.let { "Акція діє до $it включно" },
    promoPrice?.takeIf { it != sitePrice }?.let { "Акція · ${productPrice(it)}" },
)

/** Магазини міста: свій — першим, далі ті, де є, потім решта. */
fun shopsOrdered(shops: List<ShopAvailability>, myShop: String): Pair<List<ShopAvailability>, Set<ShopAvailability>> {
    val mine = shops.filter { it.address.equals(myShop, ignoreCase = true) }
    return (mine + shops.filterNot { it in mine }.sortedByDescending { it.available }) to mine.toSet()
}

/** Тонка смужка вгорі: на екрані вже збережене, а сайт іще відповідає. Швидка відповідь — смужки не видно взагалі. */
@Composable
internal fun RefreshLine(active: Boolean, modifier: Modifier = Modifier) {
    var visible by androidx.compose.runtime.remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(active) {
        visible = false
        if (active) { kotlinx.coroutines.delay(400); visible = true }
    }
    if (visible) androidx.compose.material3.LinearProgressIndicator(modifier.fillMaxWidth().height(2.dp), color = Mine.colors.accent)
}

/** Показано збережене, а оновити з сайту не вдалося. */
@Composable
internal fun StaleNote(text: String, onRetry: () -> Unit) {
    val m = Mine.colors
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), fontSize = 13.sp, color = m.textSecondary)
        Text("Повторити", Modifier.clickable(onClick = onRetry).padding(8.dp), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = m.link)
    }
}

/** Галерея на всю ширину 250 dp, гортання, крапки, мітки сайту й «−N%»; тап — фото на весь екран. */
@Composable
internal fun ProductGallery(
    images: List<String>, discount: Double, labels: List<ua.chudo.shared.data.CardLabel>,
    exclusive: Boolean = false, promo: ua.chudo.shared.data.BrandPromo? = null, preorder: Boolean = false,
    /** Мале фото зі списку, з якого відкрили картку: воно вже завантажене — видно, поки вантажиться велике. */
    preview: String? = null,
) {
    val m = Mine.colors
    val context = coil3.compose.LocalPlatformContext.current
    Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp).fillMaxWidth().height(260.dp).clip(RoundedCornerShape(20.dp)).background(Color.White)) {
        if (images.isEmpty()) {
            Icon(painterResource(Res.drawable.ic_redesign_image), null, Modifier.align(Alignment.Center).size(28.dp), tint = m.textTertiary)
        } else {
            val pager = rememberPagerState { images.size }
            var fullScreenPage by rememberSaveable { mutableStateOf<Int?>(null) }
            fullScreenPage?.takeIf { it in images.indices }?.let { index -> PhotoViewer(images, index) { fullScreenPage = null } }
            HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                Box(Modifier.fillMaxSize().clickable(onClickLabel = "Відкрити фото") { fullScreenPage = page }, contentAlignment = Alignment.Center) {
                    // Фото цілком на всю висоту блоку (раніше — квадрат 230 dp посередині).
                    val photo = androidx.compose.runtime.remember(images[page], preview) {
                        coil3.request.ImageRequest.Builder(context).data(images[page])
                            .apply { if (page == 0) placeholderMemoryCacheKey(preview) }.build()
                    }
                    AsyncImage(photo, null, Modifier.fillMaxSize().background(Color.White).padding(10.dp), contentScale = ContentScale.Fit)
                }
            }
            if (images.size > 1) Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(images.size) { i -> Box(Modifier.size(6.dp).background(if (i == pager.currentPage) m.text else m.outline, CircleShape)) }
            }
        }
        // Мітки як на сайті («Новинка», «Хіт», «Акція») і відсоток знижки.
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            CardLabels(labels, discount = discount, exclusive = exclusive, promo = promo, preorder = preorder)
        }
    }
}

/** У скільки разів «Збільшити» на фото на весь екран. */
internal const val ZOOM = 2f

/** Зсув збільшеного у [zoom] разів фото: не далі його країв (видно лише фото, без порожнечі). */
internal fun photoPan(want: androidx.compose.ui.geometry.Offset, width: Float, height: Float, zoom: Float): androidx.compose.ui.geometry.Offset {
    val maxX = (width * (zoom - 1) / 2).coerceAtLeast(0f)
    val maxY = (height * (zoom - 1) / 2).coerceAtLeast(0f)
    return androidx.compose.ui.geometry.Offset(want.x.coerceIn(-maxX, maxX), want.y.coerceIn(-maxY, maxY))
}

/** Фото на весь екран: «1 з 8», збільшення, мініатюри внизу. */
@Composable
private fun PhotoViewer(images: List<String>, index: Int, onClose: () -> Unit) {
    val pager = rememberPagerState(initialPage = index) { images.size }
    val scope = rememberCoroutineScope()
    var zoom by rememberSaveable(pager.currentPage) { mutableStateOf(false) }
    NativeCover { Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color(0xFF0C0D0F)).safeDrawingPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
            ) {
                GalleryButton(Res.drawable.ic_redesign_x, "Закрити фото", onClose)
                Text("${pager.currentPage + 1} з ${images.size}", color = Color.White, fontSize = 14.sp)
                GalleryButton(Res.drawable.ic_redesign_zoom_in, if (zoom) "Зменшити" else "Збільшити", { zoom = !zoom }, zoom)
            }
            // Фото цілком на весь вільний простір екрана; «Збільшити» — удвічі, і збільшене фото можна рухати пальцем
            // (тоді гортання вимкнене, щоб рух не перемикав фото).
            HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f), userScrollEnabled = !zoom) { page ->
                var pan by androidx.compose.runtime.remember(page, zoom) { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
                Box(
                    Modifier.fillMaxSize().clipToBounds()
                        .then(if (zoom) Modifier.pointerInput(page) {
                            detectDragGestures { _, d -> pan = photoPan(pan + d, size.width.toFloat(), size.height.toFloat(), ZOOM) }
                        } else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        images[page], null,
                        Modifier.fillMaxSize().padding(12.dp).graphicsLayer {
                            val s = if (zoom) ZOOM else 1f
                            scaleX = s; scaleY = s
                            translationX = pan.x; translationY = pan.y
                        },
                        contentScale = ContentScale.Fit,
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 34.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                images.forEachIndexed { page, url ->
                    val shape = RoundedCornerShape(12.dp)
                    Box(
                        Modifier.size(56.dp).clip(shape).clickable(onClickLabel = "Фото ${page + 1}") { scope.launch { pager.animateScrollToPage(page) } }
                            .border(2.dp, if (page == pager.currentPage) Color.White else Color.Transparent, shape),
                    ) { AsyncImage(url, null, Modifier.fillMaxSize().background(Color.White).padding(4.dp), contentScale = ContentScale.Fit) }
                }
            }
        }
    } }
}

@Composable
private fun GalleryButton(icon: DrawableResource, label: String, onClick: () -> Unit, active: Boolean = false) {
    Surface(
        onClick = onClick, modifier = Modifier.size(44.dp), shape = CircleShape,
        color = if (active) Color.White else Color(0x9914161A),
        contentColor = if (active) Color(0xFF111111) else Color.White,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
    ) { Box(contentAlignment = Alignment.Center) { Icon(painterResource(icon), label, Modifier.size(20.dp)) } }
}

/** Коди для звірки товару; тап — скопіювати. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProductCodes(article: String?) {
    // Лише артикул: штрихкод і код 1С (BOC…) на картці не показуємо (рішення власника 23.12); дотик копіює.
    val values = listOfNotNull(
        article?.let { ua.chudo.shared.data.cleanArticle(it) }?.takeIf(String::isNotBlank)?.let { "Арт." to it },
    )
    if (values.isEmpty()) return
    @Suppress("DEPRECATION") val clipboard = LocalClipboardManager.current
    // Як у прототипі: пігулки з кодом і значком «копіювати»; великі — під палець, переносяться на новий рядок.
    FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        values.forEach { (label, value) ->
            Row(
                Modifier.heightIn(min = 44.dp).clip(Mine.pillShape).background(Mine.colors.card).copyOnTap(value).clickable(onClickLabel = "Скопіювати $label") { if (!nativeTextInputs) clipboard.setText(AnnotatedString(value)) }.padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(codeChipText(label, value), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Mine.colors.text)
                Icon(painterResource(Res.drawable.ic_redesign_copy), null, Modifier.size(18.dp), tint = Mine.colors.textTertiary)
            }
        }
    }
}

@Composable
internal fun ProductPrice(p: ProductDetails, siteLabel: Boolean = false) {
    val m = Mine.colors
    val price = p.price
    val top = if (siteLabel) 2.dp else 14.dp
    // Є ціна магазину — підписуємо, що велика ціна з інтернет-магазину.
    if (siteLabel) Text("Інтернет-магазин", Modifier.padding(top = 14.dp), fontSize = 12.sp, color = m.textTertiary)
    if (price == null) { Text("Ціна недоступна", Modifier.padding(top = top), fontSize = 16.sp, color = m.textSecondary); return }
    Row(Modifier.fillMaxWidth().padding(top = top), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(productPrice(price.finalPrice), Modifier.alignByBaseline(), style = PriceStyle, color = m.text)
        if (price.regularPrice > price.finalPrice) {
            Text(productPrice(price.regularPrice), Modifier.alignByBaseline(), fontSize = 16.sp, color = m.textTertiary, textDecoration = TextDecoration.LineThrough)
            Text("−${productPrice(price.regularPrice - price.finalPrice)}", Modifier.alignByBaseline(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = m.onDanger)
        }
    }
}

/** Ціна магазину для рядка списку пошуку за кодом 1С: «149 грн»; поки вантажиться або ціни немає — нічого. */
@Composable
internal fun StorePriceTag(code1C: String?, modifier: Modifier = Modifier) {
    rememberStorePrice(code1C)?.let { Text(productPrice(it), modifier, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Mine.colors.text) }
}

/** Ціна магазину за кодом 1С (BOC…), щойно прочиталась; немає в сьогоднішньому файлі цін — нічого. */
@Composable
internal fun rememberStorePrice(code1C: String?): Double? {
    val graph = LocalGraph.current
    val price by androidx.compose.runtime.produceState<Double?>(null, code1C) {
        value = code1C?.trim()?.ifEmpty { null }?.let { c -> optional { graph.stock.storePrice(c) } }
    }
    return price
}

/** «У магазині 1 999 грн» за кодом 1С — у картці після скану й у результаті скану. */
@Composable
internal fun StorePriceFor(code1C: String?, site: Double?) {
    rememberStorePrice(code1C)?.let { StorePrice(it, site) }
}

/** Розмір двох цін поруч: однаковий для обох, довша ціна — дрібніше, щоб вмістилась у половину картки. */
internal fun pairPriceSize(store: String, online: String): Int = when (maxOf(store.length, online.length)) {
    in 0..8 -> 28
    in 9..10 -> 24
    else -> 20
}

/** Дві ціни поруч (рішення власника 23.12): ліворуч — магазин, праворуч — інтернет-магазин; одна — на всю ширину. */
@Composable
internal fun BothPrices(store: Double?, online: Double?, modifier: Modifier = Modifier, regular: Double? = null) {
    val m = Mine.colors
    // Звичайна ціна сайту вища — акція: ціна червона, звичайна закреслена, як на сайті.
    val old = regular?.takeIf { online != null && it > online + 0.001 }?.let(::productPrice)
    if (store != null && online != null) {
        val left = productPrice(store)
        val right = productPrice(online)
        val size = pairPriceSize(left, right)
        Row(modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), verticalAlignment = Alignment.Top) {
            PriceCell("Ціна в магазині", left, size, FontWeight.ExtraBold, Modifier.weight(1f).padding(end = 12.dp))
            Box(Modifier.width(1.dp).fillMaxHeight().background(m.line))
            PriceCell("Інтернет-магазин", right, size, FontWeight.Bold, Modifier.weight(1f).padding(start = 16.dp), old)
        }
    } else if (store != null) PriceCell("Ціна в магазині", productPrice(store), 34, FontWeight.ExtraBold, modifier)
    else if (online != null) PriceCell("Інтернет-магазин", productPrice(online), 34, FontWeight.ExtraBold, modifier, old)
}

@Composable
private fun PriceCell(label: String, price: String, size: Int, weight: FontWeight, modifier: Modifier, old: String? = null) {
    Column(modifier) {
        Text(label, fontSize = 13.sp, color = Mine.colors.textSecondary)
        Text(price, Modifier.padding(top = 2.dp), fontSize = size.sp, lineHeight = (size + 6).sp, fontWeight = weight, color = if (old != null) SiteColors.salePrice else Mine.colors.text)
        if (old != null) Text(old, fontSize = 14.sp, lineHeight = 18.sp, color = Mine.colors.textTertiary, textDecoration = TextDecoration.LineThrough)
    }
}

/** Ціна магазину (роздрібна 1С) під ціною сайту; інша, ніж на сайті, — з позначкою. Як на Android. */
@Composable
internal fun StorePrice(price: Double, site: Double?) {
    val m = Mine.colors
    Text("Ціна в магазині", Modifier.padding(top = 10.dp), fontSize = 13.sp, color = m.textSecondary)
    Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(productPrice(price), Modifier.alignByBaseline(), fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.ExtraBold, color = m.text)
        if (site != null && kotlin.math.abs(site - price) >= 0.01) {
            Text("інша, ніж на сайті", Modifier.alignByBaseline(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = m.onDanger)
        }
    }
}

/** Картка блоку наявності: 16 dp, відступи з боків — як у решти карток. */
@Composable
private fun StockCard(content: @Composable RowScope.() -> Unit) {
    val m = Mine.colors
    Surface(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp), shape = RoundedCornerShape(16.dp), color = m.card, contentColor = m.text) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

/** Без залишків 1С — наявність за даними сайту, як на Android. */
@Composable
internal fun SiteAvailability(stock: StockStatus) {
    val m = Mine.colors
    val label = when (stock) {
        StockStatus.IN_STOCK -> "В наявності"
        StockStatus.OUT_OF_STOCK -> "Немає в наявності"
        StockStatus.UNKNOWN -> "Наявність уточнюйте"
    }
    val (tone, ink) = when (stock) {
        StockStatus.IN_STOCK -> m.successTint to m.success
        StockStatus.OUT_OF_STOCK -> m.surface to m.textTertiary
        StockStatus.UNKNOWN -> m.warningTint to m.warningText
    }
    StockCard {
        Box(Modifier.size(56.dp).background(tone, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
            Icon(painterResource(Res.drawable.ic_redesign_package), null, Modifier.size(26.dp), tint = ink)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("За даними сайту", fontSize = 13.sp, color = m.textTertiary)
            Text(label, style = MaterialTheme.typography.titleMedium, color = m.text)
        }
    }
}

/** Немає у своєму магазині, але є на сайті — дві колонки, як у цін: ліворуч магазин, праворуч інтернет-магазин. */
@Composable
private fun OnlyOnlineCard(online: Double?, regular: Double?) {
    val m = Mine.colors
    val old = regular?.takeIf { online != null && it > online + 0.001 }?.let(::productPrice)
    StockCard {
        Row(Modifier.fillMaxWidth().height(androidx.compose.foundation.layout.IntrinsicSize.Min), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("У вашому магазині", fontSize = 13.sp, color = m.textSecondary)
                Text(ownStockText(StockLevel.NONE), Modifier.padding(top = 2.dp), fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = m.textSecondary)
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(m.line))
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                if (online != null) PriceCell("Інтернет-магазин", productPrice(online), pairPriceSize("", productPrice(online)), FontWeight.Bold, Modifier, old)
                else Text("Інтернет-магазин", fontSize = 13.sp, color = m.textSecondary)
                Text(ownStockText(StockLevel.OK), Modifier.padding(top = 2.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = m.success)
            }
        }
    }
}

/** «У вашому магазині»: число в кольоровому квадраті й підказка. */
@Composable
internal fun ProductOwnStock(quantity: Double, onSite: Boolean = false, online: Double? = null, regular: Double? = null) {
    val m = Mine.colors
    val counts = ua.chudo.shared.data.StockCounts.visible
    // Без кількості «мало» не показуємо — воно видає, скільки лишилося.
    val level = stockLevel(quantity).let { if (!counts && it == StockLevel.LOW) StockLevel.OK else it }
    val ink = stockTone(level).second
    // Немає — один напис, без «Ні» чи «0» поруч.
    if (level == StockLevel.NONE && onSite) return OnlyOnlineCard(online, regular)
    if (level == StockLevel.NONE) return StockCard {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(ownStockText(level), fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, color = m.textSecondary)
            Text("у вашому магазині", fontSize = 15.sp, color = m.textSecondary)
        }
    }
    // Як у прототипі: велике число зеленим, поруч — «шт у вашому магазині».
    StockCard {
        Text(ua.chudo.shared.data.stockBig(quantity, counts, ::qtyText), fontSize = 40.sp, lineHeight = 44.sp, fontWeight = FontWeight.ExtraBold, color = ink, maxLines = 1)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(if (counts) "шт у вашому магазині" else "У вашому магазині", fontSize = 16.sp, lineHeight = 20.sp, color = m.text)
            Text(ownStockText(level), fontSize = 13.sp, color = ink, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Залишки мережі в магазинах міста (до трьох) і «Усі N шт у мережі». */
@Composable
internal fun NetworkStores(net: NetAvailability, myShop: String) {
    val m = Mine.colors
    var all by rememberSaveable(net.barcode) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            net.cityName?.let { NetworkAvailability.shopsOfCity(it) } ?: "Залишки мережі",
            Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = m.textSecondary,
        )
        Text(
            "Усі ${qtyText(net.item.q.values.sum())} шт у мережі",
            if (net.item.q.isNotEmpty()) Modifier.clickable { all = true } else Modifier,
            fontSize = 14.sp, fontWeight = FontWeight.Medium, color = m.link,
        )
    }
    if (all) NetworkAvailabilityDialog(net.item, net.ownCode, myShop, net.item.name.ifBlank { net.barcode }) { all = false }
    val visible = net.city.take(3)
    if (visible.isEmpty()) return
    Surface(Modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = RoundedCornerShape(16.dp), color = m.card, contentColor = m.text) {
        Column {
            visible.forEachIndexed { i, shop ->
                if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = m.line)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(shop.name, Modifier.weight(1f), fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = m.text)
                    val (tone, ink) = stockTone(stockLevel(shop.qty))
                    Box(Modifier.height(28.dp).background(tone, RoundedCornerShape(50)).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                        Text(if (shop.qty > 0) "${qtyText(shop.qty)} шт" else "немає", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = ink)
                    }
                }
            }
        }
    }
}

/** Місто наявності: пігулка з містом і стрілкою — видно, що її можна натиснути; 40 dp під палець. */
@Composable
internal fun CityField(city: String, onClick: () -> Unit) {
    val m = Mine.colors
    Row(
        Modifier.heightIn(min = 40.dp).clip(Mine.pillShape).background(m.card).border(1.dp, m.line, Mine.pillShape)
            .clickable(onClickLabel = "Змінити місто", onClick = onClick).padding(start = 14.dp, end = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(city, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = m.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(painterResource(Res.drawable.ic_redesign_chevron_down), null, Modifier.size(18.dp), tint = m.accent)
    }
}

/** Магазини міста за даними сайту: свій — першим; помилка — з «Оновити наявність». */
internal fun LazyListScope.shopsSection(
    shops: List<ShopAvailability>?,
    error: UiError?,
    myShop: String,
    onRetry: () -> Unit,
) {
    when {
        error != null -> item {
            val m = Mine.colors
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(error.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = m.text)
                Text(error.hint, fontSize = 14.sp, color = m.textSecondary)
                AppOutlinedButton(onClick = onRetry, modifier = Modifier.padding(top = 8.dp)) { Text("Оновити наявність") }
            }
        }
        shops == null -> items(3) { Shimmer(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().height(36.dp)) }
        else -> {
            val (ordered, mine) = shopsOrdered(shops, myShop)
            if (ordered.isEmpty()) item {
                Text("У цьому місті немає даних про магазини.", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), fontSize = 15.sp, color = Mine.colors.textSecondary)
            } else itemsIndexed(ordered, key = { _, it -> it.address }) { i, shop -> GroupItem(i, ordered.size) { ShopRow(shop, isMine = shop in mine) } }
        }
    }
}

@Composable
private fun ShopRow(shop: ShopAvailability, isMine: Boolean) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(shop.address, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = if (isMine) FontWeight.SemiBold else FontWeight.Normal, color = m.text)
            if (isMine) Text("Ваш магазин", fontSize = 13.sp, color = m.accent)
        }
        // Пігулка: зелена «Є» / сіра «Немає» — видно з першого погляду.
        Text(
            if (shop.available) "Є" else "Немає",
            Modifier.clip(Mine.pillShape).background(if (shop.available) m.successTint else m.surface).padding(horizontal = 12.dp, vertical = 5.dp),
            fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (shop.available) m.success else m.textSecondary,
        )
    }
}

/** Сіра заглушка, поки вантажиться. */
@Composable
internal fun Shimmer(modifier: Modifier, radius: androidx.compose.ui.unit.Dp = 8.dp) {
    Box(modifier.background(Mine.colors.surface, RoundedCornerShape(radius)))
}

/** Поки вантажиться картка — сірі блоки на місці назви, фото й наявності. */
@Composable
internal fun ProductSkeleton() {
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Shimmer(Modifier.fillMaxWidth().height(30.dp))
        Shimmer(Modifier.fillMaxWidth(0.4f).height(14.dp))
        Shimmer(Modifier.fillMaxWidth().aspectRatio(1.3f), 16.dp)
        Shimmer(Modifier.fillMaxWidth().height(150.dp), 20.dp)
    }
}

@Composable
internal fun ProductDescription(text: String) {
    val m = Mine.colors
    var expanded by rememberSaveable(text) { mutableStateOf(false) }
    val long = text.length > 320
    GroupLabel("Опис", Modifier.padding(start = 16.dp))
    Surface(Modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = RoundedCornerShape(16.dp), color = m.card, contentColor = m.text) {
        Column(Modifier.padding(16.dp)) {
            Text(text, fontSize = 15.sp, lineHeight = 23.sp, color = m.textSecondary, maxLines = if (long && !expanded) 8 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis)
            if (long) TextButton(onClick = { expanded = !expanded }, modifier = Modifier.padding(top = 4.dp)) {
                Text(if (expanded) "Згорнути" else "Показати повністю", color = m.link, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** «Це той товар?» — штрихкод знайшли через відкриту базу. */
@Composable
internal fun RememberCard(barcode: String, onYes: () -> Unit, onNo: () -> Unit) {
    val m = Mine.colors
    Surface(Modifier.padding(horizontal = 16.dp).padding(top = 14.dp), shape = RoundedCornerShape(20.dp), color = m.accentTone, contentColor = m.text) {
        Column(Modifier.padding(16.dp)) {
            Text("Це той товар?", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(
                "Штрихкод $barcode знайшли через відкриту базу. Запам'ятай — наступного разу товар відкриється одразу.",
                Modifier.padding(top = 4.dp), fontSize = 14.sp, lineHeight = 20.sp, color = m.textSecondary,
            )
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppButton(onClick = onYes) { Text("Запам'ятати") }
                AppOutlinedButton(onClick = onNo) { Text("Ні") }
            }
        }
    }
}

/** Напис кнопки списку цінників у картці товару. */
internal fun productTagText(added: Boolean, copies: Int, known: Boolean, loading: Boolean): String = when {
    known && added -> "✓ У цінниках · $copies шт  +1"
    known || loading -> "+ До цінників"
    else -> "Немає в залишках"
}

/** «У кошик» і «Друкувати цінник» унизу картки. */
@Composable
internal fun ProductActions(
    onPrint: () -> Unit, onCart: () -> Unit,
    /** «+ До цінників»: у список для друку разом; `null` у [onTag] — товару немає в залишках. */
    tag: String? = null, onTag: (() -> Unit)? = null,
) {
    val m = Mine.colors
    // Як у прототипі: дві рівні кнопки 54 на панелі з тонкою лінією згори — сіра «У кошик» і помаранчева «Цінник».
    Column(Modifier.fillMaxWidth().background(m.card)) {
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(m.outline))
        if (tag != null) Text(
            tag,
            Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 44.dp).clickable(enabled = onTag != null, role = androidx.compose.ui.semantics.Role.Button) { onTag?.invoke() }
                .padding(vertical = 11.dp),
            fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (onTag != null) m.link else m.textTertiary,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = if (tag != null) 2.dp else 12.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ProtoButton("У кошик", onCart, Modifier.weight(1f), icon = Res.drawable.ic_redesign_shopping_cart, bg = m.fill, color = m.text)
            ProtoButton("Цінник", onPrint, Modifier.weight(1f), icon = Res.drawable.ic_redesign_printer)
        }
    }
}

/**
 * Ціни в картці ховаємо, коли товару немає в наявності: у своєму магазині за 1С,
 * а без залишків 1С — за даними сайту.
 */
fun pricesHidden(own: Double?, site: StockStatus): Boolean =
    if (own != null) stockLevel(own) == ua.chudo.shared.data.StockLevel.NONE else site == StockStatus.OUT_OF_STOCK

/** Підпис у картці «У вашому магазині»: просто «Є в наявності» або «Немає в наявності». */
fun ownStockText(level: ua.chudo.shared.data.StockLevel): String =
    if (level == ua.chudo.shared.data.StockLevel.NONE) "Немає в наявності" else "Є в наявності"

/** Категорія над назвою товару: службові сайту («новинки склад», «хіти склад») не показуємо. */
fun visibleCategory(categories: List<String>): String? =
    categories.lastOrNull { it.isNotBlank() && !it.trim().endsWith(" склад", ignoreCase = true) }

/** Підпис коду на пігулці, як у прототипі: «арт. 10954», «BOC022446», «5702016911541». */
fun codeChipText(label: String, value: String): String = if (label == "Арт.") "арт. $value" else value
