package ua.chudo.shared.ui

import ua.chudo.shared.NativeCover
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import ua.chudo.shared.data.StaffNotice
import ua.chudo.shared.data.freshNotices
import ua.chudo.shared.data.parseNotices

/**
 * «Повідомлення співробітникам» у веб-версії (iPhone): системних сповіщень Safari без встановлення не дає,
 * тож нові повідомлення показуємо вікном — при відкритті і раз на 5 хв, поки застосунок відкритий.
 */
@Composable
fun NoticeDialogs(uid: String) {
    val graph = LocalGraph.current
    val key = "notices_last_$uid"
    var queue by remember(uid) { mutableStateOf<List<StaffNotice>>(emptyList()) }
    LaunchedEffect(uid) {
        while (true) {
            try {
                val after = graph.kv.get(key)?.toLongOrNull() ?: 0L
                val fresh = freshNotices(
                    parseNotices(graph.auth.supabaseRpc("my_notices", buildJsonObject { put("p_after", after) })), after,
                )
                if (fresh.isNotEmpty()) {
                    graph.kv.put(key, fresh.last().id.toString())
                    queue = queue + fresh
                    runCatching {
                        graph.auth.supabaseRpc("mark_notices_delivered", buildJsonObject {
                            putJsonArray("p_ids") { fresh.forEach { add(JsonPrimitive(it.id)) } }
                        })
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
            kotlinx.coroutines.delay(5 * 60_000L)
        }
    }
    queue.firstOrNull()?.let { notice ->
        NativeCover { AlertDialog(
            onDismissRequest = { queue = queue.drop(1) },
            title = { Text(notice.title) },
            text = { Text(notice.body) },
            confirmButton = { TextButton(onClick = { queue = queue.drop(1) }) { Text("Зрозуміло") } },
        ) }
    }
}
