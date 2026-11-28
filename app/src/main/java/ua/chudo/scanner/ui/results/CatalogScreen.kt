package ua.chudo.scanner.ui.results

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import ua.chudo.scanner.R
import ua.chudo.scanner.chudoApp
import ua.chudo.scanner.data.ChudoRepository
import ua.chudo.scanner.ui.common.ErrorState
import ua.chudo.scanner.ui.common.UiError
import ua.chudo.scanner.ui.common.toUiError
import ua.chudo.scanner.ui.theme.Mine
import uniffi.chudo_core.MenuLink
import uniffi.chudo_core.MenuSection

sealed interface CatalogState {
    data object Loading : CatalogState
    data class Done(val menu: List<MenuSection>) : CatalogState
    data class Failed(val error: UiError) : CatalogState
}

/** Без мережі чи при збої сайту — стан помилки з «Спробувати ще раз», а не порожній список. */
internal suspend fun loadCatalog(load: suspend () -> List<MenuSection>): CatalogState = try {
    CatalogState.Done(load())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    CatalogState.Failed(e.toUiError())
}

internal class CatalogViewModel(private val load: suspend () -> List<MenuSection>) : ViewModel() {
    private val _state = MutableStateFlow<CatalogState>(CatalogState.Loading)
    val state = _state.asStateFlow()
    private var job: Job? = null

    init { reload() }

    fun reload() {
        job?.cancel()
        job = viewModelScope.launch {
            _state.value = CatalogState.Loading
            _state.value = loadCatalog(load)
        }
    }

    companion object {
        fun from(repository: ChudoRepository) = CatalogViewModel { repository.siteMenu() }
    }
}

/** «1284» → «1 284» з нерозривним пробілом, як у макеті. */
fun groupDigits(n: Long): String = n.toString().reversed().chunked(3).joinToString(" ").reversed()

/** Заголовок товарів категорії: сторінка менша за категорію — «Перші 60 з 2 234». */
fun categoryHeader(shown: Int, total: Int?): String? =
    total?.takeIf { it > shown }?.let { "Перші $shown з ${groupDigits(it.toLong())}" }

/** Рядок сторінки каталогу: або відкриває товари ([open]), або веде глибше ([drill] — індекс). */
data class CatalogEntry(val name: String, val open: MenuLink? = null, val drill: Int? = null)

/**
 * Одна сторінка меню, як у мобільній версії сайту.
 * [all] — «Усі товари категорії» (відкриває розділ чи групу цілком), [popular] — «Популярні категорії».
 */
data class CatalogPage(
    val title: String,
    val all: MenuLink?,
    val popular: List<MenuLink>,
    val rows: List<CatalogEntry>,
)

/** Сторінка за вибраним розділом і групою; неіснуючі індекси — вище на рівень. */
fun catalogPage(menu: List<MenuSection>, section: Int?, group: Int?): CatalogPage {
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
    return CatalogPage(s.name, MenuLink(s.name, s.path), s.popular, rows)
}

@Composable
fun CatalogScreen(onBack: () -> Unit, onOpen: (MenuLink) -> Unit) {
    val app = LocalContext.current.chudoApp
    val vm: CatalogViewModel = viewModel(factory = viewModelFactory { initializer { CatalogViewModel.from(app.repository) } })
    val state by vm.state.collectAsStateWithLifecycle()
    var section by rememberSaveable { mutableStateOf<Int?>(null) }
    var group by rememberSaveable { mutableStateOf<Int?>(null) }
    fun up() {
        if (group != null) group = null else section = null
    }
    BackHandler(enabled = section != null) { up() }
    CatalogContent(
        state, section, group,
        onBack = { if (section != null) up() else onBack() },
        onRetry = vm::reload,
        onOpen = onOpen,
        onDrill = { i -> if (section == null) section = i else group = i },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CatalogContent(
    state: CatalogState,
    section: Int?,
    group: Int?,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onOpen: (MenuLink) -> Unit,
    onDrill: (Int) -> Unit,
) {
    val m = Mine.colors
    val page = (state as? CatalogState.Done)?.let { catalogPage(it.menu, section, group) }
    Column(Modifier.fillMaxSize().background(m.bg).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(R.drawable.ic_redesign_chevron_left), "Назад", Modifier.size(24.dp), tint = m.textSecondary)
            }
            Text(
                page?.title ?: "Каталог", Modifier.weight(1f).padding(start = 4.dp, end = 12.dp),
                fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = m.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        when (state) {
            CatalogState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = m.text, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
            }
            is CatalogState.Failed -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ErrorState(state.error, null, onRetry)
            }
            is CatalogState.Done -> if (state.menu.isEmpty() || page == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    ErrorState(UiError("Каталог порожній", "Сайт не віддав жодної категорії. Спробуй пізніше."), null, onRetry)
                }
            } else LazyColumn(Modifier.fillMaxSize()) {
                item { HorizontalDivider(color = m.line) }
                page.all?.let { all ->
                    item(key = "all") { CatalogRow("Усі товари категорії", accent = true, chevron = false) { onOpen(all) } }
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
                                    onClick = { onOpen(link) }, shape = RoundedCornerShape(50), color = m.surface,
                                    border = BorderStroke(1.dp, m.line), contentColor = m.text,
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
                        row.drill?.let(onDrill) ?: row.open?.let(onOpen)
                    }
                }
            }
        }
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
        if (chevron) Icon(painterResource(R.drawable.ic_redesign_chevron_right), null, Modifier.size(20.dp), tint = m.textTertiary)
    }
    HorizontalDivider(color = m.line)
}
