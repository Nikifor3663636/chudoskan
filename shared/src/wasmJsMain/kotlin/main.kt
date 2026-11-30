import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.window.ComposeViewport
import kotlinx.browser.document
import ua.chudo.shared.ui.App
import kotlin.js.Promise

@JsFun("() => globalThis.chudoCoreReady")
private external fun coreReady(): Promise<JsAny?>

/** Колір сторінки під застосунком (смуги вирізу й полоски «Додому» iPhone) і рядка стану. */
@JsFun(
    """(argb) => {
        const c = '#' + ((argb >>> 0) & 0xFFFFFF).toString(16).padStart(6, '0');
        document.documentElement.style.background = c;
        document.body.style.background = c;
        const m = document.querySelector('meta[name="theme-color"]');
        if (m) m.setAttribute('content', c);
    }""",
)
private external fun setPageColor(argb: Int)

/** Веб-версия: ждём Rust-ядро (core.wasm), затем тот же интерфейс, что на iPhone. */
@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    coreReady().then {
        // #app — область без вирізу й полоски «Додому» (index.html, env(safe-area-inset-*)).
        val root = document.getElementById("app") ?: document.body!!
        ComposeViewport(root) {
            App(onSurfaceColor = { setPageColor(it.toArgb()) })
        }
        // Заставку прибираємо, коли перший кадр уже намальовано — без білого спалаху.
        kotlinx.browser.window.requestAnimationFrame { document.getElementById("loading")?.remove() }
        null
    }
}
