package ua.chudo.shared.data

import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Шлюз пристроїв (Render): той самий, що для Android; браузер пускає лише з chudoskan.pages.dev (CORS). */
const val DEVICE_GATEWAY_URL = "https://chudoscan-device-gateway.onrender.com"

/**
 * Прив'язка iPhone (веб-застосунок) ключем входу — Face ID / Touch ID (passkey, WebAuthn).
 * [required] — сервер вимагає прив'язку для цього облікового запису; false — м'який режим: працюємо як раніше.
 */
sealed interface DeviceKeyState {
    /** Ще не перевіряли (або перевіряємо — [Checking]). */
    data object Unknown : DeviceKeyState
    data object Checking : DeviceKeyState
    /** Цей пристрій / браузер не вміє ключів входу або сайт відкрито не з [rpHost]. */
    data class Unsupported(val reason: String) : DeviceKeyState
    /** Ключа ще немає — треба створити (Face ID). */
    data class Enroll(val required: Boolean, val nonce: String, val rpId: String, val userId: String) : DeviceKeyState
    /** Ключ створено, чекає підтвердження адміністратора в «Доступ пристроїв». */
    data class Pending(val required: Boolean) : DeviceKeyState
    /** Ключ підтверджено: увійти з Face ID, щоб отримати сеанс пристрою. */
    data class Prove(val required: Boolean, val nonce: String, val rpId: String, val credentialId: String) : DeviceKeyState
    /** Вхід пристрою підтверджено — сеанс є. */
    data object Approved : DeviceKeyState
    /** Ключ заблоковано адміністратором. */
    data object Blocked : DeviceKeyState
    data class Failed(val message: String, val required: Boolean?) : DeviceKeyState
}

/** Відповідь `/v1/passkey/begin` → стан. Старий шлюз без поля «required» — як обов'язкова прив'язка (як на Android). */
fun deviceKeyStateOf(o: JsonObject): DeviceKeyState {
    fun s(k: String) = o[k]?.jsonPrimitive?.contentOrNull
    val required = o["required"]?.jsonPrimitive?.booleanOrNull ?: true
    return when (s("status")) {
        "enroll" -> DeviceKeyState.Enroll(required, s("nonce").orEmpty(), s("rp_id").orEmpty(), s("user_id").orEmpty())
            .takeIf { it.nonce.isNotEmpty() && it.rpId.isNotEmpty() && it.userId.isNotEmpty() }
        "prove" -> DeviceKeyState.Prove(required, s("nonce").orEmpty(), s("rp_id").orEmpty(), s("credential_id").orEmpty())
            .takeIf { it.nonce.isNotEmpty() && it.rpId.isNotEmpty() && it.credentialId.isNotEmpty() }
        "pending", "another_pending" -> DeviceKeyState.Pending(required)
        "blocked" -> DeviceKeyState.Blocked
        else -> null
    } ?: DeviceKeyState.Failed("Невідома відповідь сервера пристроїв.", null)
}

/** Чи закривати застосунок екраном прив'язки: лише коли сервер вимагає, а сеансу пристрою немає. */
fun DeviceKeyState.blocksApp(): Boolean = when (this) {
    is DeviceKeyState.Enroll -> required
    is DeviceKeyState.Pending -> required
    is DeviceKeyState.Prove -> required
    DeviceKeyState.Blocked -> true
    is DeviceKeyState.Failed -> required == true
    else -> false
}

/** Підпис рядка «Прив'язка телефону» у профілі. */
fun DeviceKeyState.summary(): String = when (this) {
    DeviceKeyState.Unknown, DeviceKeyState.Checking -> "Перевіряю…"
    is DeviceKeyState.Unsupported -> reason
    is DeviceKeyState.Enroll -> "Не прив'язано — увімкнути ${ua.chudo.shared.biometricName}"
    is DeviceKeyState.Pending -> "Чекає підтвердження адміністратора"
    is DeviceKeyState.Prove -> "Прив'язано — увійти ${ua.chudo.shared.biometricWith}"
    DeviceKeyState.Approved -> "Прив'язано й підтверджено"
    DeviceKeyState.Blocked -> "Заблоковано адміністратором"
    is DeviceKeyState.Failed -> message
}

/** Чи сайт відкрито там, де живе ключ ([rpId] — домен або його піддомен). */
fun hostMatches(host: String, rpId: String): Boolean =
    host.isNotEmpty() && rpId.isNotEmpty() && (host == rpId || host.endsWith(".$rpId"))

/** Сеанс пристрою для запитів до бази (заголовок X-Device-Session) — лише в пам'яті сторінки. */
object DeviceSession {
    var uid: String? = null
        private set
    var id: String? = null
        private set

    fun set(uid: String, id: String) { this.uid = uid; this.id = id }
    fun clear() { uid = null; id = null }
}

/** Результат `navigator.credentials.create` (base64url). */
data class PasskeyCreated(val clientData: String, val attestation: String)

