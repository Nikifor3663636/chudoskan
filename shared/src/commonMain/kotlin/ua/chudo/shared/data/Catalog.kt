package ua.chudo.shared.data

import ua.chudo.shared.core.MenuLink
import ua.chudo.shared.core.MenuSection

/** Рядок сторінки каталогу: або відкриває товари ([open]), або веде глибше ([drill] — індекс). */
data class CatalogEntry(val name: String, val open: MenuLink? = null, val drill: Int? = null)

/**
 * Одна сторінка меню, як у мобільній версії сайту.
 * [all] — «Усі товари категорії», [popular] — «Популярні категорії».
 */
data class CatalogPage(val title: String, val all: MenuLink?, val popular: List<MenuLink>, val rows: List<CatalogEntry>)

object Catalog {
    /** Сторінка за вибраним розділом і групою; неіснуючі індекси — вище на рівень. */
    fun page(menu: List<MenuSection>, section: Int?, group: Int?): CatalogPage {
        val s = section?.let(menu::getOrNull)
            ?: return CatalogPage("Каталог", null, emptyList(), menu.mapIndexed { i, it -> CatalogEntry(it.name, drill = i) })
        val g = group?.let(s.groups::getOrNull)?.takeIf { it.items.isNotEmpty() }
        if (g != null) {
            return CatalogPage(
                g.name,
                g.path.takeIf(String::isNotEmpty)?.let { MenuLink(g.name, it) },
                emptyList(),
                g.items.map { CatalogEntry(it.name, open = it) },
            )
        }
        val rows = s.groups.mapIndexedNotNull { i, it ->
            when {
                it.items.isNotEmpty() -> CatalogEntry(it.name, drill = i)
                it.path.isNotEmpty() -> CatalogEntry(it.name, open = MenuLink(it.name, it.path))
                else -> null
            }
        }
        return CatalogPage(s.name, s.path.takeIf(String::isNotEmpty)?.let { MenuLink(s.name, it) }, s.popular, rows)
    }

    fun groupDigits(n: Long): String = n.toString().reversed().chunked(3).joinToString(" ").reversed()

    /** Сторінка менша за категорію — «Перші 60 з 2 234». */
    fun header(shown: Int, total: Int?): String? =
        total?.takeIf { it > shown }?.let { "Перші $shown з ${groupDigits(it.toLong())}" }
}
