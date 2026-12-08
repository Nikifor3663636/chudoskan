package ua.chudo.shared.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.data.deviceOnline
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_package

/** Звідки брати фото товару для рядка списку. */
sealed interface PhotoSource {
    /** Адреса вже відома (товар із сайту, кошик, історія). */
    data class Direct(val url: String) : PhotoSource

    /** Адреси немає — шукаємо в копії каталогу сайту на пристрої (далі — на сайті, якщо є мережа). */
    data object Lookup : PhotoSource

    /** Шукати нема за чим — лишається значок. */
    data object None : PhotoSource
}

/** Готова адреса — одразу; інакше пошук за штрихкодом, артикулом, кодом 1С чи назвою. */
fun photoSource(url: String?, barcode: String, article: String, name: String, code: String = ""): PhotoSource = when {
    !url.isNullOrBlank() -> PhotoSource.Direct(url)
    listOf(barcode, article, name, code).any(String::isNotBlank) -> PhotoSource.Lookup
    else -> PhotoSource.None
}

/**
 * Фото товару на білому квадраті — однакове в усіх списках. Немає адреси — знаходимо через [AppGraph.images]
 * (копія сайту на пристрої, без мережі теж); не знайшли — значок коробки. Фото з'являється плавно.
 */
@Composable
internal fun ProductPhoto(
    url: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    barcode: String = "",
    article: String = "",
    name: String = "",
    code: String = "",
    radius: Dp = 10.dp,
) {
    val graph = LocalGraph.current
    val m = Mine.colors
    val source = photoSource(url, barcode, article, name, code)
    val image by produceState(
        initialValue = (source as? PhotoSource.Direct)?.url ?: graph.images.cached(barcode, article, name),
        url, barcode, article, name, code,
    ) {
        if (source == PhotoSource.Lookup && value == null) {
            graph.images.image(barcode, article, name, code, remote = deviceOnline())?.let { value = it }
        }
    }
    val shape = RoundedCornerShape(radius)
    Box(
        modifier.size(size).clip(shape).background(Color.White).border(1.dp, m.line, shape),
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(image, animationSpec = tween(220), label = "photo") { current ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (current != null) AsyncImage(current, null, Modifier.fillMaxSize().padding(if (size >= 48.dp) 4.dp else 3.dp), contentScale = ContentScale.Fit)
                else Icon(painterResource(Res.drawable.ic_redesign_package), null, Modifier.size(size * 0.44f), tint = m.textTertiary)
            }
        }
    }
}
