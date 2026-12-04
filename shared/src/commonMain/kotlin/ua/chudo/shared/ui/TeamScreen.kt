package ua.chudo.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.auth.JobTitle
import ua.chudo.shared.auth.authMessage
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_chevron_left

// «Колектив» — 1:1 з Android 3.3.28 (ui/profile/TeamScreen.kt).

/** Колега: ім'я, посада, адмін магазину. */
data class TeamMember(val uid: String, val name: String, val job: JobTitle?, val admin: Boolean)

const val NO_JOB = "Посаду не вказано"

/** Керуючий → старші продавці → продавці → касири → без посади; усередині — за абеткою, порожні розділи не показуємо. */
fun teamGroups(members: List<TeamMember>): List<Pair<String, List<TeamMember>>> = listOf(
    "Керуючий магазином" to members.filter { it.job == JobTitle.MANAGER },
    "Старші продавці" to members.filter { it.job == JobTitle.SENIOR },
    "Продавці" to members.filter { it.job == JobTitle.SELLER },
    "Касири" to members.filter { it.job == JobTitle.CASHIER },
    NO_JOB to members.filter { it.job == null },
).map { (title, list) -> title to list.sortedBy { it.name.lowercase() } }.filter { it.second.isNotEmpty() }

/** Заголовок розділу: «Продавці · 3», один — без числа. */
fun teamSection(title: String, size: Int): String = title + if (size > 1) " · $size" else ""

/** Підпис під ім'ям: «Старший продавець · Адмін магазину», без посади — «Співробітник». */
fun teamSubtitle(job: JobTitle?, admin: Boolean): String =
    listOfNotNull(job?.title, "Адмін магазину".takeIf { admin }).joinToString(" · ").ifEmpty { "Співробітник" }

fun parseTeam(body: String): List<TeamMember> = Json.parseToJsonElement(body).jsonArray.mapNotNull { e ->
    val o = e.jsonObject
    fun s(k: String) = o[k]?.jsonPrimitive?.contentOrNull.orEmpty()
    val uid = s("uid").ifEmpty { return@mapNotNull null }
    TeamMember(uid, s("name"), JobTitle.of(s("job_title")), o["admin"]?.jsonPrimitive?.booleanOrNull == true)
}

/** «Профіль → Колектив магазину»: хто керуючий, хто старший продавець, хто продавці. */
@Composable
fun TeamScreen(employee: Employee, nav: Navigator) {
    val graph = LocalGraph.current
    val m = Mine.colors
    var members by remember { mutableStateOf<List<TeamMember>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(employee.shopId, attempt) {
        members = null; error = null
        try {
            members = parseTeam(graph.auth.restRpc("shop_team", JsonObject(emptyMap())))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.authMessage()
        }
    }
    LazyColumn(Modifier.fillMaxSize().background(m.bg).safeDrawingPadding()) {
        item {
            Row(Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { nav.back() }, modifier = Modifier.size(52.dp)) {
                    Icon(painterResource(Res.drawable.ic_redesign_chevron_left), "Назад", Modifier.size(28.dp), tint = m.textSecondary)
                }
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text("Колектив" + (members?.size?.takeIf { it > 0 }?.let { " · $it" } ?: ""), fontSize = 21.sp, fontWeight = FontWeight.SemiBold, color = m.text)
                    if (employee.shop.isNotBlank()) Text(employee.shop, fontSize = 15.sp, lineHeight = 19.sp, color = m.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        val list = members
        when {
            error != null -> item {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(error!!, fontSize = 17.sp, color = m.warningText)
                    Surface(onClick = { attempt++ }, modifier = Modifier.height(56.dp), shape = RoundedCornerShape(50), color = m.accent, contentColor = m.onAccent) {
                        Box(Modifier.padding(horizontal = 24.dp), contentAlignment = Alignment.Center) { Text("Повторити", fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
            list == null -> item {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp, color = m.accent)
                }
            }
            list.isEmpty() -> item { Text("У магазині ще немає підтверджених співробітників.", Modifier.padding(24.dp), fontSize = 17.sp, color = m.textSecondary) }
            else -> teamGroups(list).forEach { (title, people) ->
                item(key = "g-$title") {
                    Column {
                        Text(teamSection(title, people.size), Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = m.textSecondary)
                        HorizontalDivider(color = m.line)
                    }
                }
                items(people, key = { "m-" + it.uid }) { p -> MemberRow(p, me = p.uid == employee.uid) }
            }
        }
    }
}

@Composable
private fun MemberRow(p: TeamMember, me: Boolean) {
    val m = Mine.colors
    Row(
        Modifier.fillMaxWidth().background(m.card).heightIn(min = 68.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        val lead = p.job == JobTitle.MANAGER || p.job == JobTitle.SENIOR
        Box(
            Modifier.size(44.dp).background(if (lead) m.accentTone else m.surface, CircleShape).border(1.dp, if (lead) m.accentTone else m.line, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(initials(p.name), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (lead) m.link else m.textSecondary)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(p.name.ifBlank { "Без імені" } + if (me) " (ви)" else "", fontSize = 18.sp, lineHeight = 23.sp, fontWeight = FontWeight.Medium, color = m.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(teamSubtitle(p.job, p.admin), fontSize = 15.sp, lineHeight = 20.sp, color = if (lead) m.link else m.textTertiary, maxLines = 1)
        }
    }
    HorizontalDivider(color = m.line)
}
