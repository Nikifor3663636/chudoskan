package ua.chudo.shared.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.ui.semantics.Role
import ua.chudo.shared.data.EXCLUSIVE_TITLE
import ua.chudo.shared.data.PREORDER_TITLE
import ua.chudo.shared.res.ic_redesign_chevron_right
import ua.chudo.shared.res.ic_redesign_clock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.data.BrandPromo
import ua.chudo.shared.data.SiteBadges
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_site_exclusive

/** «Ексклюзив» і акції брендів із сайту — для всіх карток товару. */
val LocalSiteBadges = compositionLocalOf { SiteBadges() }

/** «Передзамовлення» як на сайті: кремова мітка з помаранчевим годинником і чорним підписом. */
@Composable
internal fun PreorderBadge(small: Boolean) = Row(
    Modifier.heightIn(min = if (small) 18.dp else 26.dp).background(Color(0xFFFBF2D7), RoundedCornerShape(if (small) 6.dp else 8.dp))
        .padding(horizontal = if (small) 6.dp else 8.dp).semantics { contentDescription = PREORDER_TITLE },
    horizontalArrangement = Arrangement.spacedBy(if (small) 4.dp else 6.dp), verticalAlignment = Alignment.CenterVertically,
) {
    PreorderClock(if (small) 10.dp else 14.dp)
    Text(
        PREORDER_TITLE, fontSize = if (small) 9.sp else 12.sp, lineHeight = if (small) 12.sp else 16.sp, letterSpacing = 0.sp,
        fontWeight = FontWeight.Bold, color = Color.Black, maxLines = 1, softWrap = false,
    )
}

/** Годинник мітки «Передзамовлення»: коло й стрілки на третю годину. */
@Composable
private fun PreorderClock(size: androidx.compose.ui.unit.Dp) = androidx.compose.foundation.Canvas(Modifier.size(size)) {
    val u = this.size.minDimension / 24f
    val stroke = 3.2f * u
    val orange = Color(0xFFFF7A00)
    drawCircle(orange, radius = 12f * u - stroke / 2, style = Stroke(stroke))
    val hands = androidx.compose.ui.graphics.Path().apply {
        moveTo(12f * u, 6.5f * u)
        lineTo(12f * u, 12f * u)
        lineTo(16.5f * u, 12f * u)
    }
    drawPath(
        hands, orange,
        style = Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round),
    )
}