/** Результат `navigator.credentials.get` (base64url). */
data class PasskeyAsserted(val clientData: String, val authenticatorData: String, val signature: String)

class PasskeyCancelled : Exception("Скасовано")

/**
 * Прив'язка iPhone через шлюз: begin → (create → enroll) або (get → prove).
 * [host] — домен сторінки, null — платформа без ключів входу (Android/iOS-застосунок мають власну прив'язку).
 */
class DeviceKeyRepository(
    private val http: HttpClient,
    private val bearer: suspend () -> String,
    private val host: () -> String?,
    private val create: suspend (rpId: String, userId: String, name: String, challenge: String) -> PasskeyCreated,
    private val get: suspend (rpId: String, credentialId: String, challenge: String) -> PasskeyAsserted,
    private val device: () -> String,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val _state = MutableStateFlow<DeviceKeyState>(DeviceKeyState.Unknown)
    val state: StateFlow<DeviceKeyState> = _state.asStateFlow()
    private var checkedFor: String? = null

    val supported: Boolean get() = host() != null

    /** Один раз на співробітника (або [force]): що робити далі. Face ID тут не запитуємо. */
    suspend fun check(uid: String, force: Boolean = false) {
        val page = host() ?: run { _state.value = DeviceKeyState.Unsupported("Лише у веб-застосунку на телефоні"); return }
        if (!force && checkedFor == uid && _state.value !is DeviceKeyState.Failed) return
        checkedFor = uid
        if (DeviceSession.uid == uid && DeviceSession.id != null) { _state.value = DeviceKeyState.Approved; return }
        if (DeviceSession.uid != uid) DeviceSession.clear()
        _state.value = DeviceKeyState.Checking
        _state.value = try {
            val next = deviceKeyStateOf(post("begin", buildJsonObject {}))
            val rp = (next as? DeviceKeyState.Enroll)?.rpId ?: (next as? DeviceKeyState.Prove)?.rpId
            if (rp != null && !hostMatches(page, rp)) DeviceKeyState.Unsupported("Відкрийте застосунок з $rp") else next
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Exception) {
            failed(e)
        }
    }

    /** «Прив'язати iPhone»: Face ID створює ключ, заявка йде адміністратору. Викликати з натискання кнопки. */
    suspend fun enroll(name: String) {
        val s = _state.value as? DeviceKeyState.Enroll ?: return
        _state.value = try {
            val key = create(s.rpId, s.userId, name, s.nonce)
            deviceKeyStateOf(post("enroll", buildJsonObject {
                put("nonce", s.nonce)
                put("client_data", key.clientData)
                put("attestation", key.attestation)
                put("device", device())
            }))
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (_: PasskeyCancelled) {
            s
        } catch (e: Exception) {
            failed(e, s.required)
        }
    }

    /** «Увійти з Face ID»: підпис одноразового коду → сеанс пристрою. Викликати з натискання кнопки. */
    suspend fun prove(uid: String) {
        val s = _state.value as? DeviceKeyState.Prove ?: return
        _state.value = try {
            val proof = get(s.rpId, s.credentialId, s.nonce)
            val r = post("prove", buildJsonObject {
                put("nonce", s.nonce)
                put("client_data", proof.clientData)
                put("authenticator_data", proof.authenticatorData)
                put("signature", proof.signature)
                put("device", device())
            })
            val session = r["session"]?.jsonPrimitive?.contentOrNull
            if (r["status"]?.jsonPrimitive?.contentOrNull == "approved" && session != null) {
                DeviceSession.set(uid, session)
                DeviceKeyState.Approved
            } else deviceKeyStateOf(r)
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (_: PasskeyCancelled) {
            s
        } catch (e: Exception) {
            failed(e, s.required)
        }
    }

    fun reset() {
        checkedFor = null
        DeviceSession.clear()
        _state.value = DeviceKeyState.Unknown
    }

    private fun failed(e: Exception, required: Boolean? = (_state.value as? DeviceKeyState.Failed)?.required): DeviceKeyState =
        DeviceKeyState.Failed(
            when ((e as? GatewayException)?.status) {
                403 -> "Сервер не прийняв ключ. Спробуйте ще раз або зверніться до адміністратора."
                401 -> "Сеанс входу закінчився — вийдіть і увійдіть знову."
                null -> if (e.isNetworkFailure()) "Немає зв'язку з сервером пристроїв. Спробуйте ще раз." else e.message ?: "Помилка"
                else -> "Сервер пристроїв не відповідає. Спробуйте за хвилину."
            },
            required,
        )

    private suspend fun post(path: String, body: JsonObject): JsonObject {
        val r = http.post("$DEVICE_GATEWAY_URL/v1/passkey/$path") {
            header("Authorization", "Bearer ${bearer()}")
            header("Content-Type", "application/json")
            setBody(body.toString())
        }
        if (r.status.value !in 200..299) throw GatewayException(r.status.value)
        return json.parseToJsonElement(r.bodyAsText()).jsonObject
    }
}

class GatewayException(val status: Int) : Exception("HTTP $status")
