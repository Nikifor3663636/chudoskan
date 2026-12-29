package ua.chudo.scanner.ui.product

import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ua.chudo.scanner.R
import ua.chudo.scanner.data.BrandPromo
import ua.chudo.scanner.data.CardLabel
import ua.chudo.scanner.data.SPECS_SHORT
import ua.chudo.scanner.data.cardLabels
import ua.chudo.scanner.data.discounted
import ua.chudo.scanner.data.visibleSpecs
import ua.chudo.scanner.ui.common.ProductImage
import ua.chudo.scanner.ui.common.sitePriceText
import ua.chudo.scanner.ui.theme.Mine
import uniffi.chudo_core.ProductSummary
import uniffi.chudo_core.Spec

/** Кольори сайту chudo-ostriv.com.ua (23.12.2026): мітки й червона акційна ціна. Однакові у світлій і темній темі. */
internal object SiteColors {
    val new = Color(0xFF4CD963)
    val promo = Color(0xFFFF3A30)
    val hit = Color(0xFFEF7E1A)
    val salePrice = Color(0xFFFF3B30)
}

/** Ціна сайту в рядку списку: під час акції закреслена звичайна над червоною поточною, як на сайті. */
@Composable
internal fun SitePrice(
    price: Double, old: Double?, size: Int = 16, weight: FontWeight = FontWeight.ExtraBold,
    align: Alignment.Horizontal = Alignment.End,
) {
    val m = Mine.colors
    val sale = old?.takeIf { it > price + 0.001 }
    Column(horizontalAlignment = align) {
        if (sale != null) Text(ua.chudo.scanner.ui.common.sitePriceText(sale), fontSize = 12.sp, lineHeight = 15.sp, color = m.textTertiary, textDecoration = TextDecoration.LineThrough, maxLines = 1)
        Text(ua.chudo.scanner.ui.common.sitePriceText(price), fontSize = size.sp, lineHeight = (size + 4).sp, fontWeight = weight, color = if (sale != null) SiteColors.salePrice else m.text, maxLines = 1)
    }
}

/** Текст мітки, як на сайті: у списку «NEW», «-25%», ★; у картці товару — «-25% Акція», «★ Хіт» (зірку малюємо). */
internal fun siteBadgeText(label: CardLabel, discount: Double, short: Boolean): String {
    val percent = discount.toInt().takeIf { it >= 1 }?.let { "-$it%" }
    return when (label) {
        CardLabel.NEW -> "NEW"
        CardLabel.PROMO -> if (percent == null) "Акція" else if (short) percent else "$percent Акція"
        CardLabel.HIT -> if (short) "" else "Хіт"
    }
}

