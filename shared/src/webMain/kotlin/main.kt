import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.window.ComposeViewport
import kotlinx.browser.document
import ua.chudo.shared.ui.App
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.font.FontFamily
import ua.chudo.shared.res.Res

/** Коли Rust-ядро (core.wasm) готове — [then]. Колбек замість Promise: однаково в Kotlin/JS і Kotlin/Wasm. */
@JsName("cw_onCoreReady")
private external fun onCoreReady(then: () -> Unit)

/** Колір сторінки під застосунком (смуги вирізу й полоски «Додому» iPhone) і рядка стану. */
@JsName("cw_setPageColor")
private external fun setPageColor(argb: Int)

/** Резервні шрифти (composeResources/font): літери, яких немає в IBM Plex, — Noto. */
internal val FALLBACK_FONTS = listOf("noto_sans_fallback", "noto_symbols_fallback", "noto_math_fallback")

/** Веб-версия: ждём Rust-ядро (core.wasm), затем тот же интерфейс, что на iPhone. */
@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    onCoreReady {
        // #app — область без вирізу й полоски «Додому» (index.html, env(safe-area-inset-*)).
        val root = document.getElementById("app") ?: document.body!!
        ComposeViewport(root) {
            // Шрифт застосунку (IBM Plex) — лише латиниця й кирилиця; браузер своїх шрифтів не підставляє,
            // і решта символів (Ł, Š, ₴, →, ≈, ✓, ● …) у назвах товарів була квадратиками. Попередньо завантажені
            // шрифти Compose у вебі бере, коли символу немає в основному (на Android і iOS це робить система).
            // Font(Res.font.…) у вебі спершу віддає заглушку й довантажує файл пізніше — preload зареєстрував би
            // порожнє місце. Тому читаємо байти й реєструємо вже справжні шрифти.
            val resolver = LocalFontFamilyResolver.current
            LaunchedEffect(resolver) {
                for (name in FALLBACK_FONTS) runCatching {
                    val bytes = Res.readBytes("font/$name.ttf")
                    resolver.preload(FontFamily(androidx.compose.ui.text.platform.Font(name, bytes)))
                }
            }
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
