package ua.chudo.scanner.ui.stock

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ua.chudo.scanner.R
import ua.chudo.scanner.chudoApp
import ua.chudo.scanner.data.ActivityKind
import ua.chudo.scanner.data.Employee
import ua.chudo.scanner.data.NetAvailability
import ua.chudo.scanner.print.Template
import ua.chudo.scanner.ui.print.PrintSheet
import ua.chudo.scanner.ui.theme.Mine

@Composable
fun LabelBatchScreen(employee: Employee, vm: StockViewModel, onBack: () -> Unit, onFindProduct: () -> Unit) {
    val app = LocalContext.current.chudoApp
    val candidates by vm.selected.collectAsStateWithLifecycle()
    val note by vm.batchNote.collectAsStateWithLifecycle()
    val progress by vm.labelsProgress.collectAsStateWithLifecycle()
    val printTags by vm.printTags.collectAsStateWithLifecycle()
    val copies by vm.copies.collectAsStateWithLifecycle()
    val template by app.printing.store.lastTemplate.collectAsStateWithLifecycle(null)
    var excluded by rememberSaveable { mutableStateOf<List<String>>(arrayListOf()) }
    var openPreview by rememberSaveable { mutableStateOf(false) }
    val checked = candidates.map { it.barcode }.filterNot { it in excluded }.toSet()

    LabelBatchContent(
        candidates, checked, template ?: Template.TAG_68x38,
        onBack = onBack, onFindProduct = onFindProduct,
        onToggle = { code ->
            excluded = ArrayList(if (code in excluded) excluded - code else excluded + code)
        },
        onToggleAll = {
            excluded = if (checked.size == candidates.size) ArrayList(candidates.map { it.barcode }) else arrayListOf()
        },
        onPrepare = { preview ->
            openPreview = preview
            vm.prepareLabels(checked)
        },
        progress = progress, note = note,
        copies = copies, onCopies = vm::setCopies,
        onRemove = { vm.removeSelected(checked) },
    )
    printTags?.let { tags ->
        PrintSheet(tags, onDismiss = vm::closePrint, openSheetPreview = openPreview, copies = copies, onDone = { message ->
            app.prefs.addActivity(employee, ActivityKind.PRINT, "Друк цінників", "${tags.size} товарів")
            vm.printed(message)
        })
    }
}

@Composable
internal fun LabelBatchContent(
    candidates: List<NetAvailability>,
    checked: Set<String>,
    template: Template,
    onBack: () -> Unit = {},
    onFindProduct: () -> Unit = {},
    onToggle: (String) -> Unit = {},
    onToggleAll: () -> Unit = {},
    onPrepare: (Boolean) -> Unit = {},
    progress: String? = null,
    note: String? = null,
    /** Скільки цінників кожного товару (штрихкод → кількість; немає — 1). */
    copies: Map<String, Int> = emptyMap(),
    onCopies: (String, Int) -> Unit = { _, _ -> },
    /** Прибрати вибрані зі списку без друку. */
    onRemove: () -> Unit = {},
) {
    val m = Mine.colors
    val all = candidates.isNotEmpty() && checked.size == candidates.size
    val available = checked.isNotEmpty() && progress == null
    Column(Modifier.fillMaxSize().background(m.bg).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(R.drawable.ic_redesign_chevron_left), "Назад", Modifier.size(24.dp), tint = m.textSecondary)
            }
            Column(Modifier.padding(start = 4.dp)) {
                Text("Друк цінників", fontSize = 17.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, color = m.text)
                Text("Вибрані й відскановані товари", fontSize = 12.sp, lineHeight = 14.4.sp, color = m.textTertiary)
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            if (candidates.isEmpty()) item {
                Text("Скануйте товари в режимі «Цінник» або знайдіть у залишках.", Modifier.padding(horizontal = 16.dp, vertical = 12.dp), fontSize = 16.sp, color = m.textSecondary)
            }
            else {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 10.dp, top = 4.dp, end = 16.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = onToggleAll, enabled = progress == null) {
                            BatchCheck(all, mixed = checked.isNotEmpty() && !all)
                            Text(if (all) "Зняти всі" else "Вибрати всі", Modifier.padding(start = 8.dp), fontSize = 14.sp, fontWeight = FontWeight.Medium, color = m.text)
                        }
                        if (checked.isNotEmpty()) TextButton(onClick = onRemove, enabled = progress == null) {
                            Text("Прибрати вибрані", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = m.onDanger)
                        }
                    }
                    HorizontalDivider(color = m.line)
                }
                items(candidates, key = { it.barcode }) { product ->
                    val active = product.barcode in checked
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).background(m.card)
                            .toggleable(active, enabled = progress == null, role = Role.Checkbox, onValueChange = { onToggle(product.barcode) })
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BatchCheck(active)
                        Column(Modifier.weight(1f)) {
                            Text(product.item.name.ifBlank { product.barcode }, fontSize = 15.sp, lineHeight = 19.5.sp, fontWeight = FontWeight.Medium, color = m.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOf(ua.chudo.scanner.data.cleanArticle(product.item.article), product.barcode).filter(String::isNotBlank).joinToString(" · "),
                                fontSize = 13.sp, color = m.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (active) BatchCopies(copies[product.barcode] ?: 1, enabled = progress == null) { onCopies(product.barcode, it) }
                    }
                    HorizontalDivider(color = m.line)
                }
            }
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (candidates.isNotEmpty() && template.layout(template.defaultLandscape) != null) {
                        BatchButton("Переглянути аркуш", { onPrepare(true) }, icon = R.drawable.ic_redesign_eye, enabled = available, tonal = true)
                    }
                    BatchButton("Знайти товар", onFindProduct, Modifier.fillMaxWidth(), icon = R.drawable.ic_redesign_search, enabled = progress == null, tonal = true)
                    (progress ?: note)?.let { Text(it, fontSize = 16.sp, color = m.textSecondary) }
                }
            }
        }
        Column(Modifier.fillMaxWidth().background(m.card).navigationBarsPadding()) {
            HorizontalDivider(color = m.line)
            BatchButton(
                batchPrintText(checked.size), { onPrepare(false) },
                Modifier.fillMaxWidth().padding(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 12.dp),
                icon = R.drawable.ic_redesign_printer, enabled = available, primary = true,
            )
        }
    }
}

