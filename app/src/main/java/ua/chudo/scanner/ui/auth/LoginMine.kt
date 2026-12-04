package ua.chudo.scanner.ui.auth

import androidx.annotation.DrawableRes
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.res.painterResource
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
import ua.chudo.scanner.R
import ua.chudo.scanner.ui.theme.Mine

/**
 * Сторінка входу й станів акаунта: біла поверхня, відступи 20, ширина до 460 dp (планшет — по центру).
 * Відступи під рядок стану, панель навігації й клавіатуру — зовні прокрутки: вміст рівно на висоту
 * видимої області й не з'їжджає під годинник (раніше сторінка була вищою за екран на ці відступи).
 */
@Composable
fun AuthPage(content: @Composable ColumnScope.() -> Unit) {
    val m = Mine.colors
    BoxWithConstraints(
        Modifier.fillMaxSize().background(m.card).statusBarsPadding().navigationBarsPadding().imePadding(),
    ) {
        val minHeight = maxHeight
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.widthIn(max = 460.dp).fillMaxWidth().heightIn(min = minHeight)
                    .padding(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 20.dp),
                content = content,
            )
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
    Column(Modifier.fillMaxSize().background(m.card).statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(
            Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(R.drawable.ic_redesign_chevron_left), "Назад", Modifier.size(24.dp), tint = m.textSecondary)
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
    Image(
        painterResource(R.drawable.logo_wordmark), "Чудо Острів",
        modifier.width(width), contentScale = ContentScale.FillWidth,
    )
}

/** Поле як `.field`: підпис 13 sp, поле 44 dp, підказка або помилка під ним. */
@Composable
fun AuthField(label: String, hint: String? = null, error: String? = null, content: @Composable () -> Unit) {
    val m = Mine.colors
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = m.textSecondary)
        content()
        when {
            error != null -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_redesign_circle_alert), null, Modifier.size(16.dp), tint = m.danger)
                Text(error, fontSize = 13.sp, lineHeight = 17.sp, color = m.danger)
            }
            hint != null -> Text(hint, fontSize = 13.sp, color = m.textTertiary)
        }
    }
}

/** Поле M3 (outlined): 56 dp, 4 dp; у фокусі — рамка 2 dp кольору primary, з помилкою — error. */
@Composable
fun AuthInputBox(
    focused: Boolean,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val m = Mine.colors
    val shape = Mine.fieldShape
    val ring = when {
        isError -> m.onDanger
        focused -> m.info
        else -> m.outline
    }
    Row(
        modifier.fillMaxWidth()
            .heightIn(min = 56.dp).border(if (isError || focused) 2.dp else 1.dp, ring, shape).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
fun AuthTextInput(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    placeholder: String = "",
    keyboard: KeyboardType = KeyboardType.Text,
    isError: Boolean = false,
    @DrawableRes leading: Int? = null,
    imeAction: ImeAction = ImeAction.Default,
    onIme: () -> Unit = {},
    capitalization: androidx.compose.ui.text.input.KeyboardCapitalization = androidx.compose.ui.text.input.KeyboardCapitalization.None,
) {
    val m = Mine.colors
    var focused by remember { mutableStateOf(false) }
    AuthInputBox(focused, isError = isError) {
        leading?.let { Icon(painterResource(it), null, Modifier.size(18.dp), tint = m.textTertiary) }
        BasicTextField(
            value = value, onValueChange = onChange, enabled = enabled, singleLine = true,
            textStyle = TextStyle(fontSize = 16.sp, color = m.text),
            cursorBrush = SolidColor(m.info),
            keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = imeAction, capitalization = capitalization),
            keyboardActions = KeyboardActions(onAny = { onIme() }),
            modifier = modifier.weight(1f).onFocusChanged { focused = it.isFocused },
            decorationBox = { inner ->
                if (value.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, fontSize = 16.sp, color = m.textTertiary)
                inner()
            },
        )
    }
}

/** «+380» сірим і 9 цифр з маскою XX XXX XX XX. */
@Composable
fun MinePhoneField(
    digits: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    imeAction: ImeAction = ImeAction.Default,
    onIme: () -> Unit = {},
    onChange: (String) -> Unit,
) {
    val m = Mine.colors
    var focused by remember { mutableStateOf(false) }
    AuthInputBox(focused, isError = isError) {
        Text("+380", fontSize = 14.sp, color = m.textTertiary)
        BasicTextField(
            value = digits,
            onValueChange = { raw ->
                var d = raw.filter(Char::isDigit)
                if (d.length > 9 && d.startsWith("380")) d = d.drop(3)
                onChange(d.trimStart('0').take(9))
            },
            enabled = enabled, singleLine = true,
            textStyle = TextStyle(fontSize = 16.sp, color = m.text),
            cursorBrush = SolidColor(m.info),
            visualTransformation = PhoneMask,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = imeAction),
            keyboardActions = KeyboardActions(onAny = { onIme() }),
            modifier = modifier.weight(1f).onFocusChanged { focused = it.isFocused },
            decorationBox = { inner ->
                if (digits.isEmpty()) Text("XX XXX XX XX", fontSize = 16.sp, color = m.textTertiary)
                inner()
            },
        )
    }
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
            textStyle = TextStyle(fontSize = 16.sp, color = m.text),
            cursorBrush = SolidColor(m.info),
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = imeAction),
            keyboardActions = KeyboardActions(onAny = { onIme() }),
            modifier = modifier.weight(1f).onFocusChanged { focused = it.isFocused },
        )
        IconButton(onClick = { visible = !visible }, modifier = Modifier.size(48.dp)) {
            Icon(
                painterResource(if (visible) R.drawable.ic_redesign_eye_off else R.drawable.ic_redesign_eye),
                if (visible) "Сховати пароль" else "Показати пароль", Modifier.size(18.dp), tint = m.textSecondary,
            )
        }
    }
}

