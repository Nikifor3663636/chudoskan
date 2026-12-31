package ua.chudo.scanner

import androidx.core.content.edit
import android.app.Application
import android.content.Context
import com.google.firebase.firestore.FirebaseFirestore
import io.github.jan.supabase.postgrest.postgrest
import okhttp3.OkHttpClient
import ua.chudo.scanner.data.AppPrefs
import ua.chudo.scanner.data.AuthRepository
import ua.chudo.scanner.data.ShopStockRepository
import ua.chudo.scanner.data.ChudoRepository
import ua.chudo.scanner.data.SiteClient
import ua.chudo.scanner.data.WebViewFetcher
import java.util.concurrent.TimeUnit

/** Ручной DI: всё приложение — один контейнер. */
class ChudoApp : Application(), coil.ImageLoaderFactory {
    /** Фото товарів: збережене на пристрої показуємо завжди, навіть без інтернету (заголовки кешу сайту не зважаємо). */
    override fun newImageLoader(): coil.ImageLoader = coil.ImageLoader.Builder(this)
        .respectCacheHeaders(false)
        .components { add(ua.chudo.scanner.data.PhotoPackInterceptor({ photoPack }, ::hasInternet)) }
        .diskCache { coil.disk.DiskCache.Builder().directory(cacheDir.resolve("image_cache")).maxSizeBytes(300L * 1024 * 1024).build() }
        .build()

    override fun onCreate() {
        super.onCreate()
        // «Новинки»/«Акції» без інтернету — зі збережених списків.
        ua.chudo.scanner.data.ProductHighlights.cache = responseCache
        // Повідомлення адміна мережі — системним сповіщенням, перевірка раз на 15 хв.
        // Не в головному потоці: база WorkManager відкривається з диска, а перший екран на неї не чекає.
        kotlin.concurrent.thread(name = "startup") { runCatching { ua.chudo.scanner.data.Notices.schedule(this) } }
    }

    val prefs by lazy {
        AppPrefs(this).also { p ->
            p.onActivity = { kind, title, detail -> ua.chudo.scanner.data.Trail.forActivity(kind, title, detail)?.let(trail::add) }
        }
    }

    /** Стрічка дій для адмінки (скани, пошук, товари, кошик, друк, екрани) — пакетами на сервер. */
    val trail by lazy {
        ua.chudo.scanner.data.ActionTrail(send = { batch ->
            if (ua.chudo.scanner.data.Backend.isSupabase) {
                ua.chudo.scanner.data.Supabase.client.postgrest.rpc("log_staff_activity", kotlinx.serialization.json.buildJsonObject {
                    put("p_events", batch)
                    put("p_device", kotlinx.serialization.json.JsonPrimitive("${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE}"))
                })
            }
        })
    }
    val offlineStock by lazy { ua.chudo.scanner.data.OfflineStock(this) }

