package app.ruststeps.ui.kit

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.hazeSource

/** Полоса прокрутки: рисует платформа, на телефоне пусто. */
val LocalScrollbar = compositionLocalOf<@Composable BoxScope.(LazyListState) -> Unit> { {} }

/** Сколько места внизу занимает панель вкладок. */
val LocalBottomBar = compositionLocalOf { 0.dp }

/** Сколько места сверху занимают кнопки окна на ПК. */
val LocalTopInset = compositionLocalOf { 0.dp }

/** Кнопки окна в левом верхнем углу вместо системной рамки; `null` — рамка обычная. Их центры — в 24 dp от верха. */
val LocalWindowButtons = compositionLocalOf<(@Composable () -> Unit)?> { null }

/**
 * Экран в стиле iOS: крупный заголовок прокручивается вместе с содержимым, а в шапке вместо него
 * появляется мелкий. Кнопки шапки висят над текстом, под ними он плавно гаснет.
 */
@Composable
fun Screen(
    title: String,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    eyebrow: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    width: Dp = 720.dp,
    showTitle: Boolean = true,
    /** В шапке нет кнопок. */
    plain: Boolean = false,
    /** Панель, прижатая к низу экрана: например, кнопка «Проверить». */
    bottom: (@Composable () -> Unit)? = null,
    bottomHeight: Dp = 0.dp,
    gap: Dp = 24.dp,
    content: LazyListScope.() -> Unit,
) = BoxWithConstraints(modifier.fillMaxSize().background(Look.colors.background)) {
    val side = ((maxWidth - width) / 2).coerceAtLeast(Look.size.margin)
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + LocalTopInset.current
    val bar = Look.size.bar
    val collapsed by remember(state) { derivedStateOf { state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 90 } }
    // Нет кнопок в шапке — заголовок поднимается выше, как на главных экранах iOS.
    val head = if (onBack == null && plain) 20.dp else bar + 4.dp
    val haze = LocalHaze.current
    LazyColumn(
        Modifier.fillMaxSize().then(if (haze != null) Modifier.hazeSource(haze) else Modifier), state, verticalArrangement = Arrangement.spacedBy(gap),
        contentPadding = PaddingValues(side, top + head, side, LocalBottomBar.current + bottomHeight + 32.dp),
    ) {
        if (showTitle) item("title") {
            Column(Modifier.fillMaxWidth().padding(bottom = 0.dp)) {
                if (eyebrow != null) Label(eyebrow, Look.type.footnote.copy(fontWeight = FontWeight.SemiBold), color = Look.colors.secondary)
                Label(title, Look.type.large, Modifier.semantics { heading() })
            }
        }
        content()
    }
    LocalScrollbar.current(this, state)
    TopBar(if (showTitle) title else "", collapsed, top, onBack, actions)
    if (bottom != null) Box(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .background(Brush.verticalGradient(0f to Look.colors.background.copy(alpha = 0f), 0.35f to Look.colors.background.copy(alpha = 0.94f)))
            .padding(horizontal = side).padding(bottom = LocalBottomBar.current + 12.dp, top = 20.dp),
    ) { bottom() }
}

@Composable
fun BoxScope.TopBar(title: String, collapsed: Boolean, top: Dp, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit) {
    val back = Look.colors.background
    val shown by animateFloatAsState(if (collapsed) 1f else 0f)
    Box(
        Modifier.align(Alignment.TopCenter).fillMaxWidth().height(top + Look.size.bar + 14.dp).alpha(shown)
            .background(Brush.verticalGradient(0f to back.copy(alpha = 0.98f), 0.62f to back.copy(alpha = 0.9f), 1f to back.copy(alpha = 0f))),
    )
    Row(
        Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(top = top).height(Look.size.bar).padding(horizontal = 14.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        if (onBack != null) RoundBtn(Icons.Back, "Назад", onBack)
        Label(title, Look.type.headline, Modifier.weight(1f).alpha(shown).padding(horizontal = 4.dp), maxLines = 1, align = if (onBack == null) TextAlign.Start else TextAlign.Center)
        actions()
    }
}
