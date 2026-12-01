package ua.chudo.scanner

import android.view.Window
import android.view.WindowManager

/**
 * Заборона знімків і запису екрана (FLAG_SECURE): на скріншоті й у записі — чорний кадр,
 * у списку недавніх застосунків вміст не видно. Діалоги й нижні панелі Compose успадковують прапорець
 * від вікна (SecureFlagPolicy.Inherit), тож захищено все.
 * Рішення власника (01.12): поки що знімки екрана заборонені всім.
 */
object ScreenProtection {
    const val ENABLED = true

    /** Прапорці вікна: FLAG_SECURE, коли захист увімкнено. */
    fun flags(enabled: Boolean = ENABLED): Int = if (enabled) WindowManager.LayoutParams.FLAG_SECURE else 0

    fun apply(window: Window, enabled: Boolean = ENABLED) {
        if (enabled) window.setFlags(flags(true), WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
}
