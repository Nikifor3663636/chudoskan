package ua.chudo.shared.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import coil3.network.ktor3.KtorNetworkFetcherFactory
import ua.chudo.shared.KeyValueStore
import ua.chudo.shared.auth.AuthRepository
import ua.chudo.shared.auth.AuthState
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.createHttpClient
import ua.chudo.shared.passkeyCreate
import ua.chudo.shared.passkeyGet
import ua.chudo.shared.passkeyHost
import ua.chudo.shared.data.ChudoRepository
import ua.chudo.shared.data.Prefs
import ua.chudo.shared.data.SiteClient
import ua.chudo.shared.data.LargeStore
import ua.chudo.shared.data.OfflineStock
import ua.chudo.shared.data.deviceOnline

/** Всё приложение — один контейнер (как ChudoApp на Android). */
@OptIn(kotlin.time.ExperimentalTime::class)
class AppGraph {
    val kv = KeyValueStore()
    val http = createHttpClient()
    val prefs = Prefs(kv)
    val large = LargeStore()
    private val site = SiteClient(http) { siteCopy }
    val repo = ChudoRepository(site, prefs, large) { siteBadges.state.value }
    /** «Ексклюзив», «Передзамовлення» й акції брендів 1+1=3 / 2=3 — як на сайті. */
    val siteBadges = ua.chudo.shared.data.SiteBadgesStore(
        { kv.get("site-badges") }, { kv.put("site-badges", it) }, site::getHtml, { site.graphql(it) },
        kotlin.time.Clock.System.now().toEpochMilliseconds(),
    )
    /** Мітки сайту для рядків «Залишків». */
    val stockMarks = ua.chudo.shared.data.StockMarks(repo::searchEach)
    val auth = AuthRepository(http, kv)
        .also { it.highlightCache = ua.chudo.shared.data.ResponseCache(large, "highlights", 150) }
    /** Повна копія каталогу сайту для роботи без інтернету (лише де сховище вміщає десятки МБ — браузер). */
    val siteCopy: ua.chudo.shared.data.SiteCopy? by lazy {
        if (ua.chudo.shared.data.bigStorage) ua.chudo.shared.data.SiteCopy(large, auth::restRpc, auth::restGet) else null
    }
    val offlineStock = OfflineStock(auth, large)
    /** Прив'язка iPhone (веб): ключ входу Face ID через шлюз пристроїв. */
    val deviceKey = ua.chudo.shared.data.DeviceKeyRepository(
        http, auth::bearer, ::passkeyHost, ::passkeyCreate, ::passkeyGet,
    ) { ua.chudo.shared.deviceDescription }
    val promoSheet = ua.chudo.shared.data.PromoSheet(http, large)
    val stock = ua.chudo.shared.data.NetworkStock(auth)
    val shopAdmin = ua.chudo.shared.data.ShopAdmin(auth)
    /** Стрічка дій для адмінки (скани, пошук, товари, кошик, друк, екрани) — пакетами на сервер. */
    val trail = ua.chudo.shared.data.ActionTrail(send = { batch ->
        auth.supabaseRpc("log_staff_activity", kotlinx.serialization.json.buildJsonObject {
            put("p_events", batch)
            put("p_device", kotlinx.serialization.json.JsonPrimitive(ua.chudo.shared.deviceDescription))
        })
    })
    val cart = ua.chudo.shared.data.CartRepository(kv, repo, stock, trail)
    /** «Переслати касиру»: кошики продавців для касирів, «прочитано» — на сервері. */
    val handoffs = ua.chudo.shared.data.CartHandoffs(auth::supabaseRpc)
    /** Фото з сайту для рядків 1С (за артикулом, штрихкодом або назвою фото). */
    val images = ua.chudo.shared.data.SiteImages(local = { c, a -> siteCopy?.photo(c, a) }) { q -> repo.search(q, 10) }
    /** Замовлення на самовивіз — як на Android (поки демо-дані). */
    val orders = ua.chudo.shared.data.OrdersRepository(rpc = auth::supabaseRpc)
    /** Історія операцій і сповіщення на пристрої, як на Android. */
    val activity = ua.chudo.shared.data.ActivityLog(kv)
    /** Пакет «Друк цінників» (сканер «Цінник», залишки). */
    val tags = TagQueue(kv::get) { k, v -> kv.put(k, v) }
    /** Смужка «Останні» на сканері. */
    val recentScans = ua.chudo.shared.data.RecentScansRepository(kv)
}

