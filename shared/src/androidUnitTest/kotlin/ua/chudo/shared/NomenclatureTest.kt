package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ua.chudo.shared.data.NomenclatureRow
import ua.chudo.shared.data.NomenclatureSearch

class NomenclatureTest {
    private val enc: (String) -> String = { java.net.URLEncoder.encode(it, "UTF-8") }

    @Test fun pathByKindOfQuery() {
        assertNull(NomenclatureSearch.path("  ", enc))
        assertEquals("nomenclature?select=code,article,name,name_uk,on_site,barcodes&code=eq.BOC022446&limit=5", NomenclatureSearch.path(" boc022446 ", enc))
        assertEquals("nomenclature?select=code,article,name,name_uk,on_site,barcodes&barcodes=cs.%7B4823077601234%7D&limit=10", NomenclatureSearch.path("4823077601234", enc))
        assertEquals("nomenclature?select=code,article,name,name_uk,on_site,barcodes&article=eq.4428-8&order=code&limit=10", NomenclatureSearch.path("4428-8", enc))
        // Короткі цифри — це артикул, не штрихкод.
        assertEquals("nomenclature?select=code,article,name,name_uk,on_site,barcodes&article=eq.486576&order=code&limit=10", NomenclatureSearch.path("486576", enc))
    }

    @Test fun siteQueryAndIds() {
        val r = NomenclatureRow("BOC229105", "4428-8", "Парта", "Парта рожева")
        assertEquals("4428-8", NomenclatureSearch.siteQuery(r))
        assertEquals("Парта рожева", r.title)
        assertEquals("Код BOC229105 · Арт. 4428-8", NomenclatureSearch.ids(r))
        val noArticle = NomenclatureRow("BOC329894", "", "Пазл")
        assertEquals("Пазл", NomenclatureSearch.siteQuery(noArticle))
        assertEquals("Код BOC329894", NomenclatureSearch.ids(noArticle))
    }
}
