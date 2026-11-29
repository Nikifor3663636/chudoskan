package ua.chudo.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.auth.JobTitle

/** Колега: ім'я, посада, адмін магазину. */
data class TeamMember(val uid: String, val name: String, val job: JobTitle?, val admin: Boolean)

/** Групи «Керуючий магазином / Старші продавці / Продавці / Без посади» — як на Android. */
fun teamGroups(members: List<TeamMember>): List<Pair<String, List<TeamMember>>> = listOf(
    "Керуючий магазином" to members.filter { it.job == JobTitle.MANAGER },
    "Старші продавці" to members.filter { it.job == JobTitle.SENIOR },
    "Продавці" to members.filter { it.job == JobTitle.SELLER },
    "Без посади" to members.filter { it.job == null },
).map { (title, list) -> title to list.sortedBy { it.name.lowercase() } }.filter { it.second.isNotEmpty() }

fun parseTeam(body: String): List<TeamMember> = Json.parseToJsonElement(body).jsonArray.mapNotNull { e ->
    val o = e.jsonObject
    fun s(k: String) = o[k]?.jsonPrimitive?.contentOrNull.orEmpty()
    val uid = s("uid").ifEmpty { return@mapNotNull null }
    TeamMember(uid, s("name"), JobTitle.of(s("job_title")), o["admin"]?.jsonPrimitive?.booleanOrNull == true)
}

/** «Колектив магазину»: хто є хто — ім'я й посада (без телефонів), як на Android. */
@Composable
fun TeamScreen(employee: Employee, nav: Navigator) {
    val graph = LocalGraph.current
    val c = MaterialTheme.colorScheme
    val members by produceState<List<TeamMember>?>(null, employee.shopId) {
        value = optional { parseTeam(graph.auth.restRpc("shop_team", JsonObject(emptyMap()))) } ?: emptyList()
    }
    Column(Modifier.fillMaxSize().background(c.background).safeDrawingPadding()) {
        TopBar("Колектив магазину", onBack = { nav.back() })
        if (employee.shop.isNotBlank()) Text(employee.shop, Modifier.padding(horizontal = 16.dp), fontSize = 15.sp, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val list = members
        when {
            list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            list.isEmpty() -> Text("Колектив поки порожній або немає зв'язку.", Modifier.padding(16.dp), fontSize = 16.sp)
            else -> LazyColumn {
                teamGroups(list).forEach { (title, people) ->
                    item {
                        Text(title, Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.onSurfaceVariant)
                        HorizontalDivider(color = c.outlineVariant)
                    }
                    items(people, key = { it.uid }) { m ->
                        Row(
                            Modifier.fillMaxWidth().background(c.surface).heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(40.dp).background(c.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                                Text(m.name.split(" ").filter(String::isNotBlank).take(2).joinToString("") { it.take(1).uppercase() }, fontWeight = FontWeight.SemiBold, color = c.onPrimaryContainer)
                            }
                            Column(Modifier.weight(1f)) {
                                Text(m.name.ifBlank { "Без імені" } + if (m.uid == employee.uid) " (ви)" else "", fontSize = 17.sp, fontWeight = FontWeight.Medium)
                                Text(listOfNotNull(m.job?.title, "адмін магазину".takeIf { m.admin }).joinToString(" · ").ifBlank { "Посаду не вказано" }, fontSize = 15.sp, color = c.onSurfaceVariant)
                            }
                        }
                        HorizontalDivider(color = c.outlineVariant)
                    }
                }
            }
        }
    }
}
