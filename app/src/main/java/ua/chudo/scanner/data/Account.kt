package ua.chudo.scanner.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import ua.chudo.scanner.BuildConfig

/** Хто увійшов: [uid] — ідентифікатор співробітника в базі (для перенесених із Firebase — старий uid). */
data class SignedIn(val uid: String, val email: String?, val phone: String, val supabase: Boolean)

/** Помилка входу з кодом у стилі Firebase (INVALID_LOGIN_CREDENTIALS, EMAIL_EXISTS…), див. authMessage. */
class AccountException(val code: String) : Exception(code)

/**
 * Вхід співробітника. Дані в Supabase — вхід Supabase Auth (REST /auth/v1), сесія — у SharedPreferences.
 * Акаунт, що ще живе лише у Firebase, переноситься непомітно: вхід у Supabase не вдався →
 * функція auth-migrate перевіряє пароль у Firebase і створює користувача Supabase з тим самим паролем →
 * вхід повторюється. Стара сесія Firebase (увійшли до переходу) працює далі, поки Firebase не вимкнемо.
 * Резерв BACKEND=firestore — лише Firebase, як було.
 */
object Account {
    private lateinit var prefs: SharedPreferences
    private val http by lazy { OkHttpClient() }
    private val jsonType = "application/json".toMediaType()
    private val refreshLock = Mutex()

    private val _current = MutableStateFlow<SignedIn?>(null)
    val current: StateFlow<SignedIn?> = _current.asStateFlow()

    val uid: String? get() = _current.value?.uid

