package ua.chudo.shared.ui

import ua.chudo.shared.keyboardTarget
import ua.chudo.shared.NativeInputKind
import ua.chudo.shared.nativeTextInput
import ua.chudo.shared.nativeTextInputs
import ua.chudo.shared.SystemBack
import ua.chudo.shared.installHintAvailable
import ua.chudo.shared.showInstallHint
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import ua.chudo.shared.res.Res
import ua.chudo.shared.res.ic_redesign_chevron_left
import ua.chudo.shared.res.ic_redesign_chevron_right
import ua.chudo.shared.res.ic_redesign_chevron_down
import ua.chudo.shared.res.ic_redesign_circle_check
import ua.chudo.shared.res.ic_redesign_circle_dot
import ua.chudo.shared.res.ic_redesign_eye
import ua.chudo.shared.res.ic_redesign_eye_off
import ua.chudo.shared.res.logo_wordmark

// Екрани входу й станів акаунта — 1:1 з Android 3.3.28 (ui/auth/LoginMine.kt).

/**
 * Сторінка входу й станів акаунта: біла поверхня, відступи 20, ширина до 460 dp (планшет — по центру).
 * Відступи під виріз, полоску «Додому» й клавіатуру — зовні прокрутки: вміст рівно на висоту
 * видимої області й не з'їжджає під годинник (раніше сторінка була вищою за екран на ці відступи).
 */
@Composable
fun AuthPage(content: @Composable ColumnScope.() -> Unit) {
    val m = Mine.colors
    BoxWithConstraints(Modifier.fillMaxSize().background(m.bg).safeDrawingPadding().imePadding()) {
        val minHeight = maxHeight
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.widthIn(max = 460.dp).fillMaxWidth().heightIn(min = minHeight)
                    .padding(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 20.dp),
            ) {
                content()
                CopyrightText(Modifier.align(Alignment.CenterHorizontally).padding(top = 16.dp))
            }
        }
    }
}

/** Екран із верхньою панеллю на поверхні: «Відновлення пароля», «Анкета», «Ваш магазин». */
@Composable
fun AuthNavPage(
    title: String,
    onBack: () -> Unit,
    sub: String? = null,
    header: @Composable ColumnScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val m = Mine.colors
    // «Назад» браузера й жест від лівого краю — як стрілка в шапці (а не геть із сайту).
    var left by remember { mutableStateOf(false) }
    SystemBack(depth = 2, canGoBack = { !left }, onBack = { left = true; onBack() })
    Column(Modifier.fillMaxSize().background(m.card).safeDrawingPadding().imePadding().edgeSwipeBack(onBack)) {
        Row(
            Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(Res.drawable.ic_redesign_chevron_left), "Назад", Modifier.size(24.dp), tint = m.textSecondary)
            }
            Column(Modifier.weight(1f).padding(start = 4.dp)) {
                Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = m.text, maxLines = 1)
                sub?.let { Text(it, fontSize = 12.sp, lineHeight = 14.sp, color = m.textTertiary) }
            }
        }
        HorizontalDivider(color = m.line)
        header()
        // Планшет / альбомна орієнтація: форма не розтягується на всю ширину, а стоїть по центру.
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth(), content = content)
        }
    }
}

@Composable
fun AuthLogo(width: Dp, modifier: Modifier = Modifier) {
    Image(painterResource(Res.drawable.logo_wordmark), "Чудо Острів", modifier.width(width), contentScale = ContentScale.FillWidth)
}

/** Поле як у прототипі: жирний підпис 13 sp, поле, підказка або червона помилка під ним. */
@Composable
fun AuthField(label: String, hint: String? = null, error: String? = null, content: @Composable () -> Unit) {
    val m = Mine.colors
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, Modifier.padding(start = 4.dp), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = m.text)
        content()
        when {
            error != null -> Text(error, Modifier.padding(start = 4.dp), fontSize = 13.sp, lineHeight = 17.sp, color = m.onDanger)
            hint != null -> Text(hint, Modifier.padding(start = 4.dp), fontSize = 13.sp, color = m.textTertiary)
        }
    }
}

/** Форма поля: 54 dp, кути 16, біле на сірому тлі сторінки. */
val AuthFieldShape = RoundedCornerShape(16.dp)

