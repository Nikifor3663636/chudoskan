package ua.chudo.shared.data

import ua.chudo.shared.KeyValueStore

actual class LargeStore actual constructor() : TextStore {
    private val kv = KeyValueStore()
    override suspend fun get(key: String): String? = kv.get("large:$key")
    override suspend fun put(key: String, value: String?) = kv.put("large:$key", value)
}

actual fun deviceOnline(): Boolean = true

/** NSUserDefaults не для десятків МБ — копії сайту на iOS поки немає (веб на iPhone — є). */
actual val bigStorage: Boolean = false