    private val firebaseReady: Boolean get() = appContext?.let { FirebaseApp.getApps(it).isNotEmpty() } == true
    private var appContext: Context? = null
    private val firebase: FirebaseAuth? get() = if (firebaseReady) FirebaseAuth.getInstance() else null

    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        prefs = context.getSharedPreferences("account", Context.MODE_PRIVATE)
        publish()
        firebase?.addAuthStateListener { publish() }
    }

    /** Поточний вхід: сесія Supabase, інакше стара сесія Firebase. */
    private fun publish() {
        val sb = prefs.getString(K_UID, null)
        _current.value = when {
            sb != null -> prefs.getString(K_EMAIL, null).let { SignedIn(sb, it, phoneOfLogin(it), supabase = true) }
            else -> firebase?.currentUser?.let { SignedIn(it.uid, it.email, phoneOfLogin(it.email).ifEmpty { it.phoneNumber.orEmpty() }, supabase = false) }
        }
    }

    /** Токен для Supabase (за хвилину до кінця — оновлюємо); null — не увійшли. */
    suspend fun token(): String? {
        val who = _current.value ?: return null
        if (!who.supabase) return firebase?.currentUser?.getIdToken(false)?.await()?.token
        return refreshLock.withLock {
            val exp = prefs.getLong(K_EXP, 0)
            prefs.getString(K_ACCESS, null)?.takeIf { System.currentTimeMillis() < exp - 60_000 }?.let { return@withLock it }
            val refresh = prefs.getString(K_REFRESH, null) ?: return@withLock null
            try {
                save(auth("token?grant_type=refresh_token", buildJsonObject { put("refresh_token", refresh) }))
                prefs.getString(K_ACCESS, null)
            } catch (e: AccountException) {
                if (e.code.startsWith("INVALID_REFRESH")) signOut()
                throw e
            }
        }
    }

    /** Вхід паролем; акаунт лише у Firebase — непомітне перенесення й повторний вхід. */
    suspend fun signIn(email: String, password: String) {
        val body = buildJsonObject { put("email", email); put("password", password) }
        val session = try {
            auth("token?grant_type=password", body)
        } catch (e: AccountException) {
            if (!e.code.startsWith("INVALID_LOGIN_CREDENTIALS")) throw e
            migrateFailure(function("auth-migrate", body).first)?.let { throw AccountException(it) }
            auth("token?grant_type=password", body)
        }
        firebase?.signOut()
        save(session)
    }

    /** Реєстрація в Supabase; номер, що ще живе у Firebase, — «уже зареєстровано» (без двійника). */
    suspend fun register(email: String, password: String) {
        val (code, body) = function("auth-migrate", buildJsonObject { put("check", email) })
        if (code == 200 && checkSaysExists(body)) throw AccountException("EMAIL_EXISTS")
        firebase?.signOut()
        save(auth("signup", buildJsonObject { put("email", email); put("password", password) }))
    }

    /** Перевірити поточний пароль новим входом і поставити новий. */
    suspend fun changePassword(current: String, new: String) {
        val email = _current.value?.email ?: throw AccountException("NOT_SIGNED_IN")
        save(auth("token?grant_type=password", buildJsonObject { put("email", email); put("password", current) }))
        updatePassword(new)
    }

    /** Новий пароль поточного входу (Supabase). */
    suspend fun updatePassword(new: String) {
        val token = token() ?: throw AccountException("NOT_SIGNED_IN")
        call(Request.Builder().url("${BuildConfig.SUPABASE_URL}/auth/v1/user")
            .header("apikey", BuildConfig.SUPABASE_KEY).header("Authorization", "Bearer $token")
            .put(buildJsonObject { put("password", new) }.toString().toRequestBody(jsonType)).build())
    }

    fun signOut() {
        prefs.edit { clear() }
        firebase?.signOut()
        publish()
    }

    private fun save(o: JsonObject) {
        fun v(k: String) = o[k]?.jsonPrimitive?.contentOrNull
        val access = v("access_token") ?: throw AccountException("TOKEN_EXPIRED")
        val user = o["user"]?.jsonObject
        prefs.edit {
            putString(K_ACCESS, access)
            v("refresh_token")?.let { putString(K_REFRESH, it) }
            putLong(K_EXP, System.currentTimeMillis() + (v("expires_in")?.toLongOrNull() ?: 3600) * 1000)
            user?.let { putString(K_UID, staffUid(it)) }
            user?.get("email")?.jsonPrimitive?.contentOrNull?.let { putString(K_EMAIL, it) }
        }
        publish()
    }

    private suspend fun auth(path: String, body: JsonObject): JsonObject =
        Supabase.json.parseToJsonElement(call(Request.Builder().url("${BuildConfig.SUPABASE_URL}/auth/v1/$path")
            .header("apikey", BuildConfig.SUPABASE_KEY)
            .post(body.toString().toRequestBody(jsonType)).build())).jsonObject

    private suspend fun call(req: Request): String = withContext(Dispatchers.IO) {
        try {
            http.newCall(req).execute().use { r ->
                val text = r.body?.string().orEmpty()
                if (!r.isSuccessful) throw AccountException(supabaseErrorCode(text))
                text
            }
        } catch (e: java.io.IOException) {
            throw AccountException("NETWORK")
        }
    }

    /** Функція без входу (лише publishable key): auth-migrate. */
    private suspend fun function(name: String, body: JsonObject): Pair<Int, String> = withContext(Dispatchers.IO) {
        try {
            http.newCall(Request.Builder().url("${BuildConfig.SUPABASE_URL}/functions/v1/$name")
                .header("apikey", BuildConfig.SUPABASE_KEY).header("Authorization", "Bearer ${BuildConfig.SUPABASE_KEY}")
                .post(body.toString().toRequestBody(jsonType)).build()).execute().use { it.code to it.body?.string().orEmpty() }
        } catch (e: java.io.IOException) {
            throw AccountException("NETWORK")
        }
    }

    private const val K_ACCESS = "access"
    private const val K_REFRESH = "refresh"
    private const val K_EXP = "exp"
    private const val K_UID = "uid"
    private const val K_EMAIL = "email"
    private const val LOGIN_DOMAIN = "@tel.chudoostriv.app"

    /** Номер зі службового логіна 380…@tel.chudoostriv.app → +380…; інше — порожньо. */
    fun phoneOfLogin(email: String?): String =
        email?.takeIf { it.endsWith(LOGIN_DOMAIN) }?.let { "+" + it.removeSuffix(LOGIN_DOMAIN) }.orEmpty()

    /** uid співробітника в базі: перенесений з Firebase — старий uid (app_metadata.fb_uid), новий — id Supabase. */
    fun staffUid(user: JsonObject): String =
        user["app_metadata"]?.jsonObject?.get("fb_uid")?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }
            ?: user["id"]?.jsonPrimitive?.contentOrNull.orEmpty()

    /** Помилка Supabase Auth → код у стилі Firebase. */
    fun supabaseErrorCode(text: String): String {
        val o = runCatching { Supabase.json.parseToJsonElement(text).jsonObject }.getOrNull()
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

    /** Відповідь auth-migrate: null — перенесено; інакше — код помилки входу. */
    fun migrateFailure(status: Int): String? = when (status) {
        in 200..299 -> null
        429 -> "TOO_MANY_ATTEMPTS"
        403 -> "USER_DISABLED"
        else -> "INVALID_LOGIN_CREDENTIALS"
    }

    fun checkSaysExists(body: String): Boolean = runCatching {
        Supabase.json.parseToJsonElement(body).jsonObject["exists"]?.jsonPrimitive?.contentOrNull == "true"
    }.getOrDefault(false)
}
