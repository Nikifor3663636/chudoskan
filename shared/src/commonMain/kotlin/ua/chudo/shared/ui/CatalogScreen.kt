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
            menu = graph.repo.siteMenu()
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
    // Як CatalogContent на Android 3.3.28: шапка 64 dp, рядки на картках, «Популярні категорії» — чипами.
    val m = Mine.colors
    Column(Modifier.fillMaxSize().background(m.bg).safeDrawingPadding()) {
        val page = menu?.let { Catalog.page(it, section, group) }
        Row(
            Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            if (section != null) IconButton(onClick = up, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(Res.drawable.ic_redesign_chevron_left), "Назад", Modifier.size(24.dp), tint = m.textSecondary)
            } else Spacer(Modifier.width(12.dp))
            Text(
                page?.title ?: "Каталог", Modifier.weight(1f).padding(start = 4.dp, end = 12.dp),
                fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = m.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        val failed = error
        when {
            failed != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ErrorState(UiError("Каталог не завантажився", failed), null) { attempt++ }
            }
            menu == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = m.text, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
            }
            page == null || menu!!.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ErrorState(UiError("Каталог порожній", "Сайт не віддав жодної категорії. Спробуй пізніше."), null) { attempt++ }
            }
            else -> LazyColumn(Modifier.fillMaxSize()) {
                item { HorizontalDivider(color = m.line) }
                page.all?.let { all ->
                    item(key = "all") { CatalogRow("Усі товари категорії", accent = true, chevron = false) { nav.go(Screen.CatalogProducts(all.name, all.path)) } }
                }
                if (page.popular.isNotEmpty()) item(key = "popular") {
                    Column(
                        Modifier.fillMaxWidth().background(m.card).padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("Популярні категорії", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = m.textTertiary)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            page.popular.forEach { link ->
                                Surface(
                                    onClick = { nav.go(Screen.CatalogProducts(link.name, link.path)) }, shape = RoundedCornerShape(50),
                                    color = m.surface, border = BorderStroke(1.dp, m.line), contentColor = m.text,
                                ) {
                                    Text(
                                        link.name, Modifier.heightIn(min = 40.dp).padding(horizontal = 14.dp, vertical = 10.dp),
                                        fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = m.line)
                }
                items(page.rows, key = { "${it.name}|${it.drill}|${it.open?.path}" }) { row ->
                    CatalogRow(row.name, chevron = row.drill != null) {
                        val open = row.open
                        val drill = row.drill
                        when {
                            drill != null && section == null -> section = drill
                            drill != null -> group = drill
                            open != null -> nav.go(Screen.CatalogProducts(open.name, open.path))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Retry(message: String, onRetry: () -> Unit) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
        AppButton(onClick = onRetry) { Text("Повторити") }
    }
}

@Composable
private fun CatalogRow(name: String, accent: Boolean = false, chevron: Boolean, onClick: () -> Unit) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().background(m.card).clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            name, Modifier.weight(1f), fontSize = 16.sp, lineHeight = 21.sp,
            fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Medium,
            color = if (accent) m.link else m.text, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        if (chevron) Icon(painterResource(Res.drawable.ic_redesign_chevron_right), null, Modifier.size(20.dp), tint = m.textTertiary)
    }
    HorizontalDivider(color = m.line)
}

/** Товари пункту меню, як на сайті («Перші 60 з 2 234»). */
@Composable
fun CatalogProductsScreen(title: String, path: String, nav: Navigator) {
    val graph = LocalGraph.current
    var result by remember { mutableStateOf<Pair<List<ProductSummary>, Int?>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    LaunchedEffect(path, attempt) {
        error = null
        try {
            result = graph.repo.menuProducts(path, title)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.uiMessage()
        }
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopBar(title, onBack = { nav.back() })
        val r = result
        when {
            error != null -> Retry(error!!) { attempt++ }
            r == null -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
            r.first.isEmpty() -> Text("У цій категорії товарів немає.", Modifier.padding(16.dp))
            else -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Catalog.header(r.first.size, r.second)?.let { h -> item { Text(h, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                items(r.first, key = { it.id }) { p -> ProductCard(p) { ProductBrowse.ofKeys(r.first.map { it.urlKey }); nav.go(Screen.Product(p.urlKey, null)) } }
            }
        }
    }
}
