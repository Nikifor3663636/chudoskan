package ua.chudo.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.chudo.shared.data.browserLabel

/** Пристрій у журналі входів з iPhone / вебу: коротко й зрозуміло адміну. */
class AppLoginTest {
    @Test fun iphoneSafari() = assertEquals(
        "iPhone · iOS 18.1 · Safari 18",
        browserLabel("Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.1 Mobile/15E148 Safari/604.1"),
    )

    @Test fun iphoneChrome() = assertEquals(
        "iPhone · iOS 17.5 · Chrome 131",
        browserLabel("Mozilla/5.0 (iPhone; CPU iPhone OS 17_5 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) CriOS/131.0.6778.73 Mobile/15E148 Safari/604.1"),
    )

    @Test fun homeScreenAppWithoutVersion() = assertEquals(
        "iPhone · iOS 18.1 · Safari",
        browserLabel("Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Mobile/15E148"),
    )

    @Test fun androidAndDesktop() {
        assertEquals("Android 14 · Chrome 131", browserLabel("Mozilla/5.0 (Linux; Android 14; SM-A546B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"))
        assertEquals("Windows · Edge 131", browserLabel("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 Edg/131.0.0.0"))
        assertEquals("Браузер", browserLabel(""))
    }

    @Test fun neverLongerThanTheColumn() = assertTrue(browserLabel("iPhone OS 1_1 " + "x".repeat(500)).length <= 80)
}

/** Модель iPhone за розміром екрана: Safari її не називає. */
class IphoneModelTest {
    private val safari = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.1 Mobile/15E148 Safari/604.1"

    @Test fun modelByScreen() {
        assertEquals("≈ iPhone 14 Pro / 15 / 15 Pro / 16", ua.chudo.shared.data.iphoneModel(ua.chudo.shared.data.Screen(393, 852, 3.0)))
        assertEquals("≈ iPhone 14 Pro / 15 / 15 Pro / 16", ua.chudo.shared.data.iphoneModel(ua.chudo.shared.data.Screen(852, 393, 3.0)))
        assertEquals("≈ iPhone XR / 11", ua.chudo.shared.data.iphoneModel(ua.chudo.shared.data.Screen(414, 896, 2.0)))
        assertEquals("≈ iPhone XS Max / 11 Pro Max", ua.chudo.shared.data.iphoneModel(ua.chudo.shared.data.Screen(414, 896, 3.0)))
        assertEquals(null, ua.chudo.shared.data.iphoneModel(ua.chudo.shared.data.Screen(1000, 700, 1.0)))
    }

    @Test fun labelWithModel() {
        assertEquals(
            "≈ iPhone 12 / 13 / 14 · iOS 18.1 · Safari 18",
            browserLabel(safari, ua.chudo.shared.data.Screen(390, 844, 3.0)),
        )
        assertEquals("iPhone · iOS 18.1 · Safari 18", browserLabel(safari, ua.chudo.shared.data.Screen(500, 500, 1.0)))
    }
}

class IphoneLabelLengthTest {
    @Test fun longestModelFits() {
        val agent = "Mozilla/5.0 (iPhone; CPU iPhone OS 18_1 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.1 Mobile/15E148 Safari/604.1"
        val label = browserLabel(agent, ua.chudo.shared.data.Screen(430, 932, 3.0))
        assertTrue(label, label.endsWith("Safari 18") && label.length <= 80)
    }
}