/** «− 2 +»: скільки цінників цього товару. */
@Composable
private fun BatchCopies(count: Int, enabled: Boolean, onCount: (Int) -> Unit) {
    val m = Mine.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onCount(count - 1) }, enabled = enabled && count > 1, modifier = Modifier.size(48.dp)) {
            Icon(painterResource(R.drawable.ic_redesign_minus), "Менше", Modifier.size(18.dp), tint = if (enabled && count > 1) m.text else m.textTertiary)
        }
        Text("$count шт", Modifier.padding(horizontal = 2.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = m.text)
        IconButton(onClick = { onCount(count + 1) }, enabled = enabled && count < 99, modifier = Modifier.size(48.dp)) {
            Icon(painterResource(R.drawable.ic_redesign_plus), "Більше", Modifier.size(18.dp), tint = if (enabled && count < 99) m.text else m.textTertiary)
        }
    }
}

@Composable
private fun BatchCheck(checked: Boolean, mixed: Boolean = false) {
    val m = Mine.colors
    val selected = checked || mixed
    Surface(
        Modifier.size(20.dp), shape = RoundedCornerShape(5.dp), color = if (selected) m.text else m.card,
        contentColor = m.card, border = BorderStroke(1.5.dp, if (selected) m.text else m.outline),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (selected) Icon(painterResource(if (mixed) R.drawable.ic_redesign_minus else R.drawable.ic_redesign_check), null, Modifier.size(16.dp))
        }
    }
}

@Composable
private fun BatchButton(
    title: String, onClick: () -> Unit, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null,
    enabled: Boolean = true, primary: Boolean = false, tonal: Boolean = false,
) {
    val m = Mine.colors
    Surface(
        onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = ua.chudo.scanner.ui.theme.ButtonHeight),
        shape = RoundedCornerShape(50),
        color = when {
            !enabled -> m.surface
            primary -> m.accent
            tonal -> m.surface
            else -> m.card
        },
        contentColor = when {
            !enabled -> m.textTertiary
            primary -> m.onAccent
            tonal -> m.text
            else -> m.text
        },
        border = if (primary) null else BorderStroke(1.dp, if (tonal) m.line else m.outline),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) Icon(painterResource(icon), null, Modifier.size(20.dp))
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
        }
    }
}

/** «Друкувати · 3 товари»: формат (етикетка, цінник, крупногабарит) обирається у вікні друку. */
internal fun batchPrintText(count: Int): String {
    if (count <= 0) return "Друкувати цінники"
    val word = when {
        count % 100 in 11..14 -> "товарів"
        count % 10 == 1 -> "товар"
        count % 10 in 2..4 -> "товари"
        else -> "товарів"
    }
    return "Друкувати · $count $word"
}