val LocalGraph = staticCompositionLocalOf<AppGraph> { error("AppGraph не задано") }

/** Співробітник, що увійшов (для залишків свого магазину). */
val LocalEmployee = staticCompositionLocalOf<Employee?> { null }

/** Экраны приложения; навигация — простой стек (одинаково на Android и iOS). */
sealed interface Screen {
    data object Home : Screen
    data object Scan : Screen
    data class Results(val query: String) : Screen

    /** Після скану: залишок свого магазину, ціна, «Картка товару» / «Сканувати далі». */
    data class ScanResult(val code: String) : Screen

    /** Вкладка «Залишки»: товари свого магазину (адміни мережі — будь-якого). */
    data object Stock : Screen

    /** «Мій магазин» — для адміна магазину й адміна мережі. */
    data object MyShop : Screen

    /** Кошик покупця й сканер для нього (код одразу в кошик). */
    data object Cart : Screen
    data object ScanCart : Screen
    /** «Замовлення» і сканер для збирання (код повертається через [Navigator.orderCode]). */
    data object Orders : Screen
    data object ScannerSettings : Screen
    data object History : Screen
    data object Team : Screen
    data object Printers : Screen
    data object Changes : Screen
    data object Notifications : Screen
    data object ScanOrder : Screen
    data object ScanStock : Screen
    /** Сканер одразу в режимі «Цінник». */
    data object ScanPrice : Screen
    /** «Друк цінників» — пакет вибраних і відсканованих товарів. */
    data object Labels : Screen

    /** Каталог за меню сайту й товари пункту меню. */
    data object Catalog : Screen
    data class CatalogProducts(val title: String, val path: String) : Screen
    data class Product(val urlKey: String, val barcode: String?, val scanned: String? = null) : Screen

    /** Товар із залишків свого магазину (працює без мережі). */
    data class StockItem(val barcode: String) : Screen
    data object Profile : Screen
    /** «Прив'язка iPhone (Face ID)» — веб-застосунок. */
    data object DeviceKey : Screen
    /** «Нещодавні» — переглянуті товари (з головної, «Історія»). */
    data object Recent : Screen
    /** «Новинки» / «Акції»: [kind] — new | promo. */
    data class Highlights(val kind: String = "new") : Screen

}

class Navigator(start: Screen) {
    val stack = mutableStateListOf(start)
    val current get() = stack.last()
    fun go(s: Screen) {
        if (s == Screen.Orders) { openedOrder = null; ordersHistory = false }
        stack.add(s)
    }

    var orderCode by mutableStateOf<String?>(null)
    /** Відкрите замовлення: переживає перехід у картку товару й назад. */
    var openedOrder by mutableStateOf<String?>(null)
    /** У «Замовленнях» відкрито вкладку «Історія». */
    var ordersHistory by mutableStateOf(false)
    /** Код зі сканера для вкладки «Залишки». */
    var stockCode by mutableStateOf<String?>(null)
    /** «Ви шукали»: останні запити цієї сесії, як на Android. */
    var searchHistory by mutableStateOf<List<String>>(emptyList())
    /** Заменить верхний экран (результаты → карточка товара). */
    fun replace(s: Screen) { stack[stack.lastIndex] = s }
    fun back(): Boolean = if (stack.size > 1) { stack.removeAt(stack.lastIndex); true } else false

    /** Внутрішні рівні екрана (каталог: розділ → група): системне «Назад» спершу закриває їх. */
    class InnerBack(val active: () -> Boolean, val onBack: () -> Unit)
    val inner = mutableStateListOf<InnerBack>()
    /** Глибина для «Назад» браузера: екрани стеку й відкриті внутрішні рівні. */
    val backDepth: Int get() = stack.size + inner.count { it.active() }
    fun canSystemBack(): Boolean = backDepth > 1
    /** «Назад» браузера чи жест від краю: внутрішній рівень, інакше попередній екран. */
    fun systemBack() {
        val level = inner.lastOrNull { it.active() }
        if (level != null) level.onBack() else back()
    }
    fun home() { openedOrder = null; while (stack.size > 1) stack.removeAt(stack.lastIndex) }

    /** Вкладка нижньої панелі: стек починається з неї (як на Android). */
    fun tab(t: MainTab) { openedOrder = null; stack.clear(); stack.add(t.screen) }
}

