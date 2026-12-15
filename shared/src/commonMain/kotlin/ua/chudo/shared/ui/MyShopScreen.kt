package ua.chudo.shared.ui

import ua.chudo.shared.NativeCover
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ua.chudo.shared.auth.Employee
import ua.chudo.shared.auth.JobTitle
import ua.chudo.shared.data.AdminLogEntry
import ua.chudo.shared.data.PasswordRequest
import ua.chudo.shared.data.ShopAdminRules
import ua.chudo.shared.data.StaffAction
import ua.chudo.shared.data.StaffMember

private data class MyShopData(val staff: List<StaffMember>, val requests: List<PasswordRequest>, val log: List<AdminLogEntry>)

/**
 * «Мій магазин»: заявки й колектив, посади, запити на пароль, журнал дій.
 * [passwordsOnly] — адмін магазину: лише запити «Забули пароль?» свого магазину (анкети веде адмін мережі).
 */
@Composable
fun MyShopScreen(employee: Employee, nav: Navigator, passwordsOnly: Boolean = false) {
    val graph = LocalGraph.current
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<MyShopData?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var revision by remember { mutableStateOf(0) }
    var member by remember { mutableStateOf<StaffMember?>(null) }
    var confirm by remember { mutableStateOf<Pair<StaffMember, StaffAction>?>(null) }
    var password by remember { mutableStateOf<Pair<String, String>?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(employee.shopId, revision) {
        error = null
        try {
            val admin = graph.shopAdmin
            data = if (passwordsOnly) MyShopData(emptyList(), admin.passwordRequests(employee.shopId), emptyList()) else MyShopData(
                ShopAdminRules.sorted(admin.staff(employee.shopId)),
                optional { admin.passwordRequests(employee.shopId) }.orEmpty(),
                optional { admin.history(employee.shopId) }.orEmpty(),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.uiMessage()
        }
    }
    fun act(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try { block(); revision++ } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.message ?: e.uiMessage() } finally { busy = false }
        }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopBar(if (passwordsOnly) "Запити на пароль" else "Мій магазин", onBack = { nav.back() })
        Text(employee.shop, Modifier.padding(horizontal = 16.dp), fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
        error?.let { Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) }
        val d = data
        if (d == null) {
            if (error == null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
            else AppButton(onClick = { revision++ }, Modifier.padding(horizontal = 16.dp)) { Text("Повторити") }
            return@Column
        }
        val names = d.staff.associate { it.uid to it.name }
        LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
            if (passwordsOnly && d.requests.isEmpty()) item {
                Text(NO_PASSWORD_REQUESTS, Modifier.padding(16.dp), fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (d.requests.isNotEmpty()) {
                item { Section("Скидання пароля · ${d.requests.size}") }
                items(d.requests, key = { "r" + it.id }) { r ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(r.name ?: formatPhone(r.phone), fontSize = 18.sp, fontWeight = FontWeight.Medium)
                        Text(formatPhone(r.phone), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (r.uid == null) Text("Цього номера немає серед співробітників магазину", fontSize = 15.sp, color = MaterialTheme.colorScheme.error)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (r.uid != null) AppButton(onClick = {
                                act { password = (r.name ?: formatPhone(r.phone)) to graph.shopAdmin.reset(r.id) }
                            }, Modifier.height(48.dp)) { Text("Скинути") }
                            AppOutlinedButton(onClick = { act { graph.shopAdmin.reject(r.id, employee.uid) } }, Modifier.height(48.dp)) { Text("Відхилити") }
                        }
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                }
            }
            val pending = d.staff.count { it.pending }
            if (!passwordsOnly) item { Section("Колектив · ${d.staff.count { it.approved }}" + if (pending > 0) " · заявки: $pending" else "") }
            items(d.staff.filter { it.approved || it.pending }, key = { "s" + it.uid }) { m ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable { member = m }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(m.name.ifBlank { formatPhone(m.phone) }, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                        Text(
                            listOfNotNull(
                                if (m.pending) "Чекає підтвердження" else null,
                                m.job?.title ?: m.requestedJob?.let { "В анкеті: ${it.title}" }, if (m.admin) "адмін" else null,
                            ).joinToString(" · ").ifEmpty { "Без посади" },
                            fontSize = 15.sp,
                            color = if (m.pending) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            }
            if (d.log.isNotEmpty()) {
                item { Section("Журнал дій") }
                items(d.log) { e ->
                    val line = ShopAdminRules.logLine(e, names)
                    Column(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(line.title, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                        Text(
                            line.detail + (graph.stock.stampDated(e.at)?.substringAfter("на ")?.let { " · $it" }.orEmpty()),
                            fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                        )
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                }
            }
        }
    }

    member?.let { m ->
        val actions = ShopAdminRules.actions(m, employee.uid)
        NativeCover { AlertDialog(
            onDismissRequest = { member = null },
            title = { Text(m.name.ifBlank { formatPhone(m.phone) }) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(formatPhone(m.phone), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    m.requestedJob?.let {
                        Text("Посада в анкеті: ${it.title}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (m.approved && m.uid != employee.uid) {
                        Text("Посада", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall)
                        (JobTitle.entries + listOf<JobTitle?>(null)).forEach { job ->
                            TextButton(onClick = { member = null; act { graph.shopAdmin.setJob(m, job) } }, Modifier.fillMaxWidth().height(48.dp)) {
                                Text((if (job == m.job) "✓ " else "") + (job?.title ?: "Без посади"), Modifier.fillMaxWidth())
                            }
                        }
                    }
                    actions.forEach { a ->
                        TextButton(onClick = { member = null; confirm = m to a }, Modifier.fillMaxWidth().height(48.dp)) {
                            Text(a.title, Modifier.fillMaxWidth(), color = if (a == StaffAction.DISABLE) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { member = null }) { Text("Закрити") } },
        ) }
    }
    confirm?.let { (m, a) ->
        NativeCover { AlertDialog(
            onDismissRequest = { confirm = null },
            text = { Text(ShopAdminRules.confirmText(a, m)) },
            confirmButton = { TextButton(onClick = { confirm = null; act { graph.shopAdmin.apply(employee.uid, m, a) } }) { Text(a.title) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Скасувати") } },
        ) }
    }
    password?.let { (who, temp) ->
        NativeCover { AlertDialog(
            onDismissRequest = { password = null },
            title = { Text("Тимчасовий пароль") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Скажіть $who цей пароль. Його видно лише зараз; після входу застосунок попросить новий.")
                    Text(temp, style = CodeStyle.copy(fontSize = 28.sp))
                }
            },
            confirmButton = { TextButton(onClick = { password = null }) { Text("Готово") } },
        ) }
    }
}

@Composable
private fun Section(text: String) {
    Text(text, Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 6.dp), fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