/** «ЕКСКЛЮЗИВ» — синя мітка зі значком сайту, завжди з підписом. */
@Composable
internal fun ExclusiveBadge(small: Boolean) = Row(
    Modifier.heightIn(min = if (small) 18.dp else 26.dp).background(Color(0xFF247DF1), RoundedCornerShape(if (small) 12.dp else 20.dp))
        .padding(horizontal = if (small) 3.dp else 6.dp).semantics { contentDescription = "Ексклюзив" },
    horizontalArrangement = Arrangement.spacedBy(if (small) 4.dp else 6.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Image(painterResource(Res.drawable.ic_site_exclusive), null, Modifier.size(if (small) 14.dp else 22.dp))
    Text(
        "ЕКСКЛЮЗИВ", Modifier.padding(end = 4.dp), fontSize = if (small) 9.sp else 10.sp, lineHeight = 12.sp,
        fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1,
    )
}

/** «1+1=3» / «2=3» у кольорах бренду, як на сайті; у картці товару — ще й «Третій у подарунок». */
@Composable
internal fun BrandPromoBadge(promo: BrandPromo, small: Boolean) {
    val shape = RoundedCornerShape(if (small) 6.dp else if (promo.brand == "lukky") 7.dp else 8.dp)
    val text = if (small || promo.description.isEmpty()) promo.short else "${promo.short} ${promo.description}"
    Row(
        Modifier.heightIn(min = if (small) 18.dp else 24.dp).clip(shape).drawBehind { brandBackground(promo.brand) }
            .border(if (small) 1.5.dp else 2.dp, if (promo.brand == "lukky") Color(0xFFFF89BF) else Color.White, shape)
            .padding(horizontal = if (small) 6.dp else 8.dp).semantics { contentDescription = "${promo.short} ${promo.description}".trim() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text, fontSize = if (small) 10.sp else 12.sp, lineHeight = if (small) 12.sp else 16.sp, color = Color.White, maxLines = 1,
            fontWeight = if (promo.brand == "trefl") FontWeight.SemiBold else FontWeight.Black,
            fontStyle = if (promo.brand == "trefl") FontStyle.Italic else FontStyle.Normal,
        )
    }
}

/** Тло мітки: LUKKY — рожеве, Trefl — червоне з пазлами, Carioca — помаранчеве з веселкою знизу. */
private fun DrawScope.brandBackground(brand: String) = when (brand) {
    "lukky" -> drawRect(Color(0xFFF20073))
    "trefl" -> {
        drawRect(Brush.verticalGradient(listOf(Color(0xFFED1C24), Color(0xFFB5000F))))
        val tile = 30.dp.toPx()
        var x = 0f
        while (x < size.width) {
            translate(x, 0f) { scale(density, density, Offset.Zero) { drawPath(PUZZLE, Color.White.copy(alpha = 0.22f), style = Stroke(1f)) } }
            x += tile
        }
    }
    else -> {
        drawRect(Brush.verticalGradient(listOf(Color(0xFFFF8C1A), Color(0xFFF26500))))
        val h = 5.dp.toPx()
        RAINBOW.forEachIndexed { i, c -> drawRect(c, Offset(size.width * i / RAINBOW.size, size.height - h), Size(size.width / RAINBOW.size, h)) }
    }
}

private val PUZZLE by lazy { PathParser().parsePathString("M0 15h11a4 4 0 1 1 8 0h11M15 0v11a4 4 0 1 0 0 8v11").toPath() }
private val RAINBOW = listOf(Color(0xFFE30613), Color(0xFFFFD400), Color(0xFF00A650), Color(0xFF0072BC), Color(0xFFE5007E))

/** «Передзамовлення» — перший розділ каталогу, перед «Ексклюзивами». */
@Composable
internal fun PreorderCatalogCard(onClick: () -> Unit) = Row(
    Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(PREORDER_COLOR)
        .clickable(role = Role.Button, onClick = onClick).heightIn(min = 76.dp).padding(horizontal = 14.dp, vertical = 12.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Box(Modifier.size(48.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
        Icon(painterResource(Res.drawable.ic_redesign_clock), null, Modifier.size(26.dp), tint = PREORDER_COLOR)
    }
    Column(Modifier.weight(1f)) {
        Text(PREORDER_TITLE, fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text("Новинки LEGO, які можна передзамовити", fontSize = 14.sp, lineHeight = 18.sp, color = Color.White)
    }
    Icon(painterResource(Res.drawable.ic_redesign_chevron_right), null, Modifier.size(22.dp), tint = Color.White)
}

private val PREORDER_COLOR = Color(0xFF7A4FD8)

/** «Ексклюзиви» — розділ каталогу одразу після «Передзамовлення»: кольором мітки сайту, щоб вирізнявся серед звичайних категорій. */
@Composable
internal fun ExclusiveCatalogCard(onClick: () -> Unit) = Row(
    Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF247DF1))
        .clickable(role = Role.Button, onClick = onClick).heightIn(min = 76.dp).padding(horizontal = 14.dp, vertical = 12.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Box(Modifier.size(48.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
        Image(painterResource(Res.drawable.ic_site_exclusive), null, Modifier.size(38.dp))
    }
    Column(Modifier.weight(1f)) {
        Text(EXCLUSIVE_TITLE, fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text("Усі товари з міткою «Ексклюзив»", fontSize = 14.sp, lineHeight = 18.sp, color = Color.White)
    }
    Icon(painterResource(Res.drawable.ic_redesign_chevron_right), null, Modifier.size(22.dp), tint = Color.White)
}
