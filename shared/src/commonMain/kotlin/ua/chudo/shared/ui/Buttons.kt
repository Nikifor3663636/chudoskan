package ua.chudo.shared.ui

import androidx.compose.foundation.BorderStroke
import ua.chudo.shared.keyboardTarget
import ua.chudo.shared.nativeTextInput
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Однакова висота всіх кнопок з текстом — як на Android («Цінник», «У кошик», «Видати клієнту»). */
val ButtonHeight = 56.dp

/** Чипи, фільтри й перемикачі — як на Android. */
val ChipHeight = 44.dp

/** Текст кнопок і чипів — як на Android. */
val ButtonTextSize = 16.sp

/** Кнопка M3 висотою [ButtonHeight] (як на Android). */
@Composable
fun AppButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) = Button(onClick, modifier.heightIn(min = ButtonHeight), enabled, shape, colors, contentPadding = contentPadding, content = content)

/** Обведена кнопка висотою [ButtonHeight]. */
@Composable
fun AppOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.outlinedShape,
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
    border: BorderStroke? = ButtonDefaults.outlinedButtonBorder(enabled),
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) = OutlinedButton(onClick, modifier.heightIn(min = ButtonHeight), enabled, shape, colors, border = border, contentPadding = contentPadding, content = content)

/** Чип вибору висотою [ChipHeight]. */
@Composable
fun AppFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
) = FilterChip(selected, onClick, label, modifier.heightIn(min = ChipHeight), enabled, leadingIcon = leadingIcon)

/** Чип дії висотою [ChipHeight]. */
@Composable
fun AppAssistChip(
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null,
) = AssistChip(onClick, label, modifier.heightIn(min = ChipHeight), enabled, leadingIcon = leadingIcon)

/**
 * Поле пошуку чи коду: на iPhone у браузері — справжнє HTML-поле поверх (клавіатура з першого дотику,
 * як на екрані входу), деінде — звичайне поле Compose. Текст і тоді малює Compose ([typedColor]),
 * справжнє поле прозоре.
 */
fun androidx.compose.ui.Modifier.typing(
    value: String,
    onValue: (String) -> Unit,
    imeAction: androidx.compose.ui.text.input.ImeAction,
    onIme: () -> Unit,
    textColor: androidx.compose.ui.graphics.Color,
    caretColor: androidx.compose.ui.graphics.Color,
    fontSize: Float = 16f,
    monospace: Boolean = false,
): androidx.compose.ui.Modifier =
    if (!ua.chudo.shared.nativeTextInputs) keyboardTarget()
    else nativeTextInput(value, ua.chudo.shared.NativeInputKind.TEXT, true, imeAction, textColor, caretColor, onValue, {}, onIme, fontSize, monospace)

/**
 * Колір тексту поля Compose. Текст завжди малює Compose; справжнє HTML-поле на iPhone у браузері прозоре —
 * лише курсор (Safari на iPhone не завжди перемальовує текст такого поля над canvas).
 */
fun typedColor(c: androidx.compose.ui.graphics.Color): androidx.compose.ui.graphics.Color = c

/**
 * Текст у полях вводу: шрифт IBM Plex без табличних цифр і розрядки — як у справжньому HTML-полі на iPhone
 * (keyboard.js). Інакше Compose малює текст іншим шрифтом, ніж міряє поле, і курсор відходить від тексту.
 */
@androidx.compose.runtime.Composable
fun fieldTextStyle(fontSize: androidx.compose.ui.unit.TextUnit, color: androidx.compose.ui.graphics.Color): androidx.compose.ui.text.TextStyle =
    androidx.compose.ui.text.TextStyle(fontFamily = androidx.compose.material3.MaterialTheme.typography.bodyLarge.fontFamily, fontSize = fontSize, color = color)
