import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.window.ComposeViewport
import kotlinx.browser.document
import ua.chudo.shared.ui.App

/** Коли Rust-ядро (core.wasm) готове — [then]. Колбек замість Promise: однаково в Kotlin/JS і Kotlin/Wasm. */
@JsName("cw_onCoreReady")
private external fun onCoreReady(then: () -> Unit)

/** Колір сторінки під застосунком (смуги вирізу й полоски «Додому» iPhone) і рядка стану. */
@JsName("cw_setPageColor")
private external fun setPageColor(argb: Int)

/** Веб-версия: ждём Rust-ядро (core.wasm), затем тот же интерфейс, что на iPhone. */
@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    onCoreReady {
        // #app — область без вирізу й полоски «Додому» (index.html, env(safe-area-inset-*)).
        val root = document.getElementById("app") ?: document.body!!
        ComposeViewport(root) {
            App(onSurfaceColor = {
                setPageColor(it.toArgb())
                // Заставку прибираємо, лише коли App справді склався (його LaunchedEffect уже спрацював)
                // і перший кадр намальовано. Раніше — одразу після ComposeViewport: якщо App падав,
                // лишався білий екран, а startup-guard.js вважав, що застосунок запустився.
                kotlinx.browser.window.requestAnimationFrame { document.getElementById("loading")?.remove() }
            })
        }
    }
}
