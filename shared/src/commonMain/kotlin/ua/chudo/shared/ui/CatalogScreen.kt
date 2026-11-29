package ua.chudo.shared.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        val page = menu?.let { Catalog.page(it, section, group) }
        TopBar(page?.title ?: "Каталог", onBack = if (section == null) null else up)
        when {
            error != null -> Retry(error!!) { attempt++ }
            page == null -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
                page.all?.let { all ->
                    item { CatalogRow("Усі товари: ${all.name}", accent = true, chevron = false) { nav.go(Screen.CatalogProducts(all.name, all.path)) } }
                }
                if (page.popular.isNotEmpty()) {
                    item { SectionTitle("Популярні категорії") }
                    items(page.popular) { link -> CatalogRow(link.name, chevron = false) { nav.go(Screen.CatalogProducts(link.name, link.path)) } }
                    item { SectionTitle("Усі категорії") }
                }
                items(page.rows) { row ->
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
private fun SectionTitle(text: String) {
    Text(text, Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.titleMedium)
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
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            name, Modifier.weight(1f), fontSize = 17.sp,
            fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Normal,
            color = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
        if (chevron) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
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
                items(r.first, key = { it.id }) { p -> ProductCard(p) { nav.go(Screen.Product(p.urlKey, null)) } }
            }
        }
    }
}
