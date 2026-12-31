package ua.chudo.scanner.ui.results

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.itemsIndexed
import ua.chudo.scanner.ui.common.*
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

internal class CatalogViewModel(
    /** Меню, збережене раніше, — показати, поки сайт віддає свіже (його головна сторінка — пів мегабайта). */
    private val saved: suspend () -> List<MenuSection>? = { null },
    private val load: suspend () -> List<MenuSection>,
) : ViewModel() {
    private val _state = MutableStateFlow<CatalogState>(CatalogState.Loading)
    val state = _state.asStateFlow()
    private var job: Job? = null

    init { reload() }

    fun reload() {
        job?.cancel()
        job = viewModelScope.launch {
            _state.value = CatalogState.Loading
            val next = loadCatalog { ua.chudo.scanner.data.instantThenFresh(saved, { _state.value = CatalogState.Done(it) }, load) }
            // Збережене меню вже на екрані — воно майже не змінюється, помилку поверх нього не показуємо.
            if (next is CatalogState.Done || _state.value !is CatalogState.Done) _state.value = next
        }
    }

    companion object {
        fun from(repository: ChudoRepository) = CatalogViewModel({ repository.saved(ua.chudo.scanner.data.INSTANT_MENU_MS) { siteMenu() } }) { repository.siteMenu() }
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
    val top = section == null
    Column(Modifier.fillMaxSize().background(m.bg).statusBarsPadding()) {
        // Як у прототипі: кругла «Назад», під нею великий заголовок.
        ProtoTopBar(onBack = onBack)
        if (top) LargeTitle("Каталог", "Категорії сайту «Чудо Острів»")
        else LargeTitle(page?.title ?: "Каталог")
        Spacer(Modifier.height(12.dp))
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
            } else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                // Перед «Конструкторами» — передзамовлення й ексклюзиви: у меню сайту таких розділів немає.
                if (section == null) item(key = "preorder") {
                    Column(Modifier.padding(bottom = 12.dp)) { ua.chudo.scanner.ui.product.PreorderCatalogCard { onOpen(MenuLink(ua.chudo.scanner.data.PREORDER_TITLE, ua.chudo.scanner.data.PREORDER_PATH)) } }
                }
                if (section == null) item(key = "exclusive") {
                    Column(Modifier.padding(bottom = 12.dp)) { ua.chudo.scanner.ui.product.ExclusiveCatalogCard { onOpen(MenuLink(ua.chudo.scanner.data.EXCLUSIVE_TITLE, ua.chudo.scanner.data.EXCLUSIVE_PATH)) } }
                }
                page.all?.let { all ->
                    item(key = "all") {
                        GroupItem(0, 1, Modifier.padding(bottom = 12.dp)) {
                            GroupRow("Усі товари категорії", icon = R.drawable.ic_redesign_layout_grid, titleColor = m.link, trailing = {}, onClick = { onOpen(all) })
                        }
                    }
                }
                if (page.popular.isNotEmpty()) item(key = "popular") {
                    Column(Modifier.padding(bottom = 4.dp)) {
                        GroupLabel("Популярні категорії", Modifier.padding(start = 16.dp))
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            page.popular.forEach { link -> ProtoChip(link.name, false, { onOpen(link) }) }
                        }
                    }
                }
                val n = page.rows.size
                itemsIndexed(page.rows, key = { _, it -> "${it.name}|${it.drill}|${it.open?.path}" }) { i, row ->
                    GroupItem(i, n) {
                        val (bg, tint) = categoryTone(i)
                        GroupRow(
                            row.name, icon = if (top) CATEGORY_ICONS[i % CATEGORY_ICONS.size] else null, iconBg = bg, iconTint = tint,
                            trailing = { if (row.drill != null) RowChevron() },
                            onClick = { row.drill?.let(onDrill) ?: row.open?.let(onOpen) },
                        )
                    }
                }
            }
        }
    }
}

private val CATEGORY_ICONS = listOf(
    R.drawable.ic_redesign_layout_grid, R.drawable.ic_redesign_user, R.drawable.ic_redesign_package,
    R.drawable.ic_redesign_sparkles, R.drawable.ic_redesign_home, R.drawable.ic_redesign_boxes,
)
