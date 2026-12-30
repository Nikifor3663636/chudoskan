package ua.chudo.shared.auth

import io.ktor.client.HttpClient
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.parameters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import ua.chudo.shared.KeyValueStore
import ua.chudo.shared.data.HttpException
import ua.chudo.shared.data.isNetworkFailure
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** Сотрудник: к какому магазину привязан. Магазин меняет только администратор. */
@kotlinx.serialization.Serializable
data class Employee(
    val uid: String,
    val name: String,
    val phone: String,
    val region: String,
    val shop: String,
    val shopId: String,
    val approved: Boolean,
    /** Адмін магазину (users.admin). */
    val admin: Boolean = false,
    /** Завантажує залишки мережі (users.stock_admin; лише в консолі). */
    val stockAdmin: Boolean = false,
    /** Адмін мережі (users.super_admin; лише в консолі). */
    val superAdmin: Boolean = false,
    /** Адмін скинув пароль — після входу спершу «Придумайте новий пароль» (users.must_change_password). */
    val mustChangePassword: Boolean = false,
    /** Посада в магазині (users.job_title), ставить адмін магазину. */
    val jobTitle: JobTitle? = null,
    /** Адмін мережі ввімкнув у картці «Бачить кількість новинок і акцій» (users.highlight_counts). */
    val highlightCounts: Boolean = false,
) {
    /** Залишки всіх магазинів мережі бачать лише адмін мережі й адмін залишків; решта — свій магазин. */
    val seesAllStores: Boolean get() = superAdmin || stockAdmin

    /** Кількість на плитках «Новинки» / «Акції»: за замовчуванням прихована; адмін мережі бачить завжди. */
    val seesHighlightCounts: Boolean get() = highlightCounts || superAdmin
}

sealed interface AuthState {
    data object NotConfigured : AuthState
    data object Loading : AuthState
    data object SignedOut : AuthState
    data class NoProfile(val phone: String) : AuthState
    data class Pending(val employee: Employee) : AuthState
    data class Ready(val employee: Employee) : AuthState
    data class Failed(val message: String) : AuthState
}

data class NewProfile(val name: String, val region: String, val shop: String, val requestedJob: JobTitle? = null)

/** Ошибка Firebase с кодом из ответа REST (INVALID_LOGIN_CREDENTIALS, EMAIL_EXISTS…). */
class AuthException(val code: String) : Exception(code)

fun Throwable.authMessage(): String = when (this) {
    is ua.chudo.shared.data.NetworkException -> "Немає інтернету."
    is AuthException -> when {
        code.startsWith("INVALID_LOGIN_CREDENTIALS") || code.startsWith("INVALID_PASSWORD") || code.startsWith("EMAIL_NOT_FOUND") -> "Невірний номер або пароль."
        code.startsWith("EMAIL_EXISTS") -> "Цей номер уже зареєстровано. Увійди з паролем або попроси адміністратора скинути пароль."
        code.startsWith("RESET_NOT_ALLOWED") -> "Дозвіл на новий пароль закінчився або його скасовано. Надішліть запит ще раз."
        code.startsWith("WEAK_PASSWORD") -> "Пароль закороткий — щонайменше 6 символів."
        code.startsWith("TOO_MANY_ATTEMPTS") -> "Забагато спроб. Зачекай кілька хвилин."
        code.startsWith("USER_DISABLED") -> "Акаунт вимкнено. Звернись до адміністратора."
        code.startsWith("PERMISSION_DENIED") -> "Немає доступу (правила Firestore)."
        else -> "Помилка входу: $code"
    }
    else -> message?.takeIf { it.isNotBlank() }?.let { if ("resolve" in it || "connect" in it.lowercase()) "Немає інтернету." else it } ?: "Помилка"
}

/**
 * Вход по номеру и паролю — один код для iPhone и веба, без нативных SDK. Логин — служебный адрес из номера.
 *
 * Дані в Supabase: вхід — Supabase Auth (REST /auth/v1). Акаунт, що ще живе лише у Firebase, переноситься
 * непомітно: вхід у Supabase не вдався → функція auth-migrate перевіряє пароль у Firebase і створює
 * користувача Supabase з тим самим паролем → вхід повторюється. Стара сесія Firebase (увійшли до переходу)
 * працює далі, поки Firebase не вимкнемо. Резерв BACKEND=firestore — як було (Firebase REST).
 */
@OptIn(ExperimentalTime::class)
class AuthRepository(private val http: HttpClient, private val kv: KeyValueStore) {
    val configured = if (FirebaseConfig.BACKEND == "supabase") FirebaseConfig.SUPABASE_URL.isNotEmpty() else FirebaseConfig.API_KEY.isNotEmpty()

    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var pollJob: Job? = null

    private val _state = MutableStateFlow<AuthState>(if (configured) AuthState.Loading else AuthState.NotConfigured)
    val state: StateFlow<AuthState> = _state.asStateFlow()

    /** Працюємо зі збереженою анкетою, бо мережі немає; коли мережа повернеться — [refresh]. */
    private val _offline = MutableStateFlow(false)
    val offline: StateFlow<Boolean> = _offline.asStateFlow()

    /** Перечитати анкету з сервера (мережа повернулася). */
    fun refresh() {
        if (_offline.value) scope.launch { loadProfile() }
    }

