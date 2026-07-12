package com.example.reality_check

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Fase 1+3: foreground service polling UsageStatsManager tiap [CHECK_INTERVAL_MS]
 * untuk semua AppLimit di database; notif sekali per app per hari saat limit lewat.
 * Battery tuning fase 3: loop hanya jalan saat layar menyala.
 */
class TrackingService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs by lazy { getSharedPreferences("reality_check", Context.MODE_PRIVATE) }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            handler.removeCallbacks(checkRunnable)
            // ponytail battery tuning: pause total saat layar mati, resume saat nyala
            if (intent.action == Intent.ACTION_SCREEN_ON) handler.post(checkRunnable)
        }
    }

    private val checkRunnable = object : Runnable {
        override fun run() {
            scope.launch { checkAll() }
            handler.postDelayed(this, CHECK_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannels()
        registerReceiver(screenReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIF_ID_TRACKING, buildTrackingNotification("Memantau screentime…"))
        handler.removeCallbacks(checkRunnable)
        handler.post(checkRunnable)
        // ponytail: START_NOT_STICKY cukup; persistence lintas kill/reboot = fase 4
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        unregisterReceiver(screenReceiver)
        handler.removeCallbacks(checkRunnable)
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private suspend fun checkAll() {
        val limits = AppDb.get(this).limitDao().all()
        if (limits.isEmpty()) {
            stopSelf()
            return
        }
        var overCount = 0
        for (limit in limits) {
            val minutes = usageMinutesToday(this, limit.packageName)
            if (minutes >= limit.dailyLimitMinutes) {
                overCount++
                // Milestone 0 = baru lewat limit, lalu naik tiap REPEAT_OVER_LIMIT_MINUTES
                // pemakaian tambahan — notif ulang sekali per milestone per hari
                val milestone = (minutes - limit.dailyLimitMinutes) / REPEAT_OVER_LIMIT_MINUTES
                val marker = "${todayKey()}:$milestone"
                if (prefs.getString("notified_${limit.packageName}", null) != marker) {
                    prefs.edit().putString("notified_${limit.packageName}", marker).apply()
                    notifyLimitReached(limit, minutes, milestone)
                }
            }
        }
        val status = if (overCount > 0) {
            "${limits.size} aplikasi dipantau, $overCount lewat limit"
        } else {
            "${limits.size} aplikasi dipantau"
        }
        getSystemService(NotificationManager::class.java)
            .notify(NOTIF_ID_TRACKING, buildTrackingNotification(status))
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_TRACKING, "Status Tracking", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_LIMIT, "Limit Screentime", NotificationManager.IMPORTANCE_HIGH)
        )
    }

    private fun buildTrackingNotification(text: String): Notification {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) setChannelId(CHANNEL_TRACKING)
            setSmallIcon(android.R.drawable.ic_menu_recent_history)
            setContentTitle("Reality Check aktif")
            setContentText(text)
            setContentIntent(openApp)
            setOngoing(true)
        }.build()
    }

    private fun notifyLimitReached(limit: AppLimit, minutes: Long, milestone: Long) {
        // "Tutup Aplikasi" (spek frontend): Android tak bisa force-close app lain,
        // jadi tombol ini melempar user ke home screen — app target otomatis ke background
        val goHome = PendingIntent.getActivity(
            this, 1,
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE
        )
        val openApp = PendingIntent.getActivity(
            this, 2, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val notif = Notification.Builder(this).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) setChannelId(CHANNEL_LIMIT)
            setSmallIcon(android.R.drawable.ic_dialog_alert)
            setContentTitle(limit.customMessage ?: "Waktu Habis, Mas.")
            setContentText(
                if (milestone == 0L) {
                    "Mas sudah membuka ${limit.appName} selama $minutes menit hari ini."
                } else {
                    "Masih lanjut? Sudah $minutes menit — " +
                        "${minutes - limit.dailyLimitMinutes} menit di atas batas ${limit.dailyLimitMinutes} menit."
                }
            )
            setContentIntent(openApp) // tap body → buka Reality Check
            setAutoCancel(true)
            addAction(Notification.Action.Builder(null, "Tutup Aplikasi", goHome).build())
        }.build()
        getSystemService(NotificationManager::class.java)
            .notify(limit.packageName, NOTIF_ID_LIMIT, notif)
    }

    companion object {
        private const val CHECK_INTERVAL_MS = 3 * 60_000L // 3 menit, rentang 2-5 menit blueprint
        // ponytail: interval notif ulang hardcoded; jadikan setelan user kalau diminta
        private const val REPEAT_OVER_LIMIT_MINUTES = 30L
        private const val CHANNEL_TRACKING = "tracking_status"
        private const val CHANNEL_LIMIT = "screentime_limit"
        private const val NOTIF_ID_TRACKING = 1
        private const val NOTIF_ID_LIMIT = 2

        /** Jalankan service kalau izin usage access ada; dipanggil dari activity. */
        fun startIfPossible(context: Context) {
            val intent = Intent(context, TrackingService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
