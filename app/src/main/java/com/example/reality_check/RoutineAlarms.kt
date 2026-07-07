package com.example.reality_check

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.content.getSystemService
import java.util.Calendar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Penjadwalan alarm exact untuk RoutineTask (fase 2). */
object RoutineAlarms {

    const val CHANNEL_ROUTINE = "routine_reminder"

    fun canScheduleExact(context: Context): Boolean {
        val am = context.getSystemService<AlarmManager>()!!
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
    }

    fun schedule(context: Context, task: RoutineTask) {
        val am = context.getSystemService<AlarmManager>()!!
        val pi = alarmIntent(context, task.id)
        val at = nextTrigger(task.dayType, task.time)
        if (canScheduleExact(context)) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } else {
            // ponytail: fallback inexact kalau user menolak izin exact alarm; cukup untuk pengingat
            am.set(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun cancel(context: Context, taskId: Int) {
        context.getSystemService<AlarmManager>()!!.cancel(alarmIntent(context, taskId))
    }

    /** Snooze fase 4: bunyikan ulang +5 menit kalau task belum "Selesai", maksimal [MAX_SNOOZE]x. */
    fun scheduleSnooze(context: Context, taskId: Int, snoozeCount: Int) {
        val am = context.getSystemService<AlarmManager>()!!
        val pi = PendingIntent.getBroadcast(
            context,
            SNOOZE_REQUEST_BASE + taskId, // request code beda dari alarm harian agar tidak saling timpa
            Intent(context, AlarmReceiver::class.java)
                .setAction(AlarmReceiver.ACTION_FIRE)
                .putExtra(AlarmReceiver.EXTRA_TASK_ID, taskId)
                .putExtra(AlarmReceiver.EXTRA_SNOOZE_COUNT, snoozeCount),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val at = System.currentTimeMillis() + SNOOZE_INTERVAL_MS
        if (canScheduleExact(context)) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        } else {
            am.set(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    const val MAX_SNOOZE = 3
    private const val SNOOZE_INTERVAL_MS = 5 * 60_000L
    private const val SNOOZE_REQUEST_BASE = 50_000

    private fun alarmIntent(context: Context, taskId: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            taskId,
            Intent(context, AlarmReceiver::class.java)
                .setAction(AlarmReceiver.ACTION_FIRE)
                .putExtra(AlarmReceiver.EXTRA_TASK_ID, taskId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    /** Epoch millis kejadian berikutnya: hari terdekat yang cocok dayType dan jamnya masih di depan. */
    fun nextTrigger(dayType: DayType, time: String): Long {
        val (hour, minute) = time.split(":").map { it.toInt() }
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        repeat(8) {
            val dow = cal.get(Calendar.DAY_OF_WEEK)
            val isWeekend = dow == Calendar.SATURDAY || dow == Calendar.SUNDAY
            val matches = (dayType == DayType.WEEKEND) == isWeekend
            if (matches && cal.timeInMillis > System.currentTimeMillis()) return cal.timeInMillis
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis // tak tercapai; 8 hari selalu memuat weekday & weekend
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ROUTINE, "Pengingat Rutinitas", NotificationManager.IMPORTANCE_HIGH
        ).apply {
            // Nada alarm + getar, sengaja beda dari channel screentime (spek fase 2)
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                    .build()
            )
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 400, 200, 400)
        }
        context.getSystemService<NotificationManager>()!!.createNotificationChannel(channel)
    }
}

class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val taskId = intent.getIntExtra(EXTRA_TASK_ID, -1)
        if (taskId == -1) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = AppDb.get(context).routineDao()
                val task = dao.byId(taskId) ?: return@launch
                when (intent.action) {
                    ACTION_FIRE -> {
                        val snoozeCount = intent.getIntExtra(EXTRA_SNOOZE_COUNT, 0)
                        if (snoozeCount == 0) {
                            // Alarm harian: hari baru, reset status selesai + jadwalkan kejadian berikutnya
                            dao.update(task.copy(isCompleted = false))
                            RoutineAlarms.schedule(context, task)
                        } else if (task.isCompleted) {
                            return@launch // sudah selesai, snooze berhenti sendiri
                        }
                        RoutineAlarms.ensureChannel(context)
                        notify(context, task, showSnoozeHint = snoozeCount < RoutineAlarms.MAX_SNOOZE)
                        if (snoozeCount < RoutineAlarms.MAX_SNOOZE) {
                            RoutineAlarms.scheduleSnooze(context, task.id, snoozeCount + 1)
                        }
                    }
                    ACTION_DONE -> {
                        dao.update(task.copy(isCompleted = true))
                        context.getSystemService<NotificationManager>()!!.cancel(NOTIF_BASE_ID + taskId)
                    }
                    ACTION_SNOOZE_DISMISS -> {
                        // Tombol "Tunda 5 Menit": tutup notif; bunyi ulang sudah terjadwal otomatis
                        context.getSystemService<NotificationManager>()!!.cancel(NOTIF_BASE_ID + taskId)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    private fun notify(context: Context, task: RoutineTask, showSnoozeHint: Boolean) {
        fun actionIntent(action: String) = PendingIntent.getBroadcast(
            context,
            NOTIF_BASE_ID + task.id,
            Intent(context, AlarmReceiver::class.java)
                .setAction(action)
                .putExtra(EXTRA_TASK_ID, task.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = Notification.Builder(context).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) setChannelId(RoutineAlarms.CHANNEL_ROUTINE)
            setSmallIcon(android.R.drawable.ic_popup_reminder)
            setContentTitle("Saatnya: ${task.title}")
            setContentText(task.customMessage ?: task.subtitle ?: "Jadwal ${task.time}")
            setAutoCancel(true)
            addAction(Notification.Action.Builder(null, "Selesai", actionIntent(ACTION_DONE)).build())
            if (showSnoozeHint) {
                addAction(
                    Notification.Action.Builder(null, "Tunda 5 Menit", actionIntent(ACTION_SNOOZE_DISMISS)).build()
                )
            }
        }.build()
        context.getSystemService<NotificationManager>()!!.notify(NOTIF_BASE_ID + task.id, notif)
    }

    companion object {
        const val ACTION_FIRE = "com.example.reality_check.ROUTINE_FIRE"
        const val ACTION_DONE = "com.example.reality_check.ROUTINE_DONE"
        const val ACTION_SNOOZE_DISMISS = "com.example.reality_check.ROUTINE_SNOOZE"
        const val EXTRA_TASK_ID = "task_id"
        const val EXTRA_SNOOZE_COUNT = "snooze_count"
        // Offset supaya tidak tabrakan dengan notif TrackingService (id 1 & 2)
        const val NOTIF_BASE_ID = 100
    }
}