/** Поле: рамка 1 dp; у фокусі — помаранчева 2 dp, з помилкою — червона 2 dp. */
@Composable
fun AuthInputBox(
    focused: Boolean,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val m = Mine.colors
    val ring = when {
        isError -> m.onDanger
        focused -> m.accent
        else -> m.outline
    }
    Row(
        modifier.fillMaxWidth().heightIn(min = 54.dp).clip(AuthFieldShape).background(m.card, AuthFieldShape)
            .border(if (isError || focused) 2.dp else 1.dp, ring, AuthFieldShape).padding(start = 14.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
fun AuthTextInput(
    value: String,
    onChange: (String) -> Unit,
    enabled: Boolean = true,
    placeholder: String = "",
    keyboard: KeyboardType = KeyboardType.Text,
    isError: Boolean = false,
    leading: DrawableResource? = null,
) {
    val m = Mine.colors
    var focused by remember { mutableStateOf(false) }
    AuthInputBox(focused, isError = isError) {
        leading?.let { Icon(painterResource(it), null, Modifier.size(18.dp), tint = m.textTertiary) }
        BasicTextField(
            value = value, onValueChange = onChange, enabled = enabled, singleLine = true,
            textStyle = TextStyle(fontSize = 17.sp, color = fieldText(m.text)),
            cursorBrush = SolidColor(m.accent),
            keyboardOptions = KeyboardOptions(keyboardType = keyboard),
            modifier = Modifier.weight(1f)
                .authInput(value, nativeKindFor(keyboard), enabled, ImeAction.Default, onChange, { focused = it })
                .onFocusChanged { if (!nativeTextInputs) focused = it.isFocused },
            decorationBox = { inner ->
                if (value.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, fontSize = 17.sp, color = m.textTertiary)
                inner()
            },
        )
    }
}

/** Яку клавіатуру відкриває справжнє поле на iPhone: цифрову з крапкою для чисел і IP, звичайну для решти. */
fun nativeKindFor(keyboard: KeyboardType): NativeInputKind = when (keyboard) {
    KeyboardType.Decimal, KeyboardType.Number -> NativeInputKind.DECIMAL
    KeyboardType.Phone -> NativeInputKind.PHONE
    else -> NativeInputKind.TEXT
}

/** «+380» сірим і 9 цифр з маскою XX XXX XX XX. Приймає й вставку «0671234567» / «+380…». */
@Composable
fun MinePhoneField(
    digits: String,
    enabled: Boolean,
    isError: Boolean = false,
    imeAction: ImeAction = ImeAction.Default,
    onIme: () -> Unit = {},
    onChange: (String) -> Unit,
) {
    val m = Mine.colors
    var focused by remember { mutableStateOf(false) }
    AuthInputBox(focused, isError = isError) {
        Text("+380", fontSize = 17.sp, color = m.textTertiary)
        BasicTextField(
            value = digits,
            onValueChange = { onChange(phoneDigits(it)) },
            enabled = enabled, singleLine = true,
            textStyle = TextStyle(fontSize = 17.sp, color = fieldText(m.text)),
            cursorBrush = SolidColor(m.accent),
            visualTransformation = PhoneMask,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = imeAction),
            keyboardActions = KeyboardActions(onAny = { onIme() }),
            modifier = Modifier.weight(1f)
                .authInput(spacedPhone(digits), NativeInputKind.PHONE, enabled, imeAction, { onChange(phoneDigits(it)) }, { focused = it }, onIme)
                .onFocusChanged { if (!nativeTextInputs) focused = it.isFocused },
            decorationBox = { inner ->
                if (digits.isEmpty()) Text("XX XXX XX XX", fontSize = 17.sp, color = m.textTertiary)
                inner()
            },
        )
    }
}

/** 9 цифр після +380 з пробілами, як [PhoneMask]: «671234567» → «67 123 45 67». */
internal fun spacedPhone(digits: String): String =
    buildString { digits.forEachIndexed { i, c -> if (i == 2 || i == 5 || i == 7) append(' '); append(c) } }

/**
 * Текст поля завжди малює Compose (з маскою номера й крапками пароля). На iPhone у браузері справжнє HTML-поле
 * зверху прозоре — лише клавіатура й курсор: Safari на iPhone не завжди перемальовує текст такого поля над
 * canvas, і введене було не видно.
 */
private fun fieldText(color: Color): Color = color

/**
 * Поле входу: на iPhone у браузері — справжнє HTML-поле поверх (клавіатура з першого дотику в будь-якому
 * браузері), деінде — звичайне поле Compose ([keyboardTarget] нічого не змінює поза вебом).
 */
@Composable
private fun Modifier.authInput(
    shown: String,
    kind: NativeInputKind,
    enabled: Boolean,
    imeAction: ImeAction,
    onValue: (String) -> Unit,
    onFocus: (Boolean) -> Unit,
    onIme: () -> Unit = {},
): Modifier {
    if (!nativeTextInputs) return keyboardTarget()
    val m = Mine.colors
    return nativeTextInput(shown, kind, enabled, imeAction, m.text, m.accent, onValue, onFocus, onIme, fontSize = 17f)
}

/** Введене в поле телефону → 9 цифр після +380 («0671234567», «+380 67…» → «671234567»). */
fun phoneDigits(raw: String): String {
    var d = raw.filter(Char::isDigit)
    if (d.length > 9 && d.startsWith("380")) d = d.drop(3)
    return d.trimStart('0').take(9)
}

@Composable
fun MinePasswordField(
    value: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    imeAction: ImeAction = ImeAction.Default,
    onIme: () -> Unit = {},
    onChange: (String) -> Unit,
) {
    val m = Mine.colors
    var focused by remember { mutableStateOf(false) }
    var visible by rememberSaveable { mutableStateOf(false) }
    AuthInputBox(focused, isError = isError) {
        BasicTextField(
            value = value, onValueChange = onChange, enabled = enabled, singleLine = true,
            textStyle = TextStyle(fontSize = 17.sp, color = fieldText(m.text)),
            cursorBrush = SolidColor(m.accent),
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = imeAction),
            keyboardActions = KeyboardActions(onAny = { onIme() }),
            modifier = modifier.weight(1f)
                .authInput(
                    value, if (visible) NativeInputKind.PASSWORD_VISIBLE else NativeInputKind.PASSWORD,
                    enabled, imeAction, onChange, { focused = it }, onIme,
                )
                .onFocusChanged { if (!nativeTextInputs) focused = it.isFocused },
        )
        IconButton(onClick = { visible = !visible }, modifier = Modifier.size(48.dp)) {
            Icon(
                painterResource(if (visible) Res.drawable.ic_redesign_eye_off else Res.drawable.ic_redesign_eye),
                if (visible) "Сховати пароль" else "Показати пароль", Modifier.size(20.dp), tint = m.textTertiary,
            )
        }
    }
}

/** Висота кнопок входу: 54 dp — зручно пальцем; з великим шрифтом системи кнопка росте, текст не обрізається. */
val AuthButtonHeight = 54.dp

/** Основна кнопка: 54 dp, помаранчева пігулка, жирний текст 16 sp. */
@Composable
fun AuthPrimaryButton(text: String, busy: Boolean, modifier: Modifier = Modifier, large: Boolean = false, onClick: () -> Unit) {
    val m = Mine.colors
    Surface(
        onClick = onClick, enabled = !busy, modifier = modifier.fillMaxWidth().heightIn(min = if (large) 64.dp else AuthButtonHeight),
        shape = Mine.pillShape, color = m.accent, contentColor = m.onAccent,
    ) {
        Box(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
            if (busy) CircularProgressIndicator(Modifier.size(if (large) 26.dp else 20.dp), strokeWidth = 2.dp, color = m.onAccent)
            else if (large) Text(text, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            else Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        }
    }
}

/** Текстова кнопка M3: 48 dp, пігулка. */
@Composable
fun AuthGhostButton(text: String, modifier: Modifier = Modifier, color: Color = Mine.colors.link, onClick: () -> Unit) {
    Box(
        modifier.fillMaxWidth().heightIn(min = 48.dp).clip(Mine.pillShape).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = color, textAlign = TextAlign.Center)
    }
}

/** Outlined-кнопка M3: пігулка; [fill] — на всю ширину (як основна), інакше за текстом. */
@Composable
fun AuthSecondarySmall(text: String, modifier: Modifier = Modifier, fill: Boolean = false, onClick: () -> Unit) {
    val m = Mine.colors
    Surface(
        onClick = onClick, modifier = modifier.then(if (fill) Modifier.fillMaxWidth() else Modifier).heightIn(min = AuthButtonHeight),
        shape = Mine.pillShape, color = Color.Transparent, contentColor = m.link, border = BorderStroke(1.dp, m.outline),
    ) {
        Box(Modifier.padding(horizontal = 24.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
            Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
    }
}

/** Ширина логотипа «Чудо Острів» угорі екрана входу. */
val LOGIN_LOGO_WIDTH = 180.dp

/** Великий заголовок екрана входу й анкети («Вхід», «Реєстрація») і підзаголовок під ним. */
@Composable
fun AuthTitle(title: String, sub: String) {
    val m = Mine.colors
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp, color = m.text)
        Text(sub, fontSize = 16.sp, lineHeight = 22.sp, color = m.textSecondary)
    }
}

/**
 * Банер «iPhone: відкрили з месенджера?» — лише в браузері ([installHintAvailable]);
 * натискання показує підказку «Відкрити в Safari» → «На екран „Додому“».
 */
@Composable
fun InstallHintBanner(modifier: Modifier = Modifier) {
    if (!installHintAvailable) return
    val m = Mine.colors
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier.fillMaxWidth().clip(shape).background(m.infoTint, shape).clickable(onClick = ::showInstallHint)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).background(m.card, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            // Три крапки малюємо самі: у веб-шрифті немає символу «⋯».
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(3) { Box(Modifier.size(4.5.dp).background(m.info, CircleShape)) }
            }
        }
        Column(Modifier.weight(1f)) {
            Text("iPhone: відкрили з месенджера?", fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, color = m.text)
            Text("Покажемо, як відкрити в Safari", fontSize = 14.sp, lineHeight = 19.sp, color = m.textSecondary)
        }
        Icon(painterResource(Res.drawable.ic_redesign_chevron_right), null, Modifier.size(18.dp), tint = m.info)
    }
}