    private val identity = "https://identitytoolkit.googleapis.com/v1/accounts"
    private val firestore get() = "https://firestore.googleapis.com/v1/projects/${FirebaseConfig.PROJECT_ID}/databases/(default)/documents"

    init {
        if (configured) scope.launch {
            if (kv.get(K_REFRESH) == null) { _state.value = AuthState.SignedOut; return@launch }
            // Швидкий старт: збережена підтверджена анкета — одразу головний екран, без очікування мережі.
            // Перевірка з сервером — тут же у фоні; заблокували чи зняли підтвердження — стан зміниться.
            // Доступ до даних однаково перевіряє сервер (RLS), тож збережена анкета нічого зайвого не відкриває.
            quickStart(kv.get(K_PROFILE), kv.get(K_UID))?.let { cached ->
                ua.chudo.shared.data.StockCounts.visible = ua.chudo.shared.data.stockCountsFallback(cached)
                _state.value = AuthState.Ready(cached)
            }
            loadProfile()
        }
    }

    suspend fun signIn(digits: String, password: String) {
        if (supabase) {
            saveSbSession(sbPasswordLogin(login("+380$digits"), password))
            loadProfile()
            return
        }
        val r = identityCall("signInWithPassword", login("+380$digits"), password)
        saveSession(r)
        ensureRole()
        loadProfile()
    }

    suspend fun register(digits: String, password: String, profile: NewProfile) {
        if (supabase) {
            val email = login("+380$digits")
            // Номер є у Firebase, але ще не перенесений — не створюємо двійника: хай увійде з паролем.
            val (code, body) = sbFunction("auth-migrate", buildJsonObject { put("check", email) })
            if (code == 200 && checkSaysExists(body)) throw AuthException("EMAIL_EXISTS")
            saveSbSession(sbAuth("signup", buildJsonObject { put("email", email); put("password", password) }))
            createProfile(profile)
            loadProfile()
            return
        }
        val r = identityCall("signUp", login("+380$digits"), password)
        saveSession(r)
        ensureRole()
        createProfile(profile)
        loadProfile()
    }

    suspend fun completeProfile(profile: NewProfile) {
        createProfile(profile)
        loadProfile()
    }

    /** Сменить пароль: проверяем текущий новым входом, затем accounts:update. */
    suspend fun changePassword(current: String, new: String) {
        val email = kv.get(K_EMAIL) ?: throw AuthException("NOT_SIGNED_IN")
        if (sbSession) {
            saveSbSession(sbAuth("token?grant_type=password", buildJsonObject { put("email", email); put("password", current) }))
            sbUpdatePassword(new)
            return
        }
        saveSession(identityCall("signInWithPassword", email, current))
        val r = post("$identity:update?key=${FirebaseConfig.API_KEY}", buildJsonObject {
            put("idToken", kv.get(K_ID)); put("password", new); put("returnSecureToken", true)
        })
        saveSession(r)
    }

    /**
     * Новий пароль замість тимчасового: вхід щойно був, тож поточний не потрібен.
     * Потім знімаємо позначку в базі (rpc password_changed) й одразу пускаємо в застосунок.
     */
    suspend fun replaceTemporaryPassword(new: String) {
        if (sbSession) {
            sbUpdatePassword(new)
            check(rest("POST", "rpc/password_changed", JsonObject(emptyMap())))
            (_state.value as? AuthState.Ready)?.let { _state.value = AuthState.Ready(it.employee.copy(mustChangePassword = false)) }
            return
        }
        val r = post("$identity:update?key=${FirebaseConfig.API_KEY}", buildJsonObject {
            put("idToken", token()); put("password", new); put("returnSecureToken", true)
        })
        saveSession(r)
        if (supabase) check(rest("POST", "rpc/password_changed", JsonObject(emptyMap())))
        (_state.value as? AuthState.Ready)?.let { _state.value = AuthState.Ready(it.employee.copy(mustChangePassword = false)) }
    }

    /**
     * «Забув пароль»: запит адміну магазину без входу (rpc request_password_reset від імені anon;
     * сервер обмежує частоту). Повертає код відповіді: ok, too_soon, too_many, bad_phone, bad_shop.
     *
     * Разом із запитом — випадковий секрет цього телефону (міграція password_self_reset): коли адмін
     * натисне «Скинути пароль», саме тут співробітник придумає новий пароль. База без цієї міграції —
     * запит без секрету, як раніше (тимчасовий пароль від адміна).
     */
    @OptIn(kotlin.uuid.ExperimentalUuidApi::class)
    suspend fun requestPasswordReset(phone: String, shopId: String): String {
        val claim = kotlin.uuid.Uuid.random().toHexString() + kotlin.uuid.Uuid.random().toHexString()
        val r = anonRpc("request_password_reset", buildJsonObject { put("p_phone", phone); put("p_shop", shopId); put("p_claim", claim) })
        if (r.status.value == 404) return requestPasswordResetOld(phone, shopId)
        if (r.status.value !in 200..299) throw AuthException("HTTP_${r.status.value}")
        val answer = r.bodyAsText().trim().trim('"')
        if (answer == "ok") { kv.put(K_RESET_CLAIM, claim); kv.put(K_RESET_PHONE, phone) }
        return answer
    }

