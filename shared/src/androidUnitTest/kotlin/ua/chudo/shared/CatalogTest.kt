package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ua.chudo.shared.core.MenuGroup
import ua.chudo.shared.core.MenuLink
import ua.chudo.shared.core.MenuSection
import ua.chudo.shared.data.Catalog

class CatalogTest {
    private val menu = listOf(
        MenuSection(
            "Конструктори", "konstruktory.html",
            popular = listOf(MenuLink("LEGO City", "konstruktory/f/seriya:lego-city.html")),
            groups = listOf(
                MenuGroup("Конструктори LEGO", "konstruktory/lego.html", listOf(MenuLink("Ninjago", "konstruktory/f/seriya:lego-ninjago.html"))),
                MenuGroup("Магнітні", "konstruktory/magnitnye.html", emptyList()),
                MenuGroup("Порожня", "", emptyList()),
            ),
        ),
        MenuSection("Ляльки", "kukly.html", emptyList(), emptyList()),
    )

    @Test fun topLevelListsSections() {
        val p = Catalog.page(menu, null, null)
        assertEquals("Каталог", p.title)
        assertNull(p.all)
        assertEquals(listOf("Конструктори", "Ляльки"), p.rows.map { it.name })
        assertEquals(listOf(0, 1), p.rows.map { it.drill })
    }

    @Test fun sectionShowsAllPopularAndGroups() {
        val p = Catalog.page(menu, 0, null)
        assertEquals("konstruktory.html", p.all?.path)
        assertEquals(1, p.popular.size)
        // Група з підпунктами веде глибше, без підпунктів — відкриває товари, порожню пропускаємо.
        assertEquals(listOf("Конструктори LEGO", "Магнітні"), p.rows.map { it.name })
        assertEquals(0, p.rows[0].drill)
        assertEquals("konstruktory/magnitnye.html", p.rows[1].open?.path)
    }

    @Test fun groupShowsItemsAndBadIndexGoesUp() {
        val g = Catalog.page(menu, 0, 0)
        assertEquals("Конструктори LEGO", g.title)
        assertEquals(listOf("Ninjago"), g.rows.map { it.name })
        assertEquals("Конструктори", Catalog.page(menu, 0, 7).title)
        assertEquals("Каталог", Catalog.page(menu, 9, null).title)
    }

    @Test fun headerOnlyWhenPageIsSmaller() {
        assertEquals("Перші 60 з 2 234", Catalog.header(60, 2234))
        assertNull(Catalog.header(60, 60))
        assertNull(Catalog.header(60, null))
    }
}
