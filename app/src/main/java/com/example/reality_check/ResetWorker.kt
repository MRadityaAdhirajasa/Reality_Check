package com.example.reality_check

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.Calendar
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val KEY_LAST_RESET_DAY = "last_reset_day"
private val resetLock = Mutex()

/**
 * Reset status "selesai" semua tugas rutin dan penanda "sudah dinotifikasi" screentime, maksimal
 * sekali per hari. Hitungan menit screentime tidak perlu direset — selalu di-query sejak 00:00.
 *
 * Worker tengah malam bisa telat atau tidak jalan, jadi semua yang membaca atau mengubah status
 * selesai memanggil ini dulu. Hasilnya centang kemarin tak pernah membisukan alarm hari ini, dan
 * worker yang telat tak menghapus centang hari ini.
 */
suspend fun ensureDailyReset(context: Context) = resetLock.withLock {
    val prefs = context.getSharedPreferences("reality_check", Context.MODE_PRIVATE)
    val today = todayKey()
    if (prefs.getString(KEY_LAST_RESET_DAY, null) == today) return@withLock
    AppDb.get(context).routineDao().resetAllCompleted()
    prefs.edit().apply {
        prefs.all.keys.filter { it.startsWith("notified_") }.forEach { remove(it) }
        putString(KEY_LAST_RESET_DAY, today)
    }.apply()
}

/** Auto-reset harian (fase 3), jalur tengah malam untuk [ensureDailyReset]. */
class ResetWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        ensureDailyReset(applicationContext)
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val nextMidnight = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val request = PeriodicWorkRequestBuilder<ResetWorker>(1, TimeUnit.DAYS)
                .setInitialDelay(nextMidnight - System.currentTimeMillis(), TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "daily_reset", ExistingPeriodicWorkPolicy.KEEP, request
            )
        }
    }
}