/** Форма входу як у прототипі: банер Safari, логотип, «Вхід», телефон, пароль, «Забули пароль?», «Увійти», реєстрація внизу. */
@Composable
fun ColumnScope.LoginMineForm(
    digits: String,
    password: String,
    error: String?,
    busy: Boolean,
    onDigits: (String) -> Unit,
    onPassword: (String) -> Unit,
    onSubmit: () -> Unit,
    onForgot: () -> Unit,
    onRegister: () -> Unit,
) {
    val m = Mine.colors
    val passwordFocus = remember { FocusRequester() }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        InstallHintBanner()
        // Лише логотип «Чудо Острів» (без значка й назви застосунку) — рішення власника 08.12.
        AuthLogo(LOGIN_LOGO_WIDTH, Modifier.padding(top = 6.dp))
        Box(Modifier.padding(top = 8.dp)) { AuthTitle("Вхід", "Номер телефону й пароль. Без SMS.") }
        // «Далі» на клавіатурі — у поле пароля, «Готово» — увійти.
        AuthField("Телефон") {
            MinePhoneField(digits, !busy, imeAction = ImeAction.Next, onIme = { passwordFocus.requestFocus() }, onChange = onDigits)
        }
        AuthField("Пароль", error = error) {
            MinePasswordField(
                password, !busy, isError = error != null, imeAction = ImeAction.Done, onIme = onSubmit,
                modifier = Modifier.focusRequester(passwordFocus), onChange = onPassword,
            )
        }
        Text(
            "Забули пароль?",
            Modifier.align(Alignment.End).clip(Mine.pillShape).clickable(onClick = onForgot)
                .heightIn(min = 44.dp).padding(horizontal = 8.dp, vertical = 10.dp),
            fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = m.info,
        )
        AuthPrimaryButton("Увійти", busy, onClick = onSubmit)
    }
    Spacer(Modifier.height(24.dp))
    Spacer(Modifier.weight(1f))
    Row(
        Modifier.align(Alignment.CenterHorizontally).clip(Mine.pillShape).clickable(onClick = onRegister)
            .heightIn(min = 48.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Вперше тут? ", fontSize = 15.sp, color = m.textSecondary)
        Text("Зареєструватися", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = m.info)
    }
}