/** Висота кнопок входу: 52 dp — зручно пальцем; з великим шрифтом системи кнопка росте, текст не обрізається. */
val AuthButtonHeight = 52.dp

/** Основна кнопка M3 (filled): 52 dp, пігулка. */
@Composable
fun AuthPrimaryButton(text: String, busy: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val m = Mine.colors
    Surface(
        onClick = onClick, enabled = !busy, modifier = modifier.fillMaxWidth().heightIn(min = AuthButtonHeight),
        shape = Mine.pillShape, color = m.accent, contentColor = m.onAccent,
    ) {
        Box(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = m.onAccent)
            else Text(text, style = androidx.compose.material3.MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        }
    }
}

/** Текстова кнопка M3: 48 dp, пігулка, колір primary. */
@Composable
fun AuthGhostButton(text: String, modifier: Modifier = Modifier, color: Color = Mine.colors.link, onClick: () -> Unit) {
    Box(
        modifier.fillMaxWidth().heightIn(min = 48.dp).clip(Mine.pillShape).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = androidx.compose.material3.MaterialTheme.typography.labelLarge, color = color, textAlign = TextAlign.Center)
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
            Text(text, style = androidx.compose.material3.MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
    }
}


/** Ширина логотипа на екрані входу (по центру, над формою). */
val LOGIN_LOGO_WIDTH = 200.dp

/** Форма входу як у дизайні: телефон, пароль, «Увійти», «Забули пароль?», анкета внизу. */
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
    // Логотип «Чудо Острів» — по центру, великий і одразу над формою (рішення власника 04.12).
    Spacer(Modifier.height(16.dp))
    Spacer(Modifier.weight(0.5f))
    AuthLogo(LOGIN_LOGO_WIDTH, Modifier.align(Alignment.CenterHorizontally))
    Spacer(Modifier.height(28.dp))
    Column(Modifier.fillMaxWidth()) {
        Text("Вхід для співробітників", Modifier.fillMaxWidth(), fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.39).sp, color = m.text, textAlign = TextAlign.Center)
        Text("Номер телефону й пароль, які ви вказали в анкеті.", Modifier.fillMaxWidth().padding(top = 6.dp), fontSize = 15.sp, lineHeight = 22.sp, color = m.textSecondary, textAlign = TextAlign.Center)
        Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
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
        }
        AuthPrimaryButton("Увійти", busy, Modifier.padding(top = 24.dp), onSubmit)
        AuthGhostButton("Забули пароль?", Modifier.padding(top = 4.dp), onClick = onForgot)
    }
    Spacer(Modifier.height(24.dp))
    Spacer(Modifier.weight(1f))
    // Анкета — текст і кнопка на всю ширину: не тісно навіть із великим шрифтом і на вузькому екрані.
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HorizontalDivider(color = m.line)
        Text(
            "Ще немає акаунта?", Modifier.fillMaxWidth().padding(top = 8.dp),
            fontSize = 15.sp, color = m.textSecondary, textAlign = TextAlign.Center,
        )
        AuthSecondarySmall("Заповнити анкету", fill = true, onClick = onRegister)
    }
}

/** `.state`: кругла іконка, заголовок, текст. */
@Composable
fun AuthStateBlock(@DrawableRes icon: Int, title: String, text: String, titleSize: Int = 20) {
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

/** Заставка: логотип, «Перевіряємо вхід…», версія внизу. */
@Composable
fun AuthSplash(version: String) {
    val m = Mine.colors
    Box(Modifier.fillMaxSize().background(m.card).navigationBarsPadding()) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(22.dp)) {
            AuthLogo(180.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = m.textTertiary)
                Text("Перевіряємо вхід…", fontSize = 14.sp, color = m.textTertiary)
            }
        }
        if (version.isNotBlank()) Text(
            "ЧудоСкан $version", Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp), fontSize = 12.sp, color = m.textTertiary,
        )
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
                    StepState.DONE -> Icon(painterResource(R.drawable.ic_redesign_circle_check), null, Modifier.size(18.dp), tint = m.text)
                    StepState.ACTIVE -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = m.text)
                    StepState.TODO -> Icon(painterResource(R.drawable.ic_redesign_circle_dot), null, Modifier.size(18.dp), tint = m.textTertiary)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = if (state == StepState.TODO) m.textTertiary else m.text)
                    sub?.let { Text(it, fontSize = 13.sp, color = m.textTertiary) }
                }
            }
        }
    }
}
