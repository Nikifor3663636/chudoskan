package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ua.chudo.shared.data.NomenclatureRow
import ua.chudo.shared.data.NomenclatureSearch

class NomenclatureTest {
    private val enc: (String) -> String = { java.net.URLEncoder.encode(it, "UTF-8") }

    private fun art(a: String) = "or=" + enc("(article.eq.\"$a\",article.like.\"$a,*\")")

    @Test fun pathByKindOfQuery() {
        assertNull(NomenclatureSearch.path("  ", enc))
        assertEquals("nomenclature?select=code,article,name,name_uk,on_site,barcodes&code=eq.BOC022446&limit=5", NomenclatureSearch.path(" boc022446 ", enc))
        assertEquals("nomenclature?select=code,article,name,name_uk,on_site,barcodes&barcodes=cs.%7B4823077601234%7D&limit=10", NomenclatureSearch.path("4823077601234", enc))
        assertEquals("nomenclature?select=code,article,name,name_uk,on_site,barcodes&" + art("4428-8") + "&order=code&limit=10", NomenclatureSearch.path("4428-8", enc))
        // Короткі цифри — це артикул, не штрихкод.
        assertEquals("nomenclature?select=code,article,name,name_uk,on_site,barcodes&" + art("486576") + "&order=code&limit=10", NomenclatureSearch.path("486576", enc))
    }

    @Test fun siteQueryAndIds() {
        val r = NomenclatureRow("BOC229105", "4428-8", "Парта", "Парта рожева")
        assertEquals("4428-8", NomenclatureSearch.siteQuery(r))
        assertEquals("Парта рожева", r.title)
        assertEquals("Арт. 4428-8", NomenclatureSearch.ids(r))
        val noArticle = NomenclatureRow("BOC329894", "", "Пазл")
        assertEquals("Пазл", NomenclatureSearch.siteQuery(noArticle))
        assertEquals("", NomenclatureSearch.ids(noArticle))
    }

    @Test fun sameArticleDifferentCodesAllShown() {
        // «71832»: слайм у залишках (артикул з фото), LEGO — лише в довіднику.
        assertEquals("or=%28article.eq.%2271832%22%2Carticle.like.%2271832%2C*%22%29", ua.chudo.shared.data.StockSearch.articleFilter(" 71832 ", enc))
        val slime = ua.chudo.shared.data.NetAvailability(
            "2000999109294", ua.chudo.shared.data.NetItem("Слайм 71832", "BOC274719", "71832, BOC274719.png", emptyMap()),
            null, null, emptyList(), null, null,
        )
        val lego = NomenclatureRow("BOC325433", "71832", "LEGO Ninjago 71832", "")
        val sameAsSlime = NomenclatureRow("boc274719", "71832", "Слайм", "")
        assertEquals(listOf(lego), ua.chudo.shared.data.StockSearch.missingFromStock(listOf(slime), listOf(sameAsSlime, lego)))
    }
}
