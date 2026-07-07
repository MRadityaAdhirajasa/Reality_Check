package com.example.reality_check

import android.app.usage.UsageStatsManager
import android.content.Context
import java.util.Calendar

/** Total menit foreground package hari ini (sejak 00:00). */
fun usageMinutesToday(context: Context, packageName: String): Long {
    val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
    val startOfDay = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    // ponytail: bucket harian bisa meleset beberapa menit; upgrade ke queryEvents kalau selisihnya mengganggu
    return usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, startOfDay, System.currentTimeMillis())
        .filter { it.packageName == packageName }
        .sumOf { it.totalTimeInForeground } / 60_000
}

/** Kunci tanggal hari ini untuk penanda "sudah dinotifikasi" per app. */
fun todayKey(): String = Calendar.getInstance().let { "${it.get(Calendar.YEAR)}-${it.get(Calendar.DAY_OF_YEAR)}" }
