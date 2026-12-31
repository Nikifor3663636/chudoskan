package ua.chudo.shared.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_chevron_left
import ua.chudo.shared.res.ic_redesign_chevron_right
import ua.chudo.shared.res.ic_redesign_layout_grid
import ua.chudo.shared.res.ic_redesign_user
import ua.chudo.shared.res.ic_redesign_package
import ua.chudo.shared.res.ic_redesign_sparkles
import ua.chudo.shared.res.ic_redesign_home
import ua.chudo.shared.res.ic_redesign_boxes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import ua.chudo.shared.core.MenuSection
import ua.chudo.shared.core.ProductSummary
import ua.chudo.shared.data.Catalog

/** «Каталог»: меню сайту розділ → група → пункт; пункт відкриває товари категорії. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CatalogScreen(nav: Navigator) {
    val graph = LocalGraph.current
    var menu by remember { mutableStateOf<List<MenuSection>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    var section by rememberSaveable { mutableStateOf<Int?>(null) }
    var group by rememberSaveable { mutableStateOf<Int?>(null) }
    LaunchedEffect(attempt) {
        error = null
        try {
            menu = ua.chudo.shared.data.instantThenFresh({ graph.repo.savedMenu() }, { menu = it }) { graph.repo.siteMenu() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.uiMessage()
        }
    }
    val up: () -> Unit = {
        when {
            group != null -> group = null
            section != null -> section = null
            else -> nav.back()
        }
    }
    // «Назад» браузера й жест від краю — на рівень вище в меню, як стрілка в шапці.
    androidx.compose.runtime.DisposableEffect(nav) {
        val level = Navigator.InnerBack(active = { section != null }, onBack = up)
        nav.inner.add(level)
        onDispose { nav.inner.remove(level) }
    }
    // Як у прототипі: великий заголовок, рядки — одна біла картка; верхній рівень — з кольоровими значками.
    val m = Mine.colors
    Column(Modifier.fillMaxSize().background(m.bg).safeDrawingPadding()) {
        val page = menu?.let { Catalog.page(it, section, group) }
        if (section != null) {
            ProtoTopBar(onBack = up)
            LargeTitle(page?.title ?: "Каталог")
        } else LargeTitle("Каталог", "Категорії сайту «Чудо Острів»", Modifier.padding(top = 12.dp))
        val failed = error
        when {
            // Збережене меню вже на екрані — воно майже не змінюється, помилку поверх нього не показуємо.
            failed != null && menu == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ErrorState(UiError("Каталог не завантажився", failed), null) { attempt++ }
            }
            menu == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = m.text, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
            }
            page == null || menu!!.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ErrorState(UiError("Каталог порожній", "Сайт не віддав жодної категорії. Спробуй пізніше."), null) { attempt++ }
            }
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp)) {
                // Перед «Конструкторами» — передзамовлення й ексклюзиви: у меню сайту таких розділів немає.
                if (section == null) item(key = "preorder") {
                    Column(Modifier.padding(bottom = 12.dp)) { PreorderCatalogCard { nav.go(Screen.CatalogProducts(ua.chudo.shared.data.PREORDER_TITLE, ua.chudo.shared.data.PREORDER_PATH)) } }
                }
                if (section == null) item(key = "exclusive") {
                    Column(Modifier.padding(bottom = 12.dp)) { ExclusiveCatalogCard { nav.go(Screen.CatalogProducts(ua.chudo.shared.data.EXCLUSIVE_TITLE, ua.chudo.shared.data.EXCLUSIVE_PATH)) } }
                }
                page.all?.let { all ->
                    item(key = "all") {
                        GroupItem(0, 1, Modifier.padding(bottom = 12.dp)) {
                            GroupRow("Усі товари категорії", icon = Res.drawable.ic_redesign_layout_grid, titleColor = m.link) { nav.go(Screen.CatalogProducts(all.name, all.path)) }
                        }
                    }
                }
                if (page.popular.isNotEmpty()) item(key = "popular") {
                    Column(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                        GroupLabel("Популярні категорії", Modifier.padding(start = 16.dp))
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            page.popular.forEach { link ->
                                ProtoChip(link.name, false, { nav.go(Screen.CatalogProducts(link.name, link.path)) })
                            }
                        }
                    }
                }
                val top = section == null
                val n = page.rows.size
                itemsIndexed(page.rows, key = { _, it -> "${it.name}|${it.drill}|${it.open?.path}" }) { i, row ->
                    GroupItem(i, n) {
                        val (bg, tint) = categoryTone(i)
                        GroupRow(row.name, icon = if (top) CATEGORY_ICONS[i % CATEGORY_ICONS.size] else null, iconBg = bg, iconTint = tint, onClick = {
                            val open = row.open
                            val drill = row.drill
                            when {
                                drill != null && section == null -> section = drill
                                drill != null -> group = drill
                                open != null -> nav.go(Screen.CatalogProducts(open.name, open.path))
                            }
                        }, trailing = { if (row.drill != null) RowChevron() })
                    }
                }
            }
        }
    }
}

private val CATEGORY_ICONS = listOf(
    Res.drawable.ic_redesign_layout_grid, Res.drawable.ic_redesign_user, Res.drawable.ic_redesign_package,
    Res.drawable.ic_redesign_sparkles, Res.drawable.ic_redesign_home, Res.drawable.ic_redesign_boxes,
)

@Composable
private fun Retry(message: String, onRetry: () -> Unit) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AppButton(onClick = onRetry) { Text("Повторити") }
    }
}

/** Товари пункту меню, як на сайті («Перші 60 з 2 234»). */
@Composable
fun CatalogProductsScreen(title: String, path: String, nav: Navigator) {
    val graph = LocalGraph.current
    var result by remember { mutableStateOf<Pair<List<ProductSummary>, Int?>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    var refreshing by remember { mutableStateOf(true) }
    LaunchedEffect(path, attempt) {
        error = null
        refreshing = true
        try {
            // Список із минулого разу — одразу; ціни й наявність сайт оновить за мить.
            result = ua.chudo.shared.data.instantThenFresh({ graph.repo.savedMenuProducts(path) }, { result = it }) { graph.repo.menuProducts(path, title) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.uiMessage()
        }
        refreshing = false
    }
    val m = Mine.colors
    // У передзамовленнях залишків магазину не показуємо.
    val own = rememberShopStock(if (path == ua.chudo.shared.data.PREORDER_PATH) emptyList() else result?.first.orEmpty().map { it.article })
    Column(Modifier.fillMaxSize().background(m.bg).safeDrawingPadding()) {
        ProtoTopBar(onBack = { nav.back() })
        val r = result
        LargeTitle(title, r?.let { Catalog.header(it.first.size, it.second) })
        if (r != null) RefreshLine(refreshing)
        when {
            error != null && r?.first.isNullOrEmpty() -> Retry(error!!) { attempt++ }
            r == null -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp), color = m.accent)
            r.first.isEmpty() -> Text(when {
                ua.chudo.shared.data.PromoGoods.parse(path) != null -> "Товарів цієї акції на сайті немає."
                path == ua.chudo.shared.data.PREORDER_PATH -> "Передзамовлень на сайті зараз немає."
                else -> "У цій категорії товарів немає."
            }, Modifier.padding(16.dp), color = m.textSecondary)
            else -> LazyColumn(contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp)) {
                if (error != null) item(key = "stale") { StaleNote("Список із минулого разу: сайт не відповів.") { attempt++ } }
                itemsIndexed(r.first, key = { _, it -> it.id }) { i, p ->
                    GroupItem(i, r.first.size) { ProductCard(p, own[ua.chudo.shared.data.stockArticleKey(p.article)]) { ProductBrowse.ofKeys(r.first.map { it.urlKey }); nav.go(Screen.Product(p.urlKey, null)) } }
                }
            }
        }
    }
}
