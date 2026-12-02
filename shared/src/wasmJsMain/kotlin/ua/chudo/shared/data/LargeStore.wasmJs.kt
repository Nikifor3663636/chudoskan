package ua.chudo.shared.data

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// Одна база IndexedDB «chudoskan», сховище «kv»; з'єднання відкриваємо раз і тримаємо в globalThis.
@JsFun(
    """(key, ok, fail) => {
        const db = globalThis.__chudoDb || (globalThis.__chudoDb = new Promise((res, rej) => {
            const r = indexedDB.open('chudoskan', 1);
            r.onupgradeneeded = () => r.result.createObjectStore('kv');
            r.onsuccess = () => res(r.result);
            r.onerror = () => rej(r.error);
        }));
        db.then((d) => {
            const q = d.transaction('kv', 'readonly').objectStore('kv').get(key);
            q.onsuccess = () => q.result == null ? ok(false, '') : ok(true, String(q.result));
            q.onerror = () => fail(String(q.error));
        }).catch((e) => { globalThis.__chudoDb = null; fail(String(e)); });
    }""",
)
private external fun idbGet(key: String, ok: (Boolean, String) -> Unit, fail: (String) -> Unit)

@JsFun(
    """(key, has, value, ok, fail) => {
        const db = globalThis.__chudoDb || (globalThis.__chudoDb = new Promise((res, rej) => {
            const r = indexedDB.open('chudoskan', 1);
            r.onupgradeneeded = () => r.result.createObjectStore('kv');
            r.onsuccess = () => res(r.result);
            r.onerror = () => rej(r.error);
        }));
        db.then((d) => {
            const tx = d.transaction('kv', 'readwrite');
            const s = tx.objectStore('kv');
            if (has) s.put(value, key); else s.delete(key);
            tx.oncomplete = () => ok();
            tx.onerror = () => fail(String(tx.error));
        }).catch((e) => { globalThis.__chudoDb = null; fail(String(e)); });
    }""",
)
private external fun idbPut(key: String, has: Boolean, value: String, ok: () -> Unit, fail: (String) -> Unit)

@JsFun("() => navigator.onLine !== false")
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