/** Точка входа общего UI: iOS — MainViewController, Android — setContent { App() }. */
@Composable
fun App(onSurfaceColor: (androidx.compose.ui.graphics.Color) -> Unit = {}) {
    val graph = remember { AppGraph() }
    setSingletonImageLoaderFactory { ctx ->
        ImageLoader.Builder(ctx).components { add(KtorNetworkFetcherFactory(httpClient = { graph.http })) }.build()
    }
    val theme by graph.prefs.theme.collectAsStateWithLifecycle()
    ChudoTheme(theme) {
        // Веб: смуга під полоскою «Додому» iPhone — того ж кольору, що й нижня панель.
        val surface = MaterialTheme.colorScheme.surface
        LaunchedEffect(surface) { onSurfaceColor(surface) }
        CompositionLocalProvider(LocalGraph provides graph) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                val state by graph.auth.state.collectAsStateWithLifecycle()
                val pause = rememberMaintenance((state as? AuthState.Ready)?.employee?.uid)
                if (pause?.blocks == true) { MaintenancePage(pause.text); return@Surface }
                when (val s = state) {
                    is AuthState.Ready -> DeviceKeyGate(s.employee) {
                        if (s.employee.mustChangePassword) TemporaryPasswordScreen(s.employee) else MainScreens(s.employee)
                    }
                    else -> AuthScreen(s)
                }
            }
        }
    }
}

/**
 * «Технічна перерва»: питаємо сервер при запуску, після входу і раз на хвилину (під час перерви — кожні 30 с).
 * Немає мережі чи відповіді — лишаємо останній відомий стан.
 */
@Composable
private fun rememberMaintenance(uid: String?): ua.chudo.shared.data.Maintenance? {
    val graph = LocalGraph.current
    var pause by remember { mutableStateOf<ua.chudo.shared.data.Maintenance?>(null) }
    LaunchedEffect(uid) {
        while (true) {
            try {
                graph.auth.maintenance()?.let { pause = it }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
            }
            kotlinx.coroutines.delay(if (pause?.blocks == true) 30_000L else 60_000L)
        }
    }
    return pause
}

@Composable
@OptIn(kotlin.time.ExperimentalTime::class)
private fun MainScreens(employee: Employee) {
    val graph = LocalGraph.current
    val nav = remember(employee.uid) { Navigator(Screen.Home) }
    // Повідомлення адміна мережі — вікном (Safari не показує системних сповіщень).
    NoticeDialogs(employee.uid)
    // Кожен відкритий екран (пошук, товар, каталог…) — у стрічку дій адмінки.
    val shown = nav.current
    LaunchedEffect(shown) { graph.trail.add(trailFor(shown)) }
    // Поиск и наличие сразу в городе сотрудника.
    LaunchedEffect(employee.uid) {
        if (employee.region.isNotEmpty() && graph.prefs.region.value.code != employee.region) graph.prefs.setRegion(employee.region)
    }
    // Залишки свого магазину на пристрої: одразу зі сховища, далі — оновлення, поки є мережа.
    // Мережа повернулася після запуску без неї — перечитуємо анкету.
    LaunchedEffect(employee.uid, employee.shopId) {
        graph.cart.attach(employee.shopId)
        graph.tags.attach("${employee.uid}|${employee.shopId}")
        // Сортуємо список свого магазину заздалегідь — кнопка «Залишки» потім відкривається одразу.
        graph.offlineStock.load(employee.shopId)?.ownLines
        var wasOnline = false
        while (true) {
            val online = deviceOnline()
            if (online && !wasOnline) {
                graph.auth.refresh()
                graph.offlineStock.refreshIfStale(employee.shopId)
                graph.offlineStock.snapshot.value?.ownLines
            }
            wasOnline = online
            kotlinx.coroutines.delay(15_000)
        }
    }
    // Копія сайту для роботи без інтернету: зміни за ніч — раз на 12 год, окремо, щоб не гальмувати решту.
    LaunchedEffect(employee.uid) {
        val copy = graph.siteCopy ?: return@LaunchedEffect
        // Не одразу після запуску: спершу головний екран, пошук і залишки.
        kotlinx.coroutines.delay(2 * 60_000L)
        while (true) {
            if (deviceOnline()) copy.syncIfDue(kotlin.time.Clock.System.now().toEpochMilliseconds())
            kotlinx.coroutines.delay(30 * 60_000L)
        }
    }
    // Мітки «Ексклюзив» і 1+1=3: трохи згодом після запуску, далі — раз на 6 год.
    LaunchedEffect(employee.uid) {
        kotlinx.coroutines.delay(5_000L)
        while (true) {
            if (deviceOnline()) graph.siteBadges.refreshIfDue(kotlin.time.Clock.System.now().toEpochMilliseconds())
            kotlinx.coroutines.delay(30 * 60_000L)
        }
    }
    val badges by graph.siteBadges.state.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalEmployee provides employee, LocalSiteBadges provides badges) { Screens(nav, employee) }
}

