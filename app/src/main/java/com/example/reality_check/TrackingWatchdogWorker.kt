package com.example.reality_check

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Watchdog: OEM (Xiaomi/Oppo/dll) bisa membunuh TrackingService diam-diam demi baterai.
 * Tiap 15 menit (interval minimum WorkManager) nyalakan ulang service kalau syaratnya
 * terpenuhi — idempoten kalau service masih hidup.
 */
class TrackingWatchdogWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        // ponytail: bisa gagal kalau OS larang FGS dari background; percobaan berikutnya
        // 15 menit lagi, dan MainActivity/BootReceiver tetap jadi jalur pemulihan lain
        runCatching { TrackingService.startIfNeeded(applicationContext) }
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<TrackingWatchdogWorker>(15, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "tracking_watchdog", ExistingPeriodicWorkPolicy.KEEP, request
            )
        }
    }
}
