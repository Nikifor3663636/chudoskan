package ua.chudo.shared.data

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// Одна база IndexedDB «chudoskan», сховище «kv»; з'єднання відкриваємо раз і тримаємо в globalThis.
@JsName("cw_idbGet")
private external fun idbGet(key: String, ok: (Boolean, String) -> Unit, fail: (String) -> Unit)

@JsName("cw_idbPut")
private external fun idbPut(key: String, has: Boolean, value: String, ok: () -> Unit, fail: (String) -> Unit)

@JsName("cw_navigatorOnline")
private external fun navigatorOnline(): Boolean

actual fun deviceOnline(): Boolean = navigatorOnline()

actual class LargeStore actual constructor() : TextStore {
    override suspend fun get(key: String): String? = suspendCancellableCoroutine { c ->
        idbGet(key, { found, value -> c.resume(if (found) value else null) }, { c.resumeWithException(IllegalStateException(it)) })
    }

    override suspend fun put(key: String, value: String?) = suspendCancellableCoroutine { c ->
        idbPut(key, value != null, value.orEmpty(), { c.resume(Unit) }, { c.resumeWithException(IllegalStateException(it)) })
    }
}

actual val bigStorage: Boolean = true