    private suspend fun requestPasswordResetOld(phone: String, shopId: String): String {
        val r = anonRpc("request_password_reset", buildJsonObject { put("p_phone", phone); put("p_shop", shopId) })
        if (r.status.value !in 200..299) throw AuthException("HTTP_${r.status.value}")
        return r.bodyAsText().trim().trim('"')
    }

    private suspend fun anonRpc(name: String, body: JsonObject) = http.post("${FirebaseConfig.SUPABASE_URL}/rest/v1/rpc/$name") {
        header("apikey", FirebaseConfig.SUPABASE_KEY)
        header("Authorization", "Bearer ${FirebaseConfig.SUPABASE_KEY}")
        header("Content-Type", "application/json")
        setBody(body.toString())
    }

    /** Номер (+380…) із запиту на скидання, надісланого з цього телефону; null — запиту немає. */
    val pendingResetPhone: String? get() = kv.get(K_RESET_CLAIM)?.let { kv.get(K_RESET_PHONE) }

    /**
     * Стан запиту з цього телефону: new, allowed (можна придумати пароль), done, rejected, expired;
     * null — запиту немає або сервер його не знає. Закриті запити забуваємо.
     */
    suspend fun pendingResetState(): String? {
        val claim = kv.get(K_RESET_CLAIM) ?: return null
        val r = anonRpc("password_request_state", buildJsonObject { put("p_claim", claim) })
        if (r.status.value !in 200..299) throw AuthException("HTTP_${r.status.value}")
        val state = r.bodyAsText().trim().trim('"').takeUnless { it == "null" || it.isEmpty() }
        if (state == null || state in setOf("done", "rejected", "expired")) forgetPasswordReset()
        return state
    }

    fun forgetPasswordReset() { kv.put(K_RESET_CLAIM, null); kv.put(K_RESET_PHONE, null) }

    /** Адмін дозволив: ставимо свій пароль (функція reset-password за секретом) і одразу входимо з ним. */
    suspend fun setOwnPassword(new: String) {
        val claim = kv.get(K_RESET_CLAIM) ?: throw AuthException("RESET_NOT_ALLOWED")
        val phone = kv.get(K_RESET_PHONE) ?: throw AuthException("RESET_NOT_ALLOWED")
        val (code, _) = sbFunction("reset-password", buildJsonObject { put("claim", claim); put("password", new) })
        when (code) {
            in 200..299 -> Unit
            403 -> { forgetPasswordReset(); throw AuthException("RESET_NOT_ALLOWED") }
            else -> throw AuthException("HTTP_$code")
        }
        forgetPasswordReset()
        signIn(phone.removePrefix("+380"), new)
    }

    suspend fun updateName(name: String) {
        val uid = kv.get(K_UID) ?: return
        if (supabase) {
            check(rest("PATCH", "users?uid=eq.$uid", buildJsonObject { put("name", name.trim()) }))
            loadProfile()
            return
        }
        val r = http.patch("$firestore/users/$uid?updateMask.fieldPaths=name") {
            header("Authorization", "Bearer ${token()}")
            header("Content-Type", "application/json")
            setBody(buildJsonObject { putJsonObject("fields") { putJsonObject("name") { put("stringValue", name.trim()) } } }.toString())
        }
        check(r)
        loadProfile()
    }

    fun signOut() {
        pollJob?.cancel()
        listOf(K_ID, K_REFRESH, K_UID, K_EMAIL, K_EXP, K_PROFILE, K_PROVIDER).forEach { kv.put(it, null) }
        ua.chudo.shared.data.DeviceSession.clear()
        _offline.value = false
        _state.value = AuthState.SignedOut
    }

    /** Анкета сотрудника; пока заявка ждёт подтверждения — проверяем раз в 15 с. */
    /**
     * Документы коллекции Firestore (REST) от имени сотрудника; доступ решают firestore.rules.
     * [path] — например `shops/{shopId}/layoutPins`. Возвращает поля каждого документа.
     */
    suspend fun listDocuments(path: String, pageSize: Int = 300): List<JsonObject> {
        // Supabase: уточнення плану (layoutPins) не переносяться — план працює без них.
        if (supabase) return emptyList()
        val r = http.get("$firestore/$path?pageSize=$pageSize") { header("Authorization", "Bearer ${token()}") }
        check(r)
        val docs = Json.parseToJsonElement(r.bodyAsText()).jsonObject["documents"]?.jsonArray ?: return emptyList()
        return docs.mapNotNull { it.jsonObject["fields"]?.jsonObject }
    }

