package ua.chudo.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_package_search
import ua.chudo.shared.res.ic_redesign_printer
import ua.chudo.shared.res.ic_redesign_scan_barcode
import ua.chudo.shared.res.ic_redesign_search
import ua.chudo.shared.res.ic_redesign_sparkles
import ua.chudo.shared.res.ic_redesign_users

/** «Що нового»: спершу історії, як у прототипі; «Уся історія» — список усіх змін. */
@Composable
fun ChangesScreen(onBack: () -> Unit) {
    var all by rememberSaveable { mutableStateOf(false) }
    if (all) ChangesList(onBack = { all = false }) else WhatsNewStories(onClose = onBack, onAll = { all = true })
}

@Composable
private fun ChangesList(onBack: () -> Unit) {
    val m = Mine.colors
    Column(Modifier.fillMaxSize().background(m.bg).safeDrawingPadding()) {
                // Як у прототипі: «Історія змін» — картка поточної версії й стрічка версій з мітками.
        ProtoTopBar(onBack = onBack)
        LargeTitle("Історія змін")
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 24.dp)) {
            val current = APP_VERSION
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(m.card).padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(m.accent), contentAlignment = Alignment.Center) {
                    Icon(painterResource(Res.drawable.ic_redesign_scan_barcode), null, Modifier.size(26.dp), tint = m.onAccent)
                }
                Column(Modifier.weight(1f)) {
                    Text("ЧудоСкан $current", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = m.text)
                    Text("● Актуальна версія", fontSize = 14.sp, color = m.success)
                }
            }
            RELEASES.forEachIndexed { i, r -> ReleaseNode(r, releaseNote(r.version, current), first = i == 0, last = i == RELEASES.lastIndex) }
        }

    }
}

/** Вузол стрічки: крапка на лінії, версія жирним, під нею — картка з рядками «Мітка · текст». */
@Composable
private fun ReleaseNode(r: Release, note: String?, first: Boolean, last: Boolean) {
    val m = Mine.colors
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(top = if (first) 16.dp else 0.dp)) {
        Box(Modifier.width(24.dp).fillMaxHeight()) {
            if (!last) Box(Modifier.align(Alignment.TopCenter).padding(top = 10.dp).width(2.dp).fillMaxHeight().background(m.line))
            Box(Modifier.align(Alignment.TopCenter).padding(top = 5.dp).size(12.dp).clip(CircleShape).background(if (note != null || first) m.accent else m.textTertiary))
        }
        Column(Modifier.weight(1f).padding(start = 8.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(r.version, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = m.text)
                note?.let { Text(it, fontSize = 14.sp, color = m.textTertiary) }
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(m.card).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                r.items.forEach { (tag, text) ->
                    val color = when (tag) { ChangeTag.NEW -> m.success; ChangeTag.BETTER -> m.warningText; ChangeTag.PRINT -> m.info }
                    Text(
                        androidx.compose.ui.text.buildAnnotatedString {
                            pushStyle(androidx.compose.ui.text.SpanStyle(color = color, fontWeight = FontWeight.Bold)); append(tag.label); pop()
                            append(" · "); append(text)
                        },
                        fontSize = 15.sp, lineHeight = 21.sp, color = m.text,
                    )
                }
            }
        }
    }
}
