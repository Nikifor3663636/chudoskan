package ua.chudo.scanner.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ua.chudo.scanner.ui.common.MineHeader
import ua.chudo.scanner.ui.theme.Mine

@Composable
fun ChangesScreen(onBack: () -> Unit) {
    val colors = Mine.colors
    Column(Modifier.fillMaxSize().background(colors.bg).statusBarsPadding().navigationBarsPadding()) {
        Box(Modifier.padding(horizontal = 16.dp)) { MineHeader("Що нового", onBack) }
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Посада в анкеті", style = MaterialTheme.typography.headlineSmall, color = colors.text)
            Text(
                "Під час реєстрації виберіть свою посаду. Адміністратор одразу побачить її в анкеті співробітника та зможе призначити посаду й права.",
                style = MaterialTheme.typography.bodyLarge, color = colors.textSecondary,
            )
            Text("ЧудоСкан Друк", style = MaterialTheme.typography.headlineSmall, color = colors.text)
            Text("Друк через принтери Windows", style = MaterialTheme.typography.titleMedium, color = colors.text)
            Text(
                "Друкуйте цінники A4 і липкі етикетки 40 × 24 мм через комп’ютер магазину. Підходять USB, мережеві та спільні принтери Windows із драйвером для потрібного формату. Wi‑Fi на принтері не потрібен. Для GoDEX доступний друк EZPL.",
                style = MaterialTheme.typography.bodyLarge, color = colors.textSecondary,
            )
            Text("Як підключитися", style = MaterialTheme.typography.titleMedium, color = colors.text)
            Text(
                "1. Оновіть «ЧудоСкан Друк» на ПК та застосунок на телефоні.\n2. У профілі відкрийте «Принтери» → «Підключити комп’ютер» і введіть шестизначний код із вікна програми. Один код підключає всі доступні черги цього ПК.\n3. Виберіть чергу для потрібного формату під час друку. На ПК можна надіслати тест через кнопку «Тест вибраного принтера».",
                style = MaterialTheme.typography.bodyLarge, color = colors.textSecondary,
            )
        }
    }
}