/** `.state`: кругла іконка, заголовок, текст. */
@Composable
fun AuthStateBlock(icon: DrawableResource, title: String, text: String, titleSize: Int = 20) {
    val m = Mine.colors
    Column(
        Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(48.dp).background(m.surface, CircleShape).border(1.dp, m.line, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(icon), null, Modifier.size(24.dp), tint = m.textSecondary)
        }
        Text(title, fontSize = titleSize.sp, fontWeight = FontWeight.SemiBold, color = m.text, textAlign = TextAlign.Center)
        Text(text, Modifier.widthIn(max = 300.dp), fontSize = 15.sp, lineHeight = 22.sp, color = m.textSecondary, textAlign = TextAlign.Center)
    }
}

/** Заставка: логотип і «Перевіряємо вхід…». */
@Composable
fun AuthSplash() {
    val m = Mine.colors
    Box(Modifier.fillMaxSize().background(m.card).safeDrawingPadding()) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(22.dp)) {
            AuthLogo(180.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = m.textTertiary)
                Text("Перевіряємо вхід…", fontSize = 14.sp, color = m.textTertiary)
            }
        }
    }
}

/** Крок очікування у списку «Анкету отримано → Чекаємо → Вхід». */
enum class StepState { DONE, ACTIVE, TODO }

@Composable
fun AuthSteps(steps: List<Triple<StepState, String, String?>>) {
    val m = Mine.colors
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().background(m.card, shape).border(1.dp, m.line, shape)) {
        steps.forEachIndexed { i, (state, title, sub) ->
            if (i > 0) HorizontalDivider(color = m.line)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                when (state) {
                    StepState.DONE -> Icon(painterResource(Res.drawable.ic_redesign_circle_check), null, Modifier.size(18.dp), tint = m.text)
                    StepState.ACTIVE -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = m.text)
                    StepState.TODO -> Icon(painterResource(Res.drawable.ic_redesign_circle_dot), null, Modifier.size(18.dp), tint = m.textTertiary)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = if (state == StepState.TODO) m.textTertiary else m.text)
                    sub?.let { Text(it, fontSize = 13.sp, color = m.textTertiary) }
                }
            }
        }
    }
}

