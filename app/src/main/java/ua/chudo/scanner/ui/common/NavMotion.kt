package ua.chudo.scanner.ui.common

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally

/** Як змінюється екран: між вкладками нижньої панелі — плавно, решта — «виїжджає» справа, як у прототипі. */
enum class NavMotion { FADE, PUSH }

fun navMotion(from: String?, to: String?, tabs: Set<String>): NavMotion =
    if (from in tabs && to in tabs) NavMotion.FADE else NavMotion.PUSH

private const val PUSH_MS = 220
private const val FADE_MS = 120

/** Новий екран заходить справа; попередній трохи відсувається ліворуч і тьмяніє (як у прототипі: −22%). */
fun pushEnter(m: NavMotion): EnterTransition =
    if (m == NavMotion.FADE) fadeIn(tween(FADE_MS)) else slideInHorizontally(tween(PUSH_MS, easing = FastOutSlowInEasing)) { it }

fun pushExit(m: NavMotion): ExitTransition =
    if (m == NavMotion.FADE) fadeOut(tween(FADE_MS))
    else slideOutHorizontally(tween(PUSH_MS, easing = FastOutSlowInEasing)) { -it * 22 / 100 } + fadeOut(tween(PUSH_MS), targetAlpha = 0.85f)

/** «Назад»: попередній повертається зліва, поточний їде праворуч. */
fun popEnter(m: NavMotion): EnterTransition =
    if (m == NavMotion.FADE) fadeIn(tween(FADE_MS)) else slideInHorizontally(tween(PUSH_MS, easing = FastOutSlowInEasing)) { -it * 22 / 100 }

fun popExit(m: NavMotion): ExitTransition =
    if (m == NavMotion.FADE) fadeOut(tween(FADE_MS)) else slideOutHorizontally(tween(PUSH_MS, easing = FastOutSlowInEasing)) { it }