/** Мітки стовпчиком 1 в 1 як на сайті: NEW, знижка, хіт. [small] — розмір міток у списках мобільного сайту. */
@Composable
fun CardLabels(
    labels: List<CardLabel>, modifier: Modifier = Modifier, small: Boolean = false, discount: Double = 0.0,
    exclusive: Boolean = false, promo: BrandPromo? = null, inRow: Boolean = false, rowLines: Int = Int.MAX_VALUE,
    preorder: Boolean = false,
) {
    val shown = CardLabel.entries.filter { it in labels || (it == CardLabel.PROMO && discount >= 1) }
    if (shown.isEmpty() && !exclusive && promo == null && !preorder) return
    val badges: @Composable () -> Unit = {
        // Порядок: передзамовлення, ексклюзив, акція бренду, NEW, знижка, хіт.
        if (preorder) PreorderBadge(small)
        if (exclusive) ExclusiveBadge(small)
        if (promo != null) BrandPromoBadge(promo, small)
        shown.forEach { label ->
            val bg = when (label) {
                CardLabel.NEW -> SiteColors.new
                CardLabel.PROMO -> SiteColors.promo
                CardLabel.HIT -> SiteColors.hit
            }
            val text = siteBadgeText(label, discount, small)
            Row(
                Modifier.heightIn(min = if (small) 18.dp else 26.dp).background(bg, RoundedCornerShape(if (small) 12.dp else 20.dp))
                    .padding(horizontal = if (small) 6.dp else 10.dp).semantics { contentDescription = label.title },
                horizontalArrangement = Arrangement.spacedBy(if (small) 4.dp else 6.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                if (label == CardLabel.HIT) SiteStar(if (small) 9.dp else 12.dp)
                if (text.isNotEmpty()) Text(text, fontSize = if (small) 10.sp else 13.sp, lineHeight = if (small) 12.sp else 16.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
            }
        }
    }
    val gap = Arrangement.spacedBy(if (small) 3.dp else 4.dp)
    if (inRow) FlowRow(modifier, horizontalArrangement = gap, verticalArrangement = gap, maxLines = rowLines) { badges() }
    else Column(modifier, verticalArrangement = gap) { badges() }
}

/** Мітки товару в рядку списку (пошук, каталог) — дрібні, під назвою. */
@Composable
internal fun RowBadges(p: ProductSummary) {
    val site = LocalSiteBadges.current
    CardLabels(
        cardLabels(p.labels), small = true, discount = p.price?.discountPercent ?: 0.0,
        exclusive = site.isExclusive(p.id), promo = site.promo(p.id, p.discounted()), inRow = true,
        preorder = site.isPreorder(p.id),
    )
}

/** Мітки «Нещодавніх» — в один рядок поруч з артикулом, щоб рядок не став вищим. */
@Composable
internal fun HistoryBadgesRow(h: ua.chudo.scanner.data.HistoryItem, modifier: Modifier = Modifier) {
    val site = LocalSiteBadges.current
    CardLabels(
        cardLabels(h.labels), modifier, small = true, discount = h.discount,
        exclusive = h.id != null && site.isExclusive(h.id), promo = h.id?.let { site.promo(it, h.discount > 0) }, inRow = true, rowLines = 1,
        preorder = h.id != null && site.isPreorder(h.id),
    )
}

/** Мітки сайту в рядку «Залишків» з ціною [price]; товару на сайті немає чи немає зв'язку — нічого. */
@Composable
internal fun StockBadges(code: String, article: String, barcode: String, price: Double?) {
    val marks = (androidx.compose.ui.platform.LocalContext.current.applicationContext as? ua.chudo.scanner.ChudoApp)?.stockMarks ?: return
    androidx.compose.runtime.LaunchedEffect(code) {
        // Сайт не відповів — питаємо ще, поки рядок на екрані.
        while (!marks.load(code, article, barcode)) kotlinx.coroutines.delay(10_000)
    }
    val found by marks.found.collectAsStateWithLifecycle()
    val p = found[ua.chudo.scanner.data.StockMarks.key(code)] ?: return
    val site = LocalSiteBadges.current
    val (labels, discount) = ua.chudo.scanner.data.StockMarks.labels(p, price)
    CardLabels(
        cardLabels(labels), small = true, discount = discount,
        exclusive = site.isExclusive(p.id), promo = site.promo(p.id, p.discounted()), inRow = true,
        preorder = site.isPreorder(p.id),
    )
}

/** ★ міткою «Хіт»: малюємо, бо символу може не бути у шрифті. */
@Composable
private fun SiteStar(size: androidx.compose.ui.unit.Dp) = androidx.compose.foundation.Canvas(Modifier.size(size)) {
    val c = this.size.minDimension / 2
    val path = androidx.compose.ui.graphics.Path()
    repeat(10) { i ->
        val r = if (i % 2 == 0) c else c * 0.4f
        val a = kotlin.math.PI * (i / 5.0 - 0.5)
        val x = c + r * kotlin.math.cos(a).toFloat()
        val y = c + r * kotlin.math.sin(a).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, Color.White)
}

/** «Характеристики»: перші [SPECS_SHORT], далі «Всі характеристики». */
@Composable
fun SpecsSection(specs: List<Spec>, horizontal: androidx.compose.ui.unit.Dp) {
    if (specs.isEmpty()) return
    val m = Mine.colors
    var expanded by rememberSaveable(specs) { mutableStateOf(false) }
    Text(
        "Характеристики", Modifier.padding(start = horizontal, top = 24.dp, bottom = 8.dp),
        fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = m.textSecondary,
    )
    Surface(Modifier.fillMaxWidth().padding(horizontal = horizontal), shape = RoundedCornerShape(16.dp), color = m.card, contentColor = m.text) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            visibleSpecs(specs, expanded).forEachIndexed { i, spec ->
                if (i > 0) HorizontalDivider(color = m.line)
                Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(spec.label, Modifier.weight(1f), fontSize = 14.sp, lineHeight = 19.sp, color = m.textTertiary)
                    Text(spec.value, Modifier.weight(1f), fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, color = m.text, textAlign = TextAlign.End)
                }
            }
            if (specs.size > SPECS_SHORT) TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Згорнути" else "Всі характеристики (${specs.size})", color = m.link, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** «Схожі товари»: гортаються вбік, як на сайті. */
@Composable
fun SimilarSection(items: List<ProductSummary>, horizontal: androidx.compose.ui.unit.Dp, onOpen: (String) -> Unit) {
    if (items.isEmpty()) return
    val m = Mine.colors
    Text(
        "Схожі товари", Modifier.padding(start = horizontal, top = 24.dp, bottom = 8.dp),
        fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = m.textSecondary,
    )
    LazyRow(contentPadding = PaddingValues(horizontal = horizontal), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(items, key = { it.id }) { p -> SimilarCard(p) { onOpen(p.urlKey) } }
    }
}

@Composable
private fun SimilarCard(p: ProductSummary, onClick: () -> Unit) {
    val m = Mine.colors
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.width(164.dp).background(m.card, shape).border(1.dp, m.line, shape).clickable(onClickLabel = "Відкрити товар", onClick = onClick)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(124.dp), contentAlignment = Alignment.Center) {
            if (p.image != null) ProductImage(p.image, Modifier.size(120.dp))
            else Icon(painterResource(R.drawable.ic_redesign_image), null, Modifier.size(24.dp), tint = m.textTertiary)
            val badges = LocalSiteBadges.current
            CardLabels(
                cardLabels(p.labels), Modifier.align(Alignment.TopStart), small = true, discount = p.price?.discountPercent ?: 0.0,
                exclusive = badges.isExclusive(p.id), promo = badges.promo(p.id, p.price?.let { it.finalPrice < it.regularPrice } ?: false),
                preorder = badges.isPreorder(p.id),
            )
        }
        // Кожен рядок є завжди (порожній — пробіл), щоб усі картки в ряду були однієї висоти.
        Text(p.article?.takeIf(String::isNotBlank)?.let { "Артикул: $it" } ?: " ", fontSize = 12.sp, color = m.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(p.name, Modifier.height(54.dp), fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, color = m.text, maxLines = 3, overflow = TextOverflow.Ellipsis)
        val price = p.price
        val sale = price != null && price.regularPrice > price.finalPrice
        Text(if (sale) sitePriceText(price!!.regularPrice) else " ", fontSize = 12.sp, color = m.textTertiary, textDecoration = TextDecoration.LineThrough)
        Text(price?.let { sitePriceText(it.finalPrice) } ?: " ", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = if (sale) SiteColors.salePrice else m.text)
    }
}
