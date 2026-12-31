package ua.chudo.scanner.ui.product

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ua.chudo.scanner.data.AppPrefs
import ua.chudo.scanner.data.ChudoRepository
import ua.chudo.scanner.data.Cart
import ua.chudo.scanner.data.HistoryItem
import ua.chudo.scanner.data.instantThenFresh
import ua.chudo.scanner.ui.common.UiError
import ua.chudo.scanner.ui.common.toUiError
import uniffi.chudo_core.ProductDetails
import uniffi.chudo_core.ShopAvailability

sealed interface ShopsState {
    data object Loading : ShopsState
    data class Loaded(val shops: List<ShopAvailability>) : ShopsState
    data class Failed(val error: UiError) : ShopsState
}

data class ProductUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    /** На екрані вже картка з даних телефона, а сайт іще відповідає. */
    val updating: Boolean = false,
    val product: ProductDetails? = null,
    val error: UiError? = null,
    val shops: ShopsState = ShopsState.Loading,
    /** Штрихкод, найденный через открытую базу и ещё не привязанный. */
    val barcodeToRemember: String? = null,
)

class ProductViewModel(
    private val repo: ChudoRepository,
    private val prefs: AppPrefs,
    val urlKey: String,
    barcode: String?,
    scanned: String?,
) : ViewModel() {
    constructor(repo: ChudoRepository, prefs: AppPrefs, handle: SavedStateHandle) : this(
        repo, prefs, checkNotNull(handle["urlKey"]), handle["bc"], handle["scanned"],
    )

    /** Штрихкод, по которому открыли товар (для ценника). */
    val barcode: String? = barcode?.takeIf { it.isNotBlank() }

    val highlightBarcode: String? = scanned ?: this.barcode

    private val _state = MutableStateFlow(
        ProductUiState(barcodeToRemember = this.barcode?.takeIf { prefs.rememberedProduct(it) != urlKey })
    )
    val state = _state.asStateFlow()
    private var shopsJob: Job? = null

    init {
        load()
        viewModelScope.launch { prefs.region.drop(1).collect { loadShops() } }
    }

    fun load(refresh: Boolean = false) = viewModelScope.launch {
        _state.update { it.copy(loading = it.product == null, refreshing = refresh, updating = !refresh, error = null) }
        try {
            // Картка — одразу з того, що вже є на телефоні: залишки, ціни й магазини питаємо одночасно з сайтом, а не після нього.
            val p = instantThenFresh(
                saved = { if (_state.value.product == null) repo.savedDetails(urlKey) else null },
                show = { card ->
                    _state.update { it.copy(loading = false, product = card) }
                    loadShops()
                },
            ) { repo.details(urlKey, refresh) }
            // Магазини вже питаємо для показаної картки — вдруге лише коли оновлюють вручну чи минулого разу не вийшло.
            val asked = !refresh && _state.value.product?.id == p.id && _state.value.shops !is ShopsState.Failed
            _state.update { it.copy(loading = false, refreshing = false, updating = false, product = p) }
            prefs.addToHistory(HistoryItem(p.urlKey, p.name, p.article, p.images.firstOrNull(), Cart.kop(p.price?.finalPrice), p.id, p.labels, p.price?.discountPercent ?: 0.0))
            if (!asked) loadShops()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Товару на сайті вже немає — показаної зі збережених картки не лишаємо.
            val gone = e is uniffi.chudo_core.CoreException.NotFound
            _state.update { it.copy(loading = false, refreshing = false, updating = false, product = it.product.takeUnless { gone }, error = e.toUiError()) }
        }
    }

    fun loadShops() {
        val id = _state.value.product?.id ?: return
        shopsJob?.cancel()
        shopsJob = viewModelScope.launch {
            _state.update { it.copy(shops = ShopsState.Loading) }
            val next = try {
                ShopsState.Loaded(repo.shops(id, prefs.region.value.code))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ShopsState.Failed(e.toUiError())
            }
            _state.update { it.copy(shops = next) }
        }
    }

    fun rememberBarcode() {
        val bc = _state.value.barcodeToRemember ?: return
        prefs.rememberBarcode(bc, urlKey)
        _state.update { it.copy(barcodeToRemember = null) }
    }

    fun dismissRemember() = _state.update { it.copy(barcodeToRemember = null) }
}