    private suspend fun loadProfile() {
        _state.value = try { run {
            val uid = kv.get(K_UID) ?: return signOut()
            if (supabase) {
                ensureRole()
                val r = rest("GET", "users?uid=eq.$uid&select=*")
                if (r.status.value >= 400) throw AuthException(if (r.status.value in setOf(401, 403)) "PERMISSION_DENIED" else "HTTP_${r.status.value}")
                val rows = json.parseToJsonElement(r.bodyAsText()).jsonArray
                val employee = rows.firstOrNull()?.jsonObject?.let { fromRow(uid, it) }
                if (employee != null) {
                    return@run if (employee.approved) AuthState.Ready(employee) else AuthState.Pending(employee)
                }
                // RLS can hide an existing profile until the device session is verified.
                val loginRows = json.parseToJsonElement(supabaseRpc("device_login_profile", JsonObject(emptyMap()))).jsonArray
                val loginEmployee = loginRows.firstOrNull()?.jsonObject?.let { fromRow(uid, it) }
                    ?: return@run AuthState.NoProfile(phone())
                return@run if (loginEmployee.approved && ua.chudo.shared.passkeyHost() != null) {
                    AuthState.Ready(loginEmployee)
                } else {
                    AuthState.Failed("Доступ з цього пристрою обмежено. Зверніться до адміністратора.")
                }
            }
            val r = http.get("$firestore/users/$uid") { header("Authorization", "Bearer ${token()}") }
            when {
                r.status.value == 404 -> AuthState.NoProfile(phone())
                r.status.value >= 400 -> AuthState.Failed(errorCode(r.bodyAsText()))
                else -> toEmployee(uid, json.parseToJsonElement(r.bodyAsText()).jsonObject).let {
                    if (it.approved) AuthState.Ready(it) else AuthState.Pending(it)
                }
            }
        } } catch (e: AuthException) {
            if (e.code.startsWith("TOKEN") || e.code.startsWith("INVALID_REFRESH") || e.code.startsWith("USER_NOT_FOUND")) {
                signOut(); return
            }
            // Сервер тимчасово не відповів (5xx тощо) після швидкого старту — працюємо далі зі збереженою анкетою.
            if (keepsQuickStart(e.code) && keepWorking()) return
            AuthState.Failed(e.authMessage())
        } catch (e: Exception) {
            if (keepWorking()) return
            // Немає мережі — відкриваємо застосунок зі збереженою анкетою (лише підтвердженою).
            val cached = if (e.isNetworkFailure()) cachedEmployee(kv.get(K_PROFILE), kv.get(K_UID)) else null
            if (cached != null) {
                _offline.value = true
                ua.chudo.shared.data.StockCounts.visible = ua.chudo.shared.data.stockCountsFallback(cached)
                _state.value = AuthState.Ready(cached)
                return
            }
            AuthState.Failed(e.authMessage())
        }
        _offline.value = false
        (_state.value as? AuthState.Ready)?.let { refreshStockCounts(it.employee); noteLogin() }
        (_state.value as? AuthState.Ready)?.let { kv.put(K_PROFILE, json.encodeToString(Employee.serializer(), it.employee)) }
        if (_state.value !is AuthState.Ready) kv.put(K_PROFILE, null)
        if (_state.value is AuthState.Pending && pollJob?.isActive != true) {
            pollJob = scope.launch {
                while (isActive && _state.value is AuthState.Pending) { delay(15_000); loadProfile() }
            }
        }
    }

    /** Швидкий старт уже показав застосунок: лишаємо його, позначаємо «без мережі», щоб перечитати пізніше. */
    private fun keepWorking(): Boolean {
        if (_state.value !is AuthState.Ready) return false
        _offline.value = true
        return true
    }