/**
 * Анкета як у прототипі: кругла «Назад», «Крок 1 з 2» по центру, прокрутка з полями,
 * кнопка [bottom] закріплена внизу (над клавіатурою). Сіре тло, ширина форми до 560 dp.
 */
@Composable
fun AuthStepPage(
    step: String?,
    onBack: () -> Unit,
    bottom: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val m = Mine.colors
    // «Назад» браузера й жест від лівого краю — як стрілка в шапці (а не геть із сайту).
    var left by remember { mutableStateOf(false) }
    SystemBack(depth = 2, canGoBack = { !left }, onBack = { left = true; onBack() })
    Column(
        Modifier.fillMaxSize().background(m.bg).safeDrawingPadding().imePadding().edgeSwipeBack(onBack),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(start = 12.dp, top = 8.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(m.card, CircleShape).clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(Res.drawable.ic_redesign_chevron_left), "Назад", Modifier.size(22.dp), tint = m.text)
            }
            Text(
                step.orEmpty(), Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                color = m.textSecondary, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.width(44.dp))
        }
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(start = 20.dp, top = 10.dp, end = 20.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = content,
            )
        }
        Box(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 16.dp)) { bottom() }
    }
}

/** Поле-вибір («Магазин», «Посада»): значення або сіра підказка й стрілка вниз; червона рамка, коли не вибрано. */
@Composable
fun AuthPickBox(value: String?, placeholder: String, enabled: Boolean, isError: Boolean = false, onClick: () -> Unit) {
    val m = Mine.colors
    AuthInputBox(
        focused = false, isError = isError,
        modifier = Modifier.clickable(enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick),
    ) {
        Text(
            value ?: placeholder, Modifier.weight(1f).padding(vertical = 8.dp), fontSize = 17.sp,
            color = if (value == null) m.textTertiary else m.text,
            maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
        Icon(painterResource(Res.drawable.ic_redesign_chevron_down), null, Modifier.size(18.dp), tint = m.textTertiary)
        Spacer(Modifier.width(6.dp))
    }
}