@Composable
private fun Screens(nav: Navigator, employee: Employee) {
    val graph = LocalGraph.current
    val tab = MainTab.of(nav.current)
    // «Назад» браузера (кнопка, жест Safari) — на попередній екран, а не геть із застосунку.
    ua.chudo.shared.SystemBack(nav.backDepth, canGoBack = nav::canSystemBack, onBack = nav::systemBack)
    androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().edgeSwipeBack(nav::systemBack)) {
    // Переходи як у прототипі: глибина стеку до й після зміни задає напрям.
    val depth = nav.stack.size
    val lastDepth = androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(depth) }
    androidx.compose.runtime.SideEffect { lastDepth.intValue = depth }
    AnimatedContent(
        nav.current, Modifier.weight(1f),
        transitionSpec = { navTransform(navMotion(lastDepth.intValue, depth, MainTab.of(initialState) != null && MainTab.of(targetState) != null)) },
        label = "nav",
    ) { screen ->
        when (screen) {
            Screen.Home -> HomeScreen(nav)
            Screen.Scan -> ScanHubScreen(employee, nav)
            is Screen.Results -> ResultsScreen(screen.query, nav)
            is Screen.ScanResult -> ScanResultScreen(screen.code, employee, nav)
            is Screen.Product -> ProductScreen(screen.urlKey, screen.barcode, nav, screen.scanned)
            is Screen.StockItem -> StockItemScreen(screen.barcode, nav)
            Screen.Stock -> StockScreen(employee, nav)
            Screen.MyShop -> if (resetsPasswords(employee)) MyShopScreen(employee, nav, passwordsOnly = !managesStaff(employee)) else androidx.compose.runtime.LaunchedEffect(Unit) { nav.back() }
            Screen.Cart -> CartScreen(nav)
            Screen.ScanCart -> ScanHubScreen(employee, nav, ScanTab.CART)
            Screen.Orders -> OrdersScreen(employee, nav)
            Screen.ScannerSettings -> ScannerSettingsScreen(employee, nav)
            Screen.History -> ActivityScreen(employee, nav, notifications = false)
            Screen.Team -> TeamScreen(employee, nav)
            Screen.Printers -> PrintersScreen(employee, nav)
            Screen.Changes -> ChangesScreen(onBack = { nav.back() })
            Screen.Notifications -> ActivityScreen(employee, nav, notifications = true)
            Screen.ScanOrder -> ScanScreen(nav) { code -> nav.orderCode = code; nav.back() }
            Screen.ScanStock -> ScanScreen(nav) { code -> nav.stockCode = code; nav.back() }
            Screen.ScanPrice -> ScanHubScreen(employee, nav, ScanTab.PRICE)
            Screen.Labels -> LabelBatchScreen(nav)
            Screen.Catalog -> CatalogScreen(nav)
            is Screen.CatalogProducts -> CatalogProductsScreen(screen.title, screen.path, nav)
            Screen.Profile -> ProfileScreen(employee, nav)
            Screen.DeviceKey -> DeviceKeyScreen(employee, onBack = { nav.back() })
            Screen.Recent -> RecentScreen(nav)
            is Screen.Highlights -> HighlightsScreen(nav, screen.kind)
        }
    }
    // На вкладці «Залишки» скан шукає код у залишках (як на Android: scan?mode=stock).
    if (tab != null) BottomBar(
        tab, onTab = nav::tab,
        onScan = { nav.go(if (tab == MainTab.STOCK) Screen.ScanStock else Screen.Scan) },
        scanLabel = if (tab == MainTab.STOCK) "Сканувати для пошуку залишків" else "Сканувати товар",
    )
    }
}
