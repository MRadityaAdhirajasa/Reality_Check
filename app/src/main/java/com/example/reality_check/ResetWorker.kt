package com.example.reality_check

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * Auto-reset harian (fase 3): tiap tengah malam reset status "selesai" semua tugas rutin
 * dan bersihkan penanda "sudah dinotifikasi" screentime.
 * Hitungan menit screentime sendiri tidak perlu direset — selalu di-query "sejak 00:00 hari ini".
 */
class ResetWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        AppDb.get(applicationContext).routineDao().resetAllCompleted()
        val prefs = applicationContext.getSharedPreferences("reality_check", Context.MODE_PRIVATE)
        prefs.edit().apply {
            prefs.all.keys.filter { it.startsWith("notified_") }.forEach { remove(it) }
        }.apply()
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
