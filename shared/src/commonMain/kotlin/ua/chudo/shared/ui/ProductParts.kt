package ua.chudo.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.core.ProductDetails
import ua.chudo.shared.core.StockStatus
import ua.chudo.shared.print.PriceFormat
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_image
import ua.chudo.shared.res.ic_redesign_package

/** Ціна в картці, як на Android: «649 ₴», копійки лише якщо є. */
fun productPrice(price: Double): String = PriceFormat.tag(price).let { (whole, kop) -> if (kop == "00") "$whole ₴" else "$whole,$kop ₴" }

/** Коди для звірки товару: «Арт. 10954 · Код 1С BOC022446 · штрихкод» — як на Android. */
fun productCodes(article: String?, barcode: String?, code1C: String?): List<String> = listOfNotNull(
    article?.takeIf(String::isNotBlank)?.let { "Арт. $it" },
    code1C?.takeIf(String::isNotBlank)?.let { "Код 1С $it" },
    barcode?.takeIf(String::isNotBlank),
)

/** Галерея на всю ширину 250 dp, гортання, крапки, бейджі «−N%» і «Новинка». */
@Composable
internal fun ProductGallery(images: List<String>, discount: Double, new: Boolean) {
    val c = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().height(250.dp).background(c.surface)) {
        if (images.isEmpty()) {
            Icon(painterResource(Res.drawable.ic_redesign_image), null, Modifier.align(Alignment.Center).size(28.dp), tint = c.onSurfaceVariant)
        } else {
            val pager = rememberPagerState { images.size }
            HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    AsyncImage(images[page], null, Modifier.size(230.dp).background(Color.White), contentScale = ContentScale.Fit)
                }
            }
            if (images.size > 1) Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(images.size) { i -> Box(Modifier.size(6.dp).background(if (i == pager.currentPage) c.onSurface else c.outline, CircleShape)) }
            }
        }
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (discount >= 1) Badge("−${discount.toInt()}%", c.error, c.onError)
            if (new) Badge("Новинка", c.tertiaryContainer, c.tertiary)
        }
    }
    HorizontalDivider(color = c.outlineVariant)
}

@Composable
private fun Badge(text: String, background: Color, color: Color) {
    Box(Modifier.height(22.dp).background(background, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = color)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProductCodes(article: String?, barcode: String?, code1C: String?) {
    val values = productCodes(article, barcode, code1C)
    if (values.isEmpty()) return
    FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        values.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
internal fun ProductPrice(p: ProductDetails) {
    val c = MaterialTheme.colorScheme
    val price = p.price
    if (price == null) { Text("Ціна недоступна", Modifier.padding(top = 14.dp), fontSize = 16.sp, color = c.onSurfaceVariant); return }
    Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Bottom) {
        Text(productPrice(price.finalPrice), style = PriceStyle)
        if (price.regularPrice > price.finalPrice) {
            Text(productPrice(price.regularPrice), fontSize = 16.sp, color = c.onSurfaceVariant, textDecoration = TextDecoration.LineThrough)
            Text("−${productPrice(price.regularPrice - price.finalPrice)}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.error)
        }
    }
}

/** Без залишків 1С — наявність за даними сайту, як на Android. */
@Composable
internal fun SiteAvailability(stock: StockStatus) {
    val c = MaterialTheme.colorScheme
    val label = when (stock) {
        StockStatus.IN_STOCK -> "В наявності"
        StockStatus.OUT_OF_STOCK -> "Немає в наявності"
        StockStatus.UNKNOWN -> "Наявність уточнюйте"
    }
    val (tone, ink) = when (stock) {
        StockStatus.IN_STOCK -> InStockGreen.copy(alpha = 0.12f) to InStockGreen
        StockStatus.OUT_OF_STOCK -> c.surfaceVariant to c.onSurfaceVariant
        StockStatus.UNKNOWN -> Color(0xFFB45309).copy(alpha = 0.12f) to Color(0xFFB45309)
    }
    Surface(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp), shape = RoundedCornerShape(16.dp), color = c.surface) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).background(tone, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                Icon(painterResource(Res.drawable.ic_redesign_package), null, Modifier.size(26.dp), tint = ink)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("За даними сайту", fontSize = 13.sp, color = c.onSurfaceVariant)
                Text(label, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
internal fun ProductDescription(text: String) {
    val c = MaterialTheme.colorScheme
    var expanded by remember(text) { mutableStateOf(false) }
    val long = text.length > 320
    Text("Опис", Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.onSurfaceVariant)
    Surface(Modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = RoundedCornerShape(16.dp), color = c.surface) {
        Column(Modifier.padding(16.dp)) {
            Text(text, fontSize = 15.sp, lineHeight = 23.sp, color = c.onSurfaceVariant, maxLines = if (long && !expanded) 8 else Int.MAX_VALUE, overflow = TextOverflow.Ellipsis)
            if (long) TextButton(onClick = { expanded = !expanded }, modifier = Modifier.padding(top = 4.dp)) { Text(if (expanded) "Згорнути" else "Показати повністю") }
        }
    }
}

/** «12 товарів» — заголовок списку результатів, як на Android. */
fun goodsCount(n: Int): String = "$n " + when {
    n % 100 in 11..14 -> "товарів"
    n % 10 == 1 -> "товар"
    n % 10 in 2..4 -> "товари"
    else -> "товарів"
}

/** Рядок результату пошуку як на Android: фото 48 dp, назва, «арт.», ціна, наявність на сайті. */
@Composable
internal fun ResultRow(item: ua.chudo.shared.core.ProductSummary, selected: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().background(if (selected) c.surfaceVariant else c.surface)
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        val shape = RoundedCornerShape(12.dp)
        Box(Modifier.size(48.dp).clip(shape).background(c.surfaceVariant).border(1.dp, c.outlineVariant, shape), contentAlignment = Alignment.Center) {
            if (item.image.isNullOrBlank()) Icon(painterResource(Res.drawable.ic_redesign_package), null, Modifier.size(22.dp), tint = c.onSurfaceVariant)
            else AsyncImage(item.image, null, Modifier.fillMaxSize().background(Color.White), contentScale = ContentScale.Fit)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.name, fontSize = 15.sp, lineHeight = 19.5.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            item.article?.takeIf { it.isNotBlank() }?.let { Text("арт. $it", fontSize = 13.sp, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            item.price?.let { Text(productPrice(it.finalPrice), style = PriceStyle.copy(fontSize = 16.sp)) }
            val price = item.price
            if (price != null && price.regularPrice > price.finalPrice + 0.001) {
                Text(productPrice(price.regularPrice), fontSize = 13.sp, color = c.onSurfaceVariant, textDecoration = TextDecoration.LineThrough)
            }
            val available = item.stock == StockStatus.IN_STOCK
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.size(8.dp).background(if (available) InStockGreen else c.outline, CircleShape))
                Text(
                    when (item.stock) { StockStatus.IN_STOCK -> "Є на сайті"; StockStatus.OUT_OF_STOCK -> "Немає на сайті"; StockStatus.UNKNOWN -> "Невідомо" },
                    fontSize = 13.sp, color = if (available) InStockGreen else c.onSurfaceVariant,
                )
            }
        }
    }
    HorizontalDivider(color = c.outlineVariant)
}

