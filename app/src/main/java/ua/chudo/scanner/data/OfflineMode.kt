package ua.chudo.scanner.data

import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/** Дія потребує інтернету, а продавець увімкнув «Офлайн-режим» у Профілі. */
class OfflineModeException : IOException("Офлайн-режим: ця дія потребує інтернету.")

/**
 * «Офлайн-режим» (Профіль): застосунок не ходить у мережу — пошук, скан і залишки беруться
 * зі збереженої копії залишків магазину. Значення дзеркалить [AppPrefs.offlineMode] для HTTP-клієнтів.
 */
object OfflineMode {
    @Volatile var on: Boolean = false

    /** Для OkHttp (сайт, оновлення, Supabase): в офлайн-режимі запит не відправляється. */
    val interceptor = Interceptor { chain -> check(chain) }

    private fun check(chain: Interceptor.Chain): Response {
        if (on) throw OfflineModeException()
        return chain.proceed(chain.request())
    }
}
