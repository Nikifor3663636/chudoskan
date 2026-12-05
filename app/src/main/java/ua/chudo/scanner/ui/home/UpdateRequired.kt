package ua.chudo.scanner.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import ua.chudo.scanner.data.AppUpdater
import ua.chudo.scanner.data.UpdateState
import ua.chudo.scanner.ui.theme.Mine
import ua.chudo.scanner.ui.common.MineButton
import ua.chudo.scanner.ui.common.MineTone

/** Тексти екрана обов'язкового оновлення: заголовок, пояснення, кнопка (null — без кнопки), прогрес (null — без смуги). */
data class UpdateTexts(val title: String, val note: String, val button: String?, val progress: Float?)

/** Що показати для стану оновлення; немає нової версії — null (екран не показуємо). */
fun updateTexts(state: UpdateState): UpdateTexts? = when (state) {
    UpdateState.None -> null
    is UpdateState.Available -> UpdateTexts("Оновлення ${state.info.version}", "Готуємо завантаження…", null, null)
    is UpdateState.Downloading -> UpdateTexts(
        "Оновлення ${state.info.version}", "Завантажую… ${(state.progress * 100).toInt()}%", null, state.progress,
    )
    is UpdateState.NeedPermission -> UpdateTexts(
        "Дозвольте встановлення",
        "У налаштуваннях увімкніть «Дозволити з цього джерела» для ЧудоСкан, поверніться й натисніть «Встановити».",
        "Встановити", null,
    )
    is UpdateState.Ready -> UpdateTexts(
        "Оновлення ${state.info.version} готове", "Натисніть «Встановити» у вікні Android.", "Встановити", null,
    )
    is UpdateState.Failed -> UpdateTexts("Оновлення не завантажилось", state.message, "Ще раз", null)
}

/**
 * Нова версія — одразу всім: перевірка щоразу, як застосунок відкривають, завантаження саме починається,
 * а працювати далі можна лише з новою версією (тихо встановити Android не дає — одне натискання «Встановити»).
 */
@Composable
fun UpdateRequired(updater: AppUpdater) {
    val scope = rememberCoroutineScope()
    LifecycleResumeEffect(updater) {
        scope.launch { updater.check() }
        onPauseOrDispose { }
    }
    val state by updater.state.collectAsStateWithLifecycle()
    // Знайшли нову версію — завантажуємо одразу, без натискань.
    LaunchedEffect(state is UpdateState.Available) {
        if (state is UpdateState.Available) updater.download()
    }
    val t = updateTexts(state) ?: return
    val m = Mine.colors
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = m.bg, contentColor = m.text) {
            Column(
                Modifier.fillMaxSize().systemBarsPadding().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(t.title, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                Text(t.note, fontSize = 17.sp, lineHeight = 24.sp, color = m.textSecondary, textAlign = TextAlign.Center)
                if (t.progress != null) LinearProgressIndicator(
                    progress = { t.progress }, modifier = Modifier.fillMaxWidth().height(6.dp), color = m.accent, trackColor = m.line,
                )
                if (t.button != null) MineButton(
                    t.button, { scope.launch { updater.download() } }, Modifier.fillMaxWidth().height(56.dp), tone = MineTone.ACCENT,
                )
            }
        }
    }
}
