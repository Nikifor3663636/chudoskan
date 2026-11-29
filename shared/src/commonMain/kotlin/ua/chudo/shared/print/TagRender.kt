package ua.chudo.shared.print

import org.jetbrains.compose.resources.ExperimentalResourceApi
import ua.chudo.shared.res.Res

/** Шрифти цінників з ресурсів (ті самі файли, що в Android `res/font`). */
@OptIn(ExperimentalResourceApi::class)
suspend fun loadTagFonts(): Map<TagFont, ByteArray> {
    val golos500 = Res.readBytes("files/print/golos_text_medium.ttf")
    return mapOf(
        TagFont.GOLOS_500 to golos500,
        TagFont.GOLOS_600 to Res.readBytes("files/print/golos_text_semibold.ttf"),
        TagFont.MONT_700 to Res.readBytes("files/print/montserrat_bold.ttf"),
        TagFont.MONT_800 to Res.readBytes("files/print/montserrat_extrabold.ttf"),
        TagFont.DIGITS to golos500,
    )
}

/** Полотно для цінників; `null` — платформа не друкує (веб: браузер не з'єднується з Brother напряму). */
expect fun newTagCanvas(width: Int, height: Int, fonts: Map<TagFont, ByteArray>): TagCanvas?

/**
 * Аркуші A4 для Brother у 1 біт, 300 dpi — як Android `sheetPages`:
 * альбомний аркуш малюємо 3508×2480 і повертаємо на 90°.
 */
fun sheetPages(
    cells: List<LabelItem>, t: Template, promo: Boolean, landscape: Boolean, fonts: Map<TagFont, ByteArray>,
    dpi: Float = TagLayout.SHEET_DPI,
): List<MonoImage> {
    val l = requireNotNull(t.layout(landscape)) { "Шаблон не для аркуша A4" }
    val f = LabelFormat.of(t, promo)
    val (pw, ph) = TagLayout.pageDots(l, dpi)
    return cells.chunked(l.perPage).map { chunk ->
        val c = newTagCanvas(pw, ph, fonts) ?: throw PrintException("Друк цінників на цьому пристрої недоступний")
        TagLayout.page(c, chunk, l, f, dpi)
        val img = c.toMono()
        if (l.landscape) img.rotateClockwise() else img
    }
}

/** Один цінник для попереднього перегляду у вікні друку (як Android `LabelRenderer.render`); `null` — немає полотна. */
fun tagPreview(item: LabelItem, t: Template, promo: Boolean, fonts: Map<TagFont, ByteArray>, dpi: Float = 203.2f): MonoImage? {
    val f = LabelFormat.of(t, promo)
    val (w, h) = TagLayout.sizeDots(f, dpi)
    val c = newTagCanvas(w, h, fonts) ?: return null
    TagLayout.draw(c, item, f, dpi)
    return c.toMono()
}

/** Перший аркуш A4 для «Переглянути аркуш»; `null` — шаблон не для аркуша або немає полотна. */
fun sheetPreview(cells: List<LabelItem>, t: Template, promo: Boolean, landscape: Boolean, fonts: Map<TagFont, ByteArray>, dpi: Float = 100f): MonoImage? =
    if (t.layout(landscape) == null) null
    else try { sheetPages(cells, t, promo, landscape, fonts, dpi).firstOrNull() } catch (_: PrintException) { null }