    private val okHttp by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .build()
    }

    /** Усе, що відкривали на сайті, і списки «Новинки»/«Акції» — на пристрої, для роботи без інтернету. */
    val responseCache by lazy { ua.chudo.scanner.data.ResponseCache(java.io.File(filesDir, "site-cache"), online = ::hasInternet) }

    /** Чи має телефон мережу з інтернетом (Wi-Fi чи мобільний). */
    fun hasInternet(): Boolean {
        val manager = getSystemService(android.net.ConnectivityManager::class.java) ?: return true
        return manager.getNetworkCapabilities(manager.activeNetwork)
            ?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) ?: false
    }

    val promoSheet by lazy { ua.chudo.scanner.data.PromoSheet(okHttp) }

    /** Повна копія каталогу сайту (оновлює база щоночі; телефон забирає зміни по Wi-Fi). */
    val siteCatalog by lazy { ua.chudo.scanner.data.SiteCatalog(this, ::hasInternet, ::onWifi) }

    /** Безлімітна мережа (Wi-Fi): лише тоді копія сайту оновлюється сама — перший раз це десятки МБ. */
    /**
     * Підключений Wi-Fi з інтернетом — навіть коли основна мережа мобільна (так буває на Motorola при слабкому Wi-Fi).
     * Через нього пакет фото качає, не витрачаючи мобільний трафік.
     */
    fun wifiNetwork(): android.net.Network? {
        val manager = getSystemService(android.net.ConnectivityManager::class.java) ?: return null
        @Suppress("DEPRECATION")
        return manager.allNetworks.firstOrNull { n ->
            manager.getNetworkCapabilities(n)?.let {
                it.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) &&
                    it.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
                    it.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            } == true
        }
    }

    fun onWifi(): Boolean {
        val manager = getSystemService(android.net.ConnectivityManager::class.java) ?: return false
        return manager.getNetworkCapabilities(manager.activeNetwork)
            ?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ?: false
    }

    private val siteClient by lazy { SiteClient(okHttp, WebViewFetcher(this), responseCache, siteCatalog) }
    val repository by lazy { ChudoRepository(siteClient, prefs) { siteBadges.state.value } }

    /** «Ексклюзив», «Передзамовлення» й акції брендів 1+1=3 / 2=3 — як на сайті. */
    val siteBadges by lazy {
        ua.chudo.scanner.data.SiteBadgesStore(
            { prefs.siteBadges }, { prefs.siteBadges = it }, siteClient::getHtml, { siteClient.graphql(it, uniffi.chudo_core.Lang.UA) },
            System.currentTimeMillis(),
        )
    }

    /** Мітки сайту для рядків «Залишків». */
    val stockMarks by lazy { ua.chudo.scanner.data.StockMarks(repository::searchEach) }

    /** Фото товарів зі звіту 1С — з сайту, кеш на сесію. */
    /** Маленькі фото всіх товарів сайту на телефоні (пакет фото, по Wi-Fi). */
    val photoPack by lazy { ua.chudo.scanner.data.PhotoPack(this, siteCatalog, okHttp, ::wifiNetwork) }
    val siteImages by lazy {
        ua.chudo.scanner.data.SiteImages(local = { photo, article -> siteCatalog.image(photo, article) }) { q -> repository.search(q, 10) }
    }

    val auth by lazy { AuthRepository(this) }

    /** Только когда Firebase подключён ([AuthRepository.configured]). */
    val shopStock by lazy { ShopStockRepository(FirebaseFirestore.getInstance()) }
    /** Залишки мережі (лише stockAdmin); знімок попереднього файлу — у filesDir. */
    val networkStock by lazy { ua.chudo.scanner.data.NetworkStockRepository(FirebaseFirestore.getInstance(), filesDir) }
    /** Показ залишків мережі: склади й дата — раз на сесію. */
    val networkLookup by lazy { ua.chudo.scanner.data.NetworkStockLookup(FirebaseFirestore.getInstance(), networkCopy, ::hasInternet) }
    /** Залишки всієї мережі на телефоні — без інтернету картка показує свій магазин і місто. */
    val networkCopy by lazy { ua.chudo.scanner.data.NetworkStockCopy(this) }
    /** Интернет-заказы на самовывоз (пока демо-источник). */
    val orders by lazy { ua.chudo.scanner.data.OrdersRepository(rpc = ua.chudo.scanner.data.CartHandoffs::supabaseRpc) }
    val printing by lazy { ua.chudo.scanner.print.PrintService(this) }
    /** Оновлення застосунку з GitHub Releases. */
    val updater by lazy { ua.chudo.scanner.data.AppUpdater(this, okHttp) }
    /** Кошик продавця: скан товарів покупця → сума (далі — оплата через ПРРО). */
    val cart by lazy { ua.chudo.scanner.data.CartRepository(this, repository, networkLookup, trail) }
    /** «Переслати касиру»: кошики продавців для касирів, «прочитано» — на сервері. */
    val handoffs by lazy { ua.chudo.scanner.data.CartHandoffs() }
    /** Список «Друк цінників»: зберігається на телефоні. */
    val labels by lazy {
        val sp = getSharedPreferences("label_queue", MODE_PRIVATE)
        ua.chudo.scanner.data.LabelQueue(read = { sp.getString(it, null) }, write = { k, v -> sp.edit { putString(k, v) } })
    }
    /** Смужка «Останні» на сканері. */
    val recentScans by lazy { ua.chudo.scanner.data.RecentScansRepository(this) }
}

val Context.chudoApp: ChudoApp get() = applicationContext as ChudoApp
