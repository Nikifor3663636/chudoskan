package ua.chudo.shared.ui

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith

/** Напрям переходу, як у прототипі: між вкладками й заміною — плавно, вперед — справа, «Назад» — зліва. */
enum class NavMotion { FADE, PUSH, POP }

fun navMotion(fromDepth: Int, toDepth: Int, bothTabs: Boolean): NavMotion = when {
    bothTabs || fromDepth == toDepth -> NavMotion.FADE
    toDepth > fromDepth -> NavMotion.PUSH
    else -> NavMotion.POP
}

private const val PUSH_MS = 300
private const val FADE_MS = 180

/** Новий екран виїжджає справа, попередній відсувається на 22% ліворуч; «Назад» — навпаки. */
fun navTransform(m: NavMotion): ContentTransform {
    val ease = tween<androidx.compose.ui.unit.IntOffset>(PUSH_MS, easing = FastOutSlowInEasing)
    return when (m) {
        NavMotion.FADE -> fadeIn(tween(FADE_MS)) togetherWith fadeOut(tween(FADE_MS))
        NavMotion.PUSH -> slideInHorizontally(ease) { it } togetherWith (slideOutHorizontally(ease) { -it * 22 / 100 } + fadeOut(tween(PUSH_MS), targetAlpha = 0.85f))
        NavMotion.POP -> slideInHorizontally(ease) { -it * 22 / 100 } togetherWith slideOutHorizontally(ease) { it }
    }.also { it.targetContentZIndex = if (m == NavMotion.POP) -1f else 1f }
}
