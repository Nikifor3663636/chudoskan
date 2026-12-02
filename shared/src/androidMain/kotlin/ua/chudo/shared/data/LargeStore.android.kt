package ua.chudo.shared.data

import ua.chudo.shared.KeyValueStore

actual class LargeStore actual constructor() : TextStore {
    private val kv = KeyValueStore()
    override suspend fun get(key: String): String? = kv.get("large:$key")
    override suspend fun put(key: String, value: String?) = kv.put("large:$key", value)
}

actual fun deviceOnline(): Boolean = true

/** Справжній Android-застосунок — модуль app зі своєю SQLite-копією сайту; тут лише KeyValueStore. */
actual val bigStorage: Boolean = false
