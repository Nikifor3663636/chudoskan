package ua.chudo.scanner.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Недавній скан для смужки «Останні» на сканері. */
@Serializable
data class RecentScan(val barcode: String, val name: String = "", val article: String = "", val image: String? = null)

object RecentScans {
    const val MAX = 10

    /** Новий — на початок; той самий код — переїжджає на початок, відома назва не губиться. */
    fun push(list: List<RecentScan>, item: RecentScan): List<RecentScan> {
        val old = list.firstOrNull { it.barcode == item.barcode }
        val merged = item.copy(
            name = item.name.ifBlank { old?.name.orEmpty() },
            article = item.article.ifBlank { old?.article.orEmpty() },
            image = item.image ?: old?.image,
        )
        return (listOf(merged) + list.filter { it.barcode != item.barcode }).take(MAX)
    }
}

class RecentScansRepository(context: Context) {
    private val sp = context.getSharedPreferences("recent_scans", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val _items = MutableStateFlow(read())
    val items: StateFlow<List<RecentScan>> = _items.asStateFlow()

    fun push(barcode: String, name: String = "", article: String = "", image: String? = null) {
        _items.update { RecentScans.push(it, RecentScan(barcode, name, article, image)) }
        sp.edit { putString(KEY, json.encodeToString(ListSerializer(RecentScan.serializer()), _items.value)) }
    }

    private fun read(): List<RecentScan> = runCatching {
        json.decodeFromString(ListSerializer(RecentScan.serializer()), sp.getString(KEY, null) ?: "[]")
    }.getOrDefault(emptyList())

    private companion object { const val KEY = "items" }
}
