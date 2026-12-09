package ua.chudo.scanner.ui.product

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import ua.chudo.scanner.data.CardLabel
import ua.chudo.scanner.data.SPECS_SHORT
import ua.chudo.scanner.data.cardLabels
import ua.chudo.scanner.data.visibleSpecs
import ua.chudo.scanner.ui.common.ProductImage
import ua.chudo.scanner.ui.common.formatPrice
import ua.chudo.scanner.ui.theme.Mine
import uniffi.chudo_core.ProductSummary
import uniffi.chudo_core.Spec

/** Кольори міток як на сайті: «Новинка» — зелена, «Хіт» — помаранчева, «Акція» — червона. */
@Composable
private fun labelColors(label: CardLabel): Pair<Color, Color> {
    val m = Mine.colors
    return when (label) {
        CardLabel.NEW -> m.success to Color.White
        CardLabel.HIT -> m.accent to m.onAccent
        CardLabel.PROMO -> m.danger to m.onDanger
    }
}

/** Мітки стовпчиком, як на картках сайту. */
@Composable
fun CardLabels(labels: List<CardLabel>, modifier: Modifier = Modifier, small: Boolean = false) {
    if (labels.isEmpty()) return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        labels.forEach { label ->
            val (bg, fg) = labelColors(label)
            Box(
                Modifier.height(if (small) 20.dp else 24.dp).background(bg, RoundedCornerShape(50)).padding(horizontal = if (small) 8.dp else 10.dp),
                contentAlignment = Alignment.Center,
            ) { Text(label.title, fontSize = if (small) 11.sp else 13.sp, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1) }
        }
    }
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
            CardLabels(cardLabels(p.labels), Modifier.align(Alignment.TopStart), small = true)
        }
        // Кожен рядок є завжди (порожній — пробіл), щоб усі картки в ряду були однієї висоти.
        Text(p.article?.takeIf(String::isNotBlank)?.let { "Артикул: $it" } ?: " ", fontSize = 12.sp, color = m.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(p.name, Modifier.height(54.dp), fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, color = m.text, maxLines = 3, overflow = TextOverflow.Ellipsis)
        val price = p.price
        val sale = price != null && price.regularPrice > price.finalPrice
        Text(if (sale) formatPrice(price!!.regularPrice) else " ", fontSize = 12.sp, color = m.textTertiary, textDecoration = TextDecoration.LineThrough)
        Text(price?.let { formatPrice(it.finalPrice) } ?: " ", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = if (sale) m.onDanger else m.text)
    }
}
