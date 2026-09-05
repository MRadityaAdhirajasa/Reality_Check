package com.example.reality_check

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import java.util.Calendar

/** Cek izin usage access (special permission, hanya bisa di-grant lewat Settings). */
fun hasUsageAccess(context: Context): Boolean {
    val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
    val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName
        )
    } else {
        @Suppress("DEPRECATION")
        appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName
        )
    }
    return mode == AppOpsManager.MODE_ALLOWED
}

/**
 * Total menit foreground package hari ini, dihitung dari event resume/pause sejak 00:00 —
 * bucket harian queryUsageStats tidak selalu terpotong tepat tengah malam (angka kemarin
 * bisa bocor), sedangkan event punya timestamp eksak.
 */
fun usageMinutesToday(context: Context, packageName: String): Long {
    val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
    val startOfDay = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val now = System.currentTimeMillis()
    // MOVE_TO_FOREGROUND/BACKGROUND deprecated tapi nilainya identik dengan
    // ACTIVITY_RESUMED/PAUSED (API 29) — satu jalur untuk minSdk 24 sampai terbaru
    @Suppress("DEPRECATION")
    val resumed = UsageEvents.Event.MOVE_TO_FOREGROUND
    @Suppress("DEPRECATION")
    val paused = UsageEvents.Event.MOVE_TO_BACKGROUND

    val events = usm.queryEvents(startOfDay, now)
    val event = UsageEvents.Event()
    var totalMs = 0L
    var sessionStart = -1L
    var openSinceMidnight = true // pause pertama tanpa resume = app sudah terbuka sejak sebelum 00:00
    while (events.hasNextEvent()) {
        events.getNextEvent(event)
        if (event.packageName != packageName) continue
        when (event.eventType) {
            resumed -> {
                if (sessionStart < 0) sessionStart = event.timeStamp
                openSinceMidnight = false
            }
            paused -> {
                if (sessionStart >= 0) {
                    totalMs += event.timeStamp - sessionStart
                    sessionStart = -1
                } else if (openSinceMidnight) {
                    totalMs += event.timeStamp - startOfDay
                    openSinceMidnight = false
                }
            }
        }
    }
    if (sessionStart >= 0) totalMs += now - sessionStart // masih terbuka saat ini
    return totalMs / 60_000
}

/** Kunci tanggal hari ini untuk penanda "sudah dinotifikasi" per app. */
fun todayKey(): String = Calendar.getInstance().let { "${it.get(Calendar.YEAR)}-${it.get(Calendar.DAY_OF_YEAR)}" }
