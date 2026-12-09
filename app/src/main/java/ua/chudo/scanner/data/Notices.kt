package ua.chudo.scanner.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.JsonPrimitive
import ua.chudo.scanner.MainActivity
import ua.chudo.scanner.R
import ua.chudo.scanner.chudoApp
import java.util.concurrent.TimeUnit

/** Повідомлення від адміна мережі (`rpc/my_notices`). */
@Serializable
data class StaffNotice(val id: Long, val title: String, val body: String)

/** Що показати: лише новіші за [after], без повторів, за зростанням id. */
fun freshNotices(rows: List<StaffNotice>, after: Long): List<StaffNotice> =
    rows.filter { it.id > after }.distinctBy { it.id }.sortedBy { it.id }

/** Новий «останній показаний» id. */
fun lastNoticeId(rows: List<StaffNotice>, after: Long): Long = maxOf(after, rows.maxOfOrNull { it.id } ?: after)

/**
 * «Повідомлення співробітникам»: WorkManager раз на 15 хв (і при відкритті застосунку) питає сервер
 * про нові повідомлення й показує системне сповіщення. Показали — сервер позначає «доставлено».
 */
class NoticeWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!Backend.isSupabase) return Result.success()
        applicationContext.chudoApp.auth // вхід і сеанс пристрою відновлюються тут
        val uid = Account.uid ?: return Result.success()
        return try {
            Notices.check(applicationContext, uid)
            Result.success()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.success() // наступна перевірка — за розкладом
        }
    }
}

object Notices {
    private const val CHANNEL = "staff_notices"
    private const val PERIODIC = "staff_notices_periodic"
    private const val NOW = "staff_notices_now"

    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** При запуску застосунку: перевірка раз на 15 хв (мінімум WorkManager). */
    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<NoticeWorker>(15, TimeUnit.MINUTES).setConstraints(network).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** Після входу й при кожному відкритті — одразу. */
    fun checkNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<NoticeWorker>().setConstraints(network).build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, request)
    }

    internal suspend fun check(context: Context, uid: String) {
        val store = context.getSharedPreferences("staff_notices", Context.MODE_PRIVATE)
        val key = "last_$uid"
        val after = store.getLong(key, 0L)
        val rows = Supabase.client.postgrest.rpc("my_notices", buildJsonObject { put("p_after", after) }).decodeList<StaffNotice>()
        val fresh = freshNotices(rows, after)
        if (fresh.isEmpty()) return
        fresh.forEach { show(context, it) }
        store.edit { putLong(key, lastNoticeId(fresh, after)) }
        runCatching {
            Supabase.client.postgrest.rpc("mark_notices_delivered", buildJsonObject {
                putJsonArray("p_ids") { fresh.forEach { add(JsonPrimitive(it.id)) } }
            })
        }
    }

    private fun show(context: Context, notice: StaffNotice) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Повідомлення адміністрації", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Повідомлення від адміна мережі ЧудоСкан"
            },
        )
        val open = PendingIntent.getActivity(
            context, notice.id.toInt(),
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_redesign_bell)
            .setContentTitle(notice.title)
            .setContentText(notice.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(notice.body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(CHANNEL, notice.id.toInt(), notification)
        } catch (_: SecurityException) {
        }
    }
}
