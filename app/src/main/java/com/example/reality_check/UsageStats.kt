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
 * Total menit foreground package hari ini, dihitung dari event sejak 00:00 — bucket harian
 * queryUsageStats tidak selalu terpotong tepat tengah malam (angka kemarin bisa bocor),
 * sedangkan event punya timestamp eksak.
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
    val tally = ForegroundTally(packageName, startOfDay)
    val events = usm.queryEvents(startOfDay, now)
    val event = UsageEvents.Event()
    while (events.hasNextEvent()) {
        events.getNextEvent(event)
        tally.onEvent(event.timeStamp, event.packageName, event.className, event.eventType)
    }
    return tally.totalMs(now) / 60_000
}

// MOVE_TO_FOREGROUND/BACKGROUND deprecated tapi nilainya identik dengan
// ACTIVITY_RESUMED/PAUSED (API 29) — satu jalur untuk minSdk 24 sampai terbaru
@Suppress("DEPRECATION")
private const val RESUMED = UsageEvents.Event.MOVE_TO_FOREGROUND
@Suppress("DEPRECATION")
private const val PAUSED = UsageEvents.Event.MOVE_TO_BACKGROUND
private const val SCREEN_OFF = UsageEvents.Event.SCREEN_NON_INTERACTIVE // tak pernah muncul di bawah API 28
private const val DEVICE_OFF = UsageEvents.Event.DEVICE_SHUTDOWN // tak pernah muncul di bawah API 29

/**
 * Menjumlahkan waktu foreground satu package dari event berurutan (terpisah dari UsageEvents
 * supaya bisa dites di JVM).
 *
 * Event pause bisa hilang saat app crash, di-force-stop, atau dimatikan OS, jadi resume tanpa
 * pause tidak boleh dianggap terbuka terus. Sesi juga ditutup saat app lain resume, layar mati,
 * atau HP dimatikan. Kalau activity ternyata masih hidup (split-screen), pause-nya datang
 * belakangan dan selisihnya ditambahkan, jadi hitungan split-screen baru lengkap setelah app
 * ditutup.
 *
 * ACTIVITY_STOPPED sengaja tidak dipakai: stop instance lama bisa datang setelah instance baru
 * dari class yang sama resume, dan instanceId tidak tersedia di API publik.
 */
internal class ForegroundTally(private val packageName: String, startOfDay: Long) {
    private val openClasses = HashSet<String?>()
    private var sessionStart = 0L
    private var closedAt = startOfDay // pause tanpa resume = sudah terbuka sebelum 00:00
    private var totalMs = 0L

    fun onEvent(time: Long, pkg: String?, className: String?, type: Int) {
        val mine = pkg == packageName
        when {
            type == RESUMED && mine -> {
                if (openClasses.isEmpty()) sessionStart = time
                openClasses += className
            }
            type == PAUSED && mine -> {
                if (openClasses.remove(className)) {
                    if (openClasses.isEmpty()) close(time)
                } else if (openClasses.isEmpty()) {
                    totalMs += time - closedAt // pause terlambat: activity hidup sejak closedAt
                    closedAt = time
                }
            }
            (type == RESUMED || type == SCREEN_OFF || type == DEVICE_OFF) && openClasses.isNotEmpty() -> {
                close(time)
                openClasses.clear()
            }
        }
    }

    fun totalMs(now: Long): Long =
        totalMs + if (openClasses.isEmpty()) 0 else now - sessionStart

    private fun close(time: Long) {
        totalMs += time - sessionStart
        closedAt = time
    }
}

/** Kunci tanggal hari ini untuk penanda "sudah dinotifikasi" per app. */
fun todayKey(): String = Calendar.getInstance().let { "${it.get(Calendar.YEAR)}-${it.get(Calendar.DAY_OF_YEAR)}" }
