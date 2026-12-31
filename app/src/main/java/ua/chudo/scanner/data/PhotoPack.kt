package ua.chudo.scanner.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.graphics.scale
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/** Стан пакета фото для налаштувань: скільки фото на телефоні, з скількох, скільки займають. */
data class PhotoPackState(val saved: Int, val total: Int, val bytes: Long, val running: Boolean = false, val error: String? = null)

/**
 * Пакет фото: маленьке фото (200 px, ~10 КБ) кожного товару сайту на телефоні — списки, залишки й пошук
 * показують фото одразу, а без інтернету — всюди. Список фото — з копії сайту ([SiteCatalog]);
 * качаємо мініатюри сайту (310 px) лише через Wi-Fi — навіть коли основна мережа телефона мобільна
 * (Motorola й інші лишають мобільний інтернет основним при слабкому Wi-Fi), запити прив'язуємо саме до Wi-Fi.
 * Продовжуємо з того ж місця, зняті з сайту прибираємо.
 * ~26 тис. товарів ≈ 250–300 МБ на телефоні (один раз ~650 МБ трафіку Wi-Fi).
 */
class PhotoPack(
    context: Context,
    private val catalog: SiteCatalog,
    private val http: OkHttpClient,
    /** Підключений Wi-Fi з інтернетом (не обов'язково основна мережа); немає — `null`. */
    private val wifi: () -> android.net.Network?,
) {
    /** Завантаження живе, поки живий застосунок (не обривається, коли закрили екран налаштувань). */
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private var job: kotlinx.coroutines.Job? = null
    private val dir = File(context.applicationContext.filesDir, "photo-pack")
    private val prefs = context.applicationContext.getSharedPreferences("photo-pack", Context.MODE_PRIVATE)
    private val lock = Mutex()
    private val _state = MutableStateFlow(PhotoPackState(0, 0, 0))
    val state: StateFlow<PhotoPackState> = _state

    /** Збережене фото для адреси фото сайту (будь-якого розміру); немає — `null`. */
    fun file(url: String): File? {
        val name = photoPackName(url) ?: return null
        return File(dir, name).takeIf { it.isFile }
    }

    /** Порахувати, що вже на телефоні (для налаштувань). */
    suspend fun refreshState() = withContext(Dispatchers.IO) {
        val files = dir.listFiles().orEmpty()
        _state.value = _state.value.copy(saved = files.size, total = maxOf(prefs.getInt(TOTAL, 0), files.size), bytes = files.sumOf { it.length() })
    }

    /**
     * Раз на добу, коли є Wi-Fi, — у фоні докачати нові фото (після оновлення копії сайту).
     * Викликаємо щоразу, як застосунок відкривають: Wi-Fi міг з'явитися, поки він був згорнутий.
     */
    fun startIfDue(now: Long = System.currentTimeMillis()) {
        // Тисячі файлів рахуємо не в головному потоці: інакше екран завмирав щоразу, як відкривали застосунок.
        scope.launch(Dispatchers.IO) {
            // Застосунок щойно відкрили — спершу мережа для екрана, на який дивляться.
            kotlinx.coroutines.delay(6_000L)
            if (wifi() == null) return@launch
            // Не докачали (обірвалося) — продовжуємо одразу, не чекаючи доби.
            val unfinished = prefs.getInt(TOTAL, 0).let { total -> total == 0 || dir.list().orEmpty().size * 20 < total * 19 }
            if (unfinished || now - prefs.getLong(SYNCED_AT, 0) >= REFRESH_MS) start(quiet = true)
        }
    }

    /** Кнопка «Завантажити фото зараз»: у фоні; вже йде — нічого. [quiet] — без повідомлення «немає Wi-Fi». */
    @Synchronized
    fun start(quiet: Boolean = false) {
        if (job?.isActive == true) return
        job = scope.launch {
            try {
                if (catalog.count() > 0) sync(quiet) else if (!quiet) _state.value = _state.value.copy(error = NO_CATALOG)
            } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        }
    }

    /** Докачати все, чого немає — лише через Wi-Fi. */
    suspend fun sync(quiet: Boolean = false): Int = lock.withLock {
        // Без Wi-Fi — одразу пояснюємо, а не мовчки нічого не робимо.
        val net = wifi() ?: run {
            if (!quiet) _state.value = _state.value.copy(error = NO_WIFI)
            throw IllegalStateException(NO_WIFI)
        }
        val client = viaWifi(net)
        withContext(Dispatchers.IO) {
            dir.mkdirs()
            _state.value = _state.value.copy(running = true, error = null)
            var got = 0
            var failedInRow = 0
            try {
                val keep = HashSet<String>()
                var after = 0
                var total = 0
                while (true) {
                    val page = catalog.images(after, PAGE)
                    if (page.isEmpty()) break
                    after = page.last().first
                    val want = page.mapNotNull { (_, url) -> photoPackName(url)?.let { it to url } }.distinctBy { it.first }
                    total += want.size
                    want.forEach { keep += it.first }
                    want.filter { !File(dir, it.first).isFile }.chunked(PARALLEL).forEach { batch ->
                        if (wifi() != net) throw IllegalStateException(NO_WIFI)
                        val fails = coroutineScope { batch.map { (name, url) -> async { fetch(client, name, url) } }.awaitAll() }
                        got += fails.count { it == null }
                        // Окреме фото може бути відсутнім на сайті; але 30 невдач поспіль — щось не так, зупиняємось і пояснюємо.
                        if (fails.all { it != null }) failedInRow += fails.size else failedInRow = 0
                        if (failedInRow >= MAX_FAILS_IN_ROW) {
                            val why = fails.firstNotNullOf { it }
                            android.util.Log.w("PhotoPack", "stop after $failedInRow failures: $why")
                            throw IllegalStateException("Фото не завантажуються: $why")
                        }
                        refreshCount(total)
                    }
                }
                // Знятих з сайту фото більше не треба.
                if (keep.isNotEmpty()) dir.listFiles().orEmpty().filter { it.name !in keep }.forEach { it.delete() }
                android.util.Log.i("PhotoPack", "done: total=$total got=$got")
                if (total == 0) throw IllegalStateException("У копії сайту немає фото — натисніть «Оновити зараз» у «Копія сайту»")
                // Позначаємо як завантажене, лише коли бракує небагатьох фото (немає на сайті), а не всіх.
                prefs.edit { putInt(TOTAL, total) }
                val missing = keep.count { !File(dir, it).isFile }
                if (missing * 20 <= total) prefs.edit { putInt(TOTAL, total); putLong(SYNCED_AT, System.currentTimeMillis()) }
                got
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("PhotoPack", "sync failed", e)
                _state.value = _state.value.copy(error = e.message ?: "немає зв’язку")
                throw e
            } finally {
                _state.value = _state.value.copy(running = false)
                refreshState()
            }
        }
    }

    private var counted = 0L

    /** Лічильник для екрана налаштувань — не частіше разу на секунду. */
    private fun refreshCount(total: Int) {
        val now = System.currentTimeMillis()
        if (now - counted < 1000) return
        counted = now
        val files = dir.listFiles().orEmpty()
        _state.value = _state.value.copy(saved = files.size, total = maxOf(total, prefs.getInt(TOTAL, 0)), bytes = files.sumOf { it.length() })
    }

    /** Мініатюра сайту → 200 px JPEG у пакет. Фото на сайті немає — пропускаємо (спробуємо наступного разу). */
    /**
     * Клієнт, чиї з'єднання йдуть лише через цю мережу (Wi-Fi), а не через основну. Адресу сайту питаємо
     * в DNS Wi-Fi, а якщо в Wi-Fi його немає (буває в роздачі з телефона) — у звичайного DNS телефона:
     * це кілька байтів, а самі фото однаково йдуть через Wi-Fi.
     */
    private fun viaWifi(net: android.net.Network): OkHttpClient = http.newBuilder()
        .socketFactory(net.socketFactory)
        .dns { host ->
            // IPv4 першим: у роздачі з телефона IPv6 через Wi-Fi часто не працює, а DNS немає.
            val v4 = wifiIpv4(net, host)
            v4.ifEmpty {
                val all = try { net.getAllByName(host).toList() } catch (_: java.net.UnknownHostException) { okhttp3.Dns.SYSTEM.lookup(host) }
                all.sortedBy { it !is java.net.Inet4Address }
            }
        }
        .build()

    /** `null` — збережено; інакше — чому ні (для повідомлення й журналу). */
    private val v4Cache = java.util.concurrent.ConcurrentHashMap<String, List<java.net.InetAddress>>()

    /** IPv4-адреси [host] від публічного DNS (1.1.1.1, 8.8.8.8) — запит іде саме через Wi-Fi. */
    private fun wifiIpv4(net: android.net.Network, host: String): List<java.net.InetAddress> =
        v4Cache[host] ?: PUBLIC_DNS.firstNotNullOfOrNull { server ->
            runCatching {
                java.net.DatagramSocket().use { socket ->
                    net.bindSocket(socket)
                    socket.soTimeout = 3000
                    val query = dnsQueryA(host)
                    socket.send(java.net.DatagramPacket(query, query.size, java.net.InetAddress.getByName(server), 53))
                    val buf = ByteArray(1500)
                    val packet = java.net.DatagramPacket(buf, buf.size)
                    socket.receive(packet)
                    dnsAnswersA(buf.copyOf(packet.length)).map { java.net.InetAddress.getByAddress(host, it) }
                }
            }.getOrNull()?.takeIf { it.isNotEmpty() }
        }?.also { v4Cache[host] = it }.orEmpty()

    private fun fetch(client: OkHttpClient, name: String, url: String): String? {
        val bytes = try {
            client.newCall(Request.Builder().url(photoThumbUrl(url)).header("User-Agent", UA).build()).execute().use { r ->
                if (!r.isSuccessful) return "сайт відповів ${r.code}"
                r.body?.bytes() ?: return "порожня відповідь"
            }
        } catch (e: java.io.IOException) {
            return e.javaClass.simpleName + (e.message?.let { ": $it" } ?: "")
        }
        val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return "не картинка (${bytes.size} Б)"
        val scale = SIDE.toFloat() / maxOf(src.width, src.height)
        val out = if (scale < 1f) src.scale((src.width * scale).toInt().coerceAtLeast(1), (src.height * scale).toInt().coerceAtLeast(1)) else src
        val tmp = File(dir, "$name.tmp")
        tmp.outputStream().use { out.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
        if (out !== src) out.recycle()
        src.recycle()
        return if (tmp.renameTo(File(dir, name))) null else "не вдалося зберегти"
    }

    private companion object {
        const val PAGE = 500
        const val PARALLEL = 6
        val PUBLIC_DNS = listOf("1.1.1.1", "8.8.8.8")
        const val MAX_FAILS_IN_ROW = 30
        const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"
        const val SIDE = 200
        const val QUALITY = 78
        const val REFRESH_MS = 24L * 60 * 60 * 1000
        const val SYNCED_AT = "synced_at"
        const val TOTAL = "total"
        const val NO_WIFI = "Підключіться до Wi-Fi — фото завантажуються лише по Wi-Fi (~650 МБ)"
        const val NO_CATALOG = "Спершу натисніть «Оновити зараз» у «Копія сайту» — фото беремо з неї"
    }
}

private const val PRODUCT_MEDIA = "/media/catalog/product/"
private val CACHE_DIR = Regex("""^cache/[0-9a-f]{32}/""")

/** Розмір мініатюр у списках сайту (310×310, ~26 КБ). */
internal const val SITE_THUMB_CACHE = "314dec89b3219941707ad62ccc90e585"

/**
 * Ім'я фото в пакеті: шлях фото на сайті без каталогу розміру — «b/o/boc354883_1.jpg» → «b_o_boc354883_1.jpg».
 * Однакове для будь-якого розміру того самого фото. Не фото товару сайту — `null`.
 */
internal fun photoPackName(url: String): String? {
    val path = url.substringAfter(PRODUCT_MEDIA, "").substringBefore('?').takeIf { it.isNotEmpty() } ?: return null
    val clean = path.replace(CACHE_DIR, "")
    if ("placeholder" in clean || clean.contains("..")) return null
    return clean.replace('/', '_').takeIf { it.length in 5..200 && '.' in it }
}

/** Та сама картинка в розмірі мініатюри сайту. */
internal fun photoThumbUrl(url: String): String {
    val base = url.substringBefore(PRODUCT_MEDIA)
    val path = url.substringAfter(PRODUCT_MEDIA).substringBefore('?').replace(CACHE_DIR, "")
    return "$base${PRODUCT_MEDIA}cache/$SITE_THUMB_CACHE/$path"
}

/**
 * Coil: фото товару сайту з пакета. У списках (до 400 px) — завжди з пакета, без мережі;
 * великі (картка, галерея) — з сайту, а без інтернету чи з помилкою — з пакета.
 */
class PhotoPackInterceptor(private val pack: () -> PhotoPack, private val online: () -> Boolean) : coil.intercept.Interceptor {
    override suspend fun intercept(chain: coil.intercept.Interceptor.Chain): coil.request.ImageResult {
        val url = chain.request.data as? String ?: return chain.proceed(chain.request)
        val file = pack().file(url) ?: return chain.proceed(chain.request)
        val local = chain.request.newBuilder().data(file).build()
        val width = (chain.size.width as? coil.size.Dimension.Pixels)?.px
        if (width != null && width <= SMALL_PX || !online()) return chain.proceed(local)
        val net = chain.proceed(chain.request)
        return if (net is coil.request.ErrorResult) chain.proceed(local) else net
    }

    private companion object { const val SMALL_PX = 400 }
}

/** DNS-запит A-записів для [host] (RFC 1035): заголовок, одне питання, рекурсія. */
internal fun dnsQueryA(host: String, id: Int = 0x4348): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    out.write(byteArrayOf((id shr 8).toByte(), id.toByte(), 0x01, 0x00, 0, 1, 0, 0, 0, 0, 0, 0))
    for (label in host.trimEnd('.').split('.')) {
        val b = label.toByteArray(Charsets.US_ASCII)
        out.write(b.size); out.write(b)
    }
    out.write(byteArrayOf(0, 0, 1, 0, 1))
    return out.toByteArray()
}

/** IPv4-адреси (по 4 байти) з A-записів відповіді DNS; CNAME та інше пропускаємо. */
internal fun dnsAnswersA(msg: ByteArray): List<ByteArray> {
    fun u16(i: Int) = ((msg[i].toInt() and 0xff) shl 8) or (msg[i + 1].toInt() and 0xff)
    fun skipName(start: Int): Int {
        var i = start
        while (true) {
            val len = msg[i].toInt() and 0xff
            if (len == 0) return i + 1
            if (len and 0xc0 == 0xc0) return i + 2
            i += len + 1
        }
    }
    if (msg.size < 12 || (msg[3].toInt() and 0x0f) != 0) return emptyList()
    var i = 12
    repeat(u16(4)) { i = skipName(i) + 4 }
    val out = mutableListOf<ByteArray>()
    repeat(u16(6)) {
        i = skipName(i)
        val type = u16(i); val len = u16(i + 8)
        if (type == 1 && len == 4) out += msg.copyOfRange(i + 10, i + 14)
        i += 10 + len
    }
    return out
}
