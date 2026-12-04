package ua.chudo.scanner

import android.view.Window
import android.view.WindowManager

/**
 * Заборона знімків і запису екрана (FLAG_SECURE): на скріншоті й у записі — чорний кадр,
 * у списку недавніх застосунків вміст не видно. Діалоги й нижні панелі Compose успадковують прапорець
 * від вікна (SecureFlagPolicy.Inherit), тож захищено все.
 * Рішення власника (01.12): знімки екрана заборонені всім; з 04.12 — крім адміна мережі (знімки для інструкцій).
 */
object ScreenProtection {
    const val ENABLED = true

    /** Прапорці вікна: FLAG_SECURE, коли захист увімкнено. */
    fun flags(enabled: Boolean = ENABLED): Int = if (enabled) WindowManager.LayoutParams.FLAG_SECURE else 0

    /** Тимчасово (04.12, знімки для інструкції співробітникам): акаунт власника — без заборони. */
    val ALLOWED_UIDS = setOf("gkH6yXUDs3h873P4KQKPVfJIDPe2")

    /** Чи забороняти знімки цьому співробітнику: усім, крім адміна мережі й [ALLOWED_UIDS]. */
    fun enabledFor(e: ua.chudo.scanner.data.Employee?): Boolean = ENABLED && e?.superAdmin != true && e?.uid !in ALLOWED_UIDS

    fun apply(window: Window, enabled: Boolean = ENABLED) {
        if (enabled) window.setFlags(flags(true), WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
}
