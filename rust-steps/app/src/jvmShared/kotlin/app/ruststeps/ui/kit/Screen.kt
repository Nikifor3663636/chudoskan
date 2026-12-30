package app.ruststeps.ui.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp

/** Полоса прокрутки: рисует платформа, на телефоне пусто. */
val LocalScrollbar = compositionLocalOf<@Composable BoxScope.(LazyListState) -> Unit> { {} }

/** Окно широкое: разделы — в шапке, страницы — как на сайте. Иначе всё устроено как на телефоне. */
val LocalWide = compositionLocalOf { false }

/** Кнопки окна в левом верхнем углу вместо системной рамки; `null` — рамка обычная. */
val LocalWindowButtons = compositionLocalOf<(@Composable () -> Unit)?> { null }

/** Сколько места слева в верхней полосе занимают кнопки окна. */
val LocalButtonsInset = compositionLocalOf { 0.dp }

/** За свободное место верхней полосы перетаскивают окно ПК. */
val LocalDragArea = compositionLocalOf<Modifier> { Modifier }

/** Верхняя полоса. Место для перетаскивания лежит под содержимым: всё, что нажимается, его закрывает. */
@Composable
fun TopBar(back: Color, content: @Composable () -> Unit) = Box(Modifier.fillMaxWidth().background(back)) {
    Box(Modifier.matchParentSize().then(LocalDragArea.current))
    content()
}

/** Панель сверху узкого экрана. */
@Composable
fun Toolbar(back: Color = Look.colors.background, content: @Composable RowScope.() -> Unit) = TopBar(back) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().height(BAR).padding(start = LocalButtonsInset.current), verticalAlignment = Alignment.CenterVertically, content = content)
}

/** Экран со списком: на телефоне заголовок в панели, на широком экране — первой строкой страницы. */
@Composable
fun Screen(
    title: String,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    about: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    width: Dp = 720.dp,
    gap: Dp = 8.dp,
    /** Столбец справа от списка, если окно позволяет. */
    aside: (@Composable ColumnScope.() -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) = Column(modifier.fillMaxSize().background(Look.colors.background)) {
    val wide = LocalWide.current
    if (!wide) Toolbar {
        if (onBack != null) IconBtn(Icons.Back, "Назад", onBack, Modifier.padding(horizontal = 6.dp)) else Gap(Look.size.margin)
        Label(title, if (onBack != null) Look.type.section else Look.type.title, Modifier.weight(1f).semantics { heading() }, maxLines = 1)
        actions()
        Gap(12.dp)
    }
    BoxWithConstraints(Modifier.weight(1f)) {
        val beside = if (aside != null && maxWidth >= width + ASIDE + 72.dp) ASIDE + 24.dp else 0.dp
        val side = ((maxWidth - width - beside) / 2).coerceAtLeast(Look.size.margin)
        LazyColumn(
            Modifier.fillMaxSize().then(if (wide || onBack != null) Modifier.navigationBarsPadding() else Modifier), state,
            contentPadding = PaddingValues(side, if (wide) 32.dp else 4.dp, side + beside, if (wide) 48.dp else 24.dp), verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            if (wide) item("title") {
                Row(Modifier.fillMaxWidth().padding(bottom = (24.dp - gap).coerceAtLeast(0.dp)), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    if (onBack != null) IconBtn(Icons.Back, "Назад", onBack)
                    Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                        Label(title, Look.type.title, Modifier.semantics { heading() })
                        if (about != null) Label(about, Look.type.small, color = Look.colors.secondary)
                    }
                    if (beside == 0.dp) actions()
                }
            } else if (about != null) item("about") { Label(about, Look.type.small, Modifier.padding(bottom = 8.dp), Look.colors.secondary, 2) }
            content()
        }
        if (beside > 0.dp) Column(Modifier.align(Alignment.TopEnd).padding(top = 32.dp, end = side).width(ASIDE), Arrangement.spacedBy(16.dp), content = aside!!)
        LocalScrollbar.current(this, state)
    }
}

private val ASIDE = 300.dp

/** Нижняя панель шага с кнопками. */
@Composable
fun BottomBar(content: @Composable RowScope.() -> Unit) = Column(Modifier.fillMaxWidth().background(Look.colors.card)) {
    Line()
    Box(Modifier.navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = Look.size.margin, vertical = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically, content)
    }
}