    /**
     * Вхід — у журнал безпеки (адмін мережі бачить у картці співробітника): пристрій звідси, IP — сервер.
     * Сервер сам пропускає повтори (той самий IP за годину); помилка не заважає роботі.
     */
    private fun noteLogin() {
        if (!supabase) return
        scope.launch {
            try {
                supabaseRpc("note_app_login", buildJsonObject { put("p_device", ua.chudo.shared.deviceDescription) })
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (_: Exception) {
            }
        }
    }

    /** Галочка «Показувати кількість» (сервер вирішує з урахуванням ролі); не відповів — лише адмінам. */
    private suspend fun refreshStockCounts(e: Employee) {
        ua.chudo.shared.data.StockCounts.visible = if (!supabase) true else try {
            ua.chudo.shared.data.parseStockCounts(supabaseRpc("my_stock_counts", JsonObject(emptyMap())))
                ?: ua.chudo.shared.data.stockCountsFallback(e)
        } catch (c: kotlinx.coroutines.CancellationException) {
            throw c
        } catch (_: Exception) {
            ua.chudo.shared.data.stockCountsFallback(e)
        }
    }

    private suspend fun createProfile(p: NewProfile) {
        val uid = kv.get(K_UID) ?: throw AuthException("NOT_SIGNED_IN")
        if (supabase) {
            // Анкета завжди непідтверджена: approved / ролі клієнт не передає (RLS не дозволить).
            val fields = buildJsonObject {
                put("name", p.name.trim()); put("phone", phone()); put("region", p.region)
                put("shop", p.shop.trim()); put("shop_id", shopId(p.region, p.shop))
                p.requestedJob?.let { put("requested_job_title", it.code) }
            }
            val r = rest("POST", "users", JsonObject(fields + ("uid" to kotlinx.serialization.json.JsonPrimitive(uid))))
            if (r.status.value == 409) check(rest("PATCH", "users?uid=eq.$uid", fields)) else check(r)
            return
        }
        fun str(v: String) = buildJsonObject { put("stringValue", v) }
        val body = buildJsonObject {
            put("writes", buildJsonArray {
                add(buildJsonObject {
                    putJsonObject("update") {
                        put("name", "projects/${FirebaseConfig.PROJECT_ID}/databases/(default)/documents/users/$uid")
                        putJsonObject("fields") {
                            put("name", str(p.name.trim()))
                            put("phone", str(phone()))
                            put("region", str(p.region))
                            put("shop", str(p.shop.trim()))
                            put("shopId", str(shopId(p.region, p.shop)))
                            p.requestedJob?.let { put("requestedJobTitle", str(it.code)) }
                            putJsonObject("approved") { put("booleanValue", false) }
                        }
                    }
                    putJsonObject("currentDocument") { put("exists", false) }
                    put("updateTransforms", buildJsonArray {
                        add(buildJsonObject { put("fieldPath", "createdAt"); put("setToServerValue", "REQUEST_TIME") })
                    })
                })
            })
        }
        val r = http.post("$firestore:commit") {
            header("Authorization", "Bearer ${token()}")
            header("Content-Type", "application/json")
            setBody(body.toString())
        }
        check(r)
    }

    // ---------- Supabase (PostgREST з Firebase ID token) ----------

    val hasHighlights get() = supabase
    val isSupabase get() = supabase
    private val supabase get() = FirebaseConfig.BACKEND == "supabase"

    /** GET PostgREST від імені співробітника: [path] — «таблиця?select=…&поле=eq.…». Помилка — [AuthException]. */
    suspend fun supabaseGet(path: String): String {
        val r = rest("GET", path)
        if (r.status.value !in 200..299) throw AuthException("HTTP_${r.status.value}")
        return r.bodyAsText()
    }

    /** PATCH / POST у PostgREST від імені співробітника (RLS вирішує, що можна). */
    suspend fun supabaseWrite(method: String, path: String, body: JsonObject) {
        val r = rest(method, path, body)
        if (r.status.value !in 200..299) throw AuthException(rpcError(r.bodyAsText()) ?: "HTTP_${r.status.value}")
    }

    /** Upsert у таблицю PostgREST за [onConflict] (як `upsert { onConflict = … }` на Android). */
    suspend fun supabaseUpsert(table: String, onConflict: String, body: JsonObject) {
        val r = http.post("${FirebaseConfig.SUPABASE_URL}/rest/v1/$table?on_conflict=$onConflict") {
            header("apikey", FirebaseConfig.SUPABASE_KEY)
            header("Authorization", "Bearer ${token()}")
            header("Content-Type", "application/json")
            header("Prefer", "resolution=merge-duplicates")
            setBody(body.toString())
        }
        if (r.status.value !in 200..299) throw AuthException(rpcError(r.bodyAsText()) ?: "HTTP_${r.status.value}")
    }

    /** Edge-функція Supabase (`functions/v1/{name}`) з токеном співробітника: код відповіді й тіло. */
    suspend fun supabaseFunction(name: String, body: JsonObject): Pair<Int, String> {
        val r = http.post("${FirebaseConfig.SUPABASE_URL}/functions/v1/$name") {
            header("Authorization", "Bearer ${token()}")
            header("Content-Type", "application/json")
            setBody(body.toString())
        }
        return r.status.value to r.bodyAsText()
    }

    /** «Технічна перерва»: з токеном, якщо вже увійшли (адміна мережі перерва не стосується), інакше — анонімно. */
    suspend fun maintenance(): ua.chudo.shared.data.Maintenance? {
        val bearer = runCatching { token() }.getOrNull() ?: FirebaseConfig.SUPABASE_KEY
        val r = http.post("${FirebaseConfig.SUPABASE_URL}/rest/v1/rpc/maintenance_state") {
            header("apikey", FirebaseConfig.SUPABASE_KEY)
            header("Authorization", "Bearer $bearer")
            header("Content-Type", "application/json")
            setBody("{}")
        }
        if (r.status.value !in 200..299) return null
        return ua.chudo.shared.data.parseMaintenance(r.bodyAsText())
    }

    /** Виклик функції бази `rpc/{name}`; повертає тіло відповіді. */
    suspend fun supabaseRpc(name: String, params: JsonObject): String {
        val r = rest("POST", "rpc/$name", params)
        if (r.status.value !in 200..299) throw AuthException(rpcError(r.bodyAsText()) ?: "HTTP_${r.status.value}")
        return r.bodyAsText()
    }

    private fun rpcError(text: String): String? = runCatching {
        json.parseToJsonElement(text).jsonObject["message"]?.jsonPrimitive?.contentOrNull
    }.getOrNull()

    suspend fun productHighlights(barcode: String?, article: String?): List<ProductHighlight> =
        readHighlights("product_highlights_for", buildJsonObject {
            put("p_barcode", barcode.orEmpty())
            put("p_article", article.orEmpty())
        })

    suspend fun highlightPage(kind: String, query: String, offset: Int, sort: HighlightSort = HighlightSort.POPULAR, price: PriceRange = PriceRange()): List<ProductHighlight> =
        readHighlights("list_product_highlights", buildJsonObject {
            put("p_kind", kind)
            put("p_query", query)
            put("p_offset", offset)
            if (sort != HighlightSort.POPULAR) put("p_sort", sort.key)
            price.from?.let { put("p_price_from", it) }
            price.to?.let { put("p_price_to", it) }
        })

    /** Межі ціни «Новинок» для повзунка; `null` — цін ще немає. */
    suspend fun highlightPrices(kind: String): IntRange? =
        json.decodeFromString<List<PriceBounds>>(supabaseRpc("product_highlight_prices", buildJsonObject { put("p_kind", kind) })).firstOrNull()?.whole()

    /** Скільки товарів у «Новинках» / «Акціях» ([kind] — `new` або `promo`), для плиток головної. */
    suspend fun highlightCount(kind: String): Int {
        val fetch: suspend () -> String = { supabaseGet("product_highlights?select=kind&kind=eq.$kind") }
        val body = highlightCache?.remember("count:$kind", nowMs()) { fetch() }?.body ?: fetch()
        return Json.parseToJsonElement(body).jsonArray.size
    }

    /** «Новинки»/«Акції» на пристрої: без інтернету — останні завантажені списки. Ставить AppGraph. */
    var highlightCache: ua.chudo.shared.data.ResponseCache? = null

    private fun nowMs() = kotlin.time.Clock.System.now().toEpochMilliseconds()

    private suspend fun readHighlights(function: String, params: JsonObject): List<ProductHighlight> {
        val fetch: suspend () -> String = {
            val response = rest("POST", "rpc/$function", params)
            if (response.status.value !in 200..299) throw AuthException("HIGHLIGHTS_${response.status.value}")
            response.bodyAsText()
        }
        val body = highlightCache?.remember("$function:$params", nowMs()) { fetch() }?.body ?: fetch()
        return json.decodeFromString(body)
    }

    /** Читання таблиці Supabase від імені співробітника (доступ вирішують RLS): `stock?select=…`. */
    suspend fun restGet(path: String): String {
        val r = rest("GET", path)
        if (r.status.value >= 400) throw HttpException(r.status.value)
        return r.bodyAsText()
    }

    /** Новий рядок у таблиці від імені співробітника (RLS діє); відповідь — створений рядок (JSON-масив). */
    suspend fun restInsert(table: String, row: JsonObject): String {
        val r = http.request("${FirebaseConfig.SUPABASE_URL}/rest/v1/$table") {
            this.method = io.ktor.http.HttpMethod.Post
            header("apikey", FirebaseConfig.SUPABASE_KEY)
            header("Authorization", "Bearer ${token()}")
            header("Content-Type", "application/json")
            header("Prefer", "return=representation")
            setBody(row.toString())
        }
        if (r.status.value >= 400) throw HttpException(r.status.value)
        return r.bodyAsText()
    }

    /** Функція Supabase від імені співробітника (RLS діє): `rpc/stock_offline_page`. */
    suspend fun restRpc(function: String, params: JsonObject): String {
        val r = rest("POST", "rpc/$function", params)
        if (r.status.value >= 400) throw HttpException(r.status.value)
        return r.bodyAsText()
    }

    private suspend fun rest(method: String, path: String, body: JsonObject? = null): HttpResponse =
        http.request("${FirebaseConfig.SUPABASE_URL}/rest/v1/$path") {
            this.method = io.ktor.http.HttpMethod.parse(method)
            header("apikey", FirebaseConfig.SUPABASE_KEY)
            header("Authorization", "Bearer ${token()}")
            body?.let { header("Content-Type", "application/json"); setBody(it.toString()) }
        }

    /** Supabase приймає токен лише з claim role = "authenticated"; немає — ensure-role і новий токен. */
    private suspend fun ensureRole() {
        if (!supabase || sbSession || hasRole(token())) return
        val r = http.post("${FirebaseConfig.SUPABASE_URL}/functions/v1/ensure-role") { header("Authorization", "Bearer ${token()}") }
        if (r.status.value >= 400) throw AuthException("ENSURE_ROLE_${r.status.value}")
        kv.put(K_EXP, "0") // наступний token() — оновлений, уже з role
        token()
    }

    private fun flag(o: JsonObject, k: String) = o[k]?.jsonPrimitive?.contentOrNull == "true"

    private fun fromRow(uid: String, o: JsonObject): Employee {
        fun s(k: String) = o[k]?.jsonPrimitive?.contentOrNull.orEmpty()
        return Employee(uid, s("name"), s("phone").ifEmpty { phone() }, s("region"), s("shop"), s("shop_id"),
            approved = flag(o, "approved"), admin = flag(o, "admin"),
            stockAdmin = flag(o, "stock_admin"), superAdmin = flag(o, "super_admin"),
            mustChangePassword = flag(o, "must_change_password"), jobTitle = JobTitle.of(o["job_title"]?.jsonPrimitive?.contentOrNull),
            highlightCounts = flag(o, "highlight_counts"))
    }

    private fun toEmployee(uid: String, doc: JsonObject): Employee {
        val f = doc["fields"]?.jsonObject ?: JsonObject(emptyMap())
        fun s(k: String) = f[k]?.jsonObject?.get("stringValue")?.jsonPrimitive?.contentOrNull.orEmpty()
        return Employee(
            uid = uid,
            name = s("name"),
            phone = s("phone").ifEmpty { phone() },
            region = s("region"),
            shop = s("shop"),
            shopId = s("shopId"),
            approved = f["approved"]?.jsonObject?.get("booleanValue")?.jsonPrimitive?.boolean == true,
        )
    }

    /** Токен входу для шлюзу пристроїв (прив'язка iPhone). */
    suspend fun bearer(): String = token()

    /** Действующий idToken; за минуту до истечения обновляем по refreshToken. */
    private suspend fun token(): String {
        val exp = kv.get(K_EXP)?.toLongOrNull() ?: 0
        if (Clock.System.now().toEpochMilliseconds() < exp - 60_000) kv.get(K_ID)?.let { return it }
        val refresh = kv.get(K_REFRESH) ?: throw AuthException("TOKEN_EXPIRED")
        if (sbSession) {
            saveSbSession(sbAuth("token?grant_type=refresh_token", buildJsonObject { put("refresh_token", refresh) }))
            return kv.get(K_ID) ?: throw AuthException("TOKEN_EXPIRED")
        }
        val r = http.submitForm(
            "https://securetoken.googleapis.com/v1/token?key=${FirebaseConfig.API_KEY}",
            parameters { append("grant_type", "refresh_token"); append("refresh_token", refresh) },
        )
        val text = r.bodyAsText()
        if (r.status.value >= 400) throw AuthException(errorCode(text))
        val o = json.parseToJsonElement(text).jsonObject
        fun v(k: String) = o[k]?.jsonPrimitive?.contentOrNull
        kv.put(K_ID, v("id_token")); kv.put(K_REFRESH, v("refresh_token"))
        kv.put(K_EXP, (Clock.System.now().toEpochMilliseconds() + (v("expires_in")?.toLongOrNull() ?: 3600) * 1000).toString())
        return v("id_token") ?: throw AuthException("TOKEN_EXPIRED")
    }

    // ---------- Supabase Auth (REST /auth/v1) ----------

    /** Поточна сесія — Supabase Auth (інакше — стара Firebase). */
    private val sbSession get() = kv.get(K_PROVIDER) == PROVIDER_SUPABASE

    /** Вхід паролем; акаунт лише у Firebase — непомітне перенесення (auth-migrate) і повторний вхід. */
    private suspend fun sbPasswordLogin(email: String, password: String): JsonObject {
        val body = buildJsonObject { put("email", email); put("password", password) }
        try {
            return sbAuth("token?grant_type=password", body)
        } catch (e: AuthException) {
            if (!e.code.startsWith("INVALID_LOGIN_CREDENTIALS")) throw e
        }
        val (code, _) = sbFunction("auth-migrate", body)
        migrateFailure(code)?.let { throw AuthException(it) }
        return sbAuth("token?grant_type=password", body)
    }

    private suspend fun sbUpdatePassword(new: String) {
        val r = http.request("${FirebaseConfig.SUPABASE_URL}/auth/v1/user") {
            this.method = io.ktor.http.HttpMethod.Put
            header("apikey", FirebaseConfig.SUPABASE_KEY)
            header("Authorization", "Bearer ${token()}")
            header("Content-Type", "application/json")
            setBody(buildJsonObject { put("password", new) }.toString())
        }
        if (r.status.value >= 400) throw AuthException(supabaseErrorCode(r.bodyAsText()))
    }

    private suspend fun sbAuth(path: String, body: JsonObject): JsonObject {
        val r = http.post("${FirebaseConfig.SUPABASE_URL}/auth/v1/$path") {
            header("apikey", FirebaseConfig.SUPABASE_KEY)
            header("Content-Type", "application/json")
            setBody(body.toString())
        }
        val text = r.bodyAsText()
        if (r.status.value >= 400) throw AuthException(supabaseErrorCode(text))
        return json.parseToJsonElement(text).jsonObject
    }

    /** Функція без входу (лише publishable key): auth-migrate. */
    private suspend fun sbFunction(name: String, body: JsonObject): Pair<Int, String> {
        val r = http.post("${FirebaseConfig.SUPABASE_URL}/functions/v1/$name") {
            header("apikey", FirebaseConfig.SUPABASE_KEY)
            header("Authorization", "Bearer ${FirebaseConfig.SUPABASE_KEY}")
            header("Content-Type", "application/json")
            setBody(body.toString())
        }
        return r.status.value to r.bodyAsText()
    }

    private fun saveSbSession(o: JsonObject) {
        fun v(k: String) = o[k]?.jsonPrimitive?.contentOrNull
        val access = v("access_token") ?: throw AuthException("TOKEN_EXPIRED")
        val user = o["user"]?.jsonObject
        kv.put(K_PROVIDER, PROVIDER_SUPABASE)
        kv.put(K_ID, access)
        v("refresh_token")?.let { kv.put(K_REFRESH, it) }
        user?.let { kv.put(K_UID, staffUid(it)) }
        user?.get("email")?.jsonPrimitive?.contentOrNull?.let { kv.put(K_EMAIL, it) }
        kv.put(K_EXP, (Clock.System.now().toEpochMilliseconds() + (v("expires_in")?.toLongOrNull() ?: 3600) * 1000).toString())
    }

    private suspend fun identityCall(method: String, email: String, password: String): JsonObject =
        post("$identity:$method?key=${FirebaseConfig.API_KEY}", buildJsonObject {
            put("email", email); put("password", password); put("returnSecureToken", true)
        })

    private suspend fun post(url: String, body: JsonObject): JsonObject {
        val r = http.post(url) { header("Content-Type", "application/json"); setBody(body.toString()) }
        val text = r.bodyAsText()
        if (r.status.value >= 400) throw AuthException(errorCode(text))
        return json.parseToJsonElement(text).jsonObject
    }

    private suspend fun check(r: HttpResponse) {
        if (r.status.value >= 400) throw AuthException(errorCode(r.bodyAsText()))
    }

    private fun saveSession(o: JsonObject) {
        fun v(k: String) = o[k]?.jsonPrimitive?.contentOrNull
        v("idToken")?.let { kv.put(K_ID, it) }
        v("refreshToken")?.let { kv.put(K_REFRESH, it) }
        v("localId")?.let { kv.put(K_UID, it) }
        v("email")?.let { kv.put(K_EMAIL, it) }
        kv.put(K_EXP, (Clock.System.now().toEpochMilliseconds() + (v("expiresIn")?.toLongOrNull() ?: 3600) * 1000).toString())
    }

    private fun errorCode(text: String): String = runCatching {
        val e = json.parseToJsonElement(text).jsonObject["error"]
        (e as? JsonObject)?.let { it["status"]?.jsonPrimitive?.contentOrNull?.takeIf { s -> s == "PERMISSION_DENIED" } ?: it["message"]?.jsonPrimitive?.contentOrNull }
            ?: e?.jsonPrimitive?.contentOrNull
    }.getOrNull() ?: text.take(120)

    private fun phone(): String = kv.get(K_EMAIL)?.substringBefore('@')?.let { "+$it" }.orEmpty()

    companion object {
        private const val K_ID = "auth_id"
        private const val K_REFRESH = "auth_refresh"
        private const val K_UID = "auth_uid"
        private const val K_EMAIL = "auth_email"
        private const val K_EXP = "auth_exp"
        private const val K_PROFILE = "auth_profile"
        private const val K_PROVIDER = "auth_provider"
        private const val K_RESET_CLAIM = "reset_claim"
        private const val K_RESET_PHONE = "reset_phone"
        private const val PROVIDER_SUPABASE = "supabase"

        /** uid співробітника в базі: перенесений з Firebase — його старий uid (app_metadata.fb_uid), новий — id Supabase. */
        fun staffUid(user: JsonObject): String =
            user["app_metadata"]?.jsonObject?.get("fb_uid")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }
                ?: user["id"]?.jsonPrimitive?.contentOrNull.orEmpty()

        /** Помилка Supabase Auth → код у стилі Firebase, який уже розуміє [authMessage]. */
        fun supabaseErrorCode(text: String): String {
            val o = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
            val code = o?.get("error_code")?.jsonPrimitive?.contentOrNull ?: o?.get("error")?.jsonPrimitive?.contentOrNull
            return when (code) {
                "invalid_credentials" -> "INVALID_LOGIN_CREDENTIALS"
                "user_already_exists", "email_exists" -> "EMAIL_EXISTS"
                "weak_password" -> "WEAK_PASSWORD"
                "over_request_rate_limit", "over_email_send_rate_limit" -> "TOO_MANY_ATTEMPTS"
                "user_banned" -> "USER_DISABLED"
                "refresh_token_not_found", "refresh_token_already_used", "session_not_found", "session_expired", "invalid_grant" -> "INVALID_REFRESH_TOKEN"
                null -> text.take(120)
                else -> code
            }
        }

        /** Відповідь auth-migrate: null — перенесено, повторюємо вхід; інакше — код помилки входу. */
        fun migrateFailure(status: Int): String? = when (status) {
            in 200..299 -> null
            429 -> "TOO_MANY_ATTEMPTS"
            403 -> "USER_DISABLED"
            else -> "INVALID_LOGIN_CREDENTIALS"
        }

        /** Відповідь auth-migrate {check}: номер уже є у Firebase. */
        fun checkSaysExists(body: String): Boolean = runCatching {
            Json.parseToJsonElement(body).jsonObject["exists"]?.jsonPrimitive?.contentOrNull == "true"
        }.getOrDefault(false)

        /** Збережена підтверджена анкета того самого входу; інша чи пошкоджена — `null`. */
        /** Анкета для швидкого старту: збережена, того ж облікового запису, підтверджена, без обов'язкової зміни пароля. */
        fun quickStart(saved: String?, uid: String?): Employee? = cachedEmployee(saved, uid)?.takeIf { !it.mustChangePassword }

        /** Помилки, з якими після швидкого старту працюємо далі: усе, крім відмови в доступі. */
        fun keepsQuickStart(code: String): Boolean = code != "PERMISSION_DENIED"

        fun cachedEmployee(saved: String?, uid: String?): Employee? = runCatching {
            Json { ignoreUnknownKeys = true }.decodeFromString(Employee.serializer(), saved ?: return null)
        }.getOrNull()?.takeIf { it.uid == uid && it.approved }

        /** Чи є в Firebase ID token claim role = "authenticated" (підпис перевіряє сервер). */
        @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
        fun hasRole(jwt: String): Boolean = runCatching {
            val part = jwt.split('.')[1]
            val bytes = kotlin.io.encoding.Base64.UrlSafe.withPadding(kotlin.io.encoding.Base64.PaddingOption.ABSENT_OPTIONAL).decode(part)
            Json.parseToJsonElement(bytes.decodeToString()).jsonObject["role"]?.jsonPrimitive?.contentOrNull == "authenticated"
        }.getOrDefault(false)

        /** +380961234567 → 380961234567@tel.chudoostriv.app (как в Android-версии). */
        fun login(phone: String) = phone.filter(Char::isDigit) + "@tel.chudoostriv.app"

        /** Стабильный id магазина: город + SHA-1 адреса (совпадает с Android). */
        fun shopId(region: String, shop: String): String {
            val norm = shop.trim().split(Regex("\\s+")).joinToString(" ").lowercase()
            return "${region}_" + Sha1.hex(norm.encodeToByteArray()).take(12)
        }
    }
}
