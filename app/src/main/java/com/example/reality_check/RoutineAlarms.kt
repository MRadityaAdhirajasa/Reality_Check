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
import android.net.Uri
import android.os.Build
import androidx.core.content.getSystemService
import java.util.Calendar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Penjadwalan alarm exact untuk RoutineTask (fase 2). */
object RoutineAlarms {

    private const val CHANNEL_ROUTINE_BASE = "routine_reminder"
    private const val PREFS = "reality_check"
    private const val KEY_SOUND_URI = "routine_sound_uri"
    private const val KEY_CHANNEL_VERSION = "routine_channel_version"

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

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Channel id aktif = base + versi. Versi naik tiap ganti suara supaya setelan lama tak "resurrect". */
    fun activeChannelId(context: Context): String =
        CHANNEL_ROUTINE_BASE + "_v" + prefs(context).getInt(KEY_CHANNEL_VERSION, 0)

    /** URI nada tersimpan; null = default alarm sistem. */
    fun currentSoundUri(context: Context): Uri {
        val saved = prefs(context).getString(KEY_SOUND_URI, null)
        return if (saved != null) Uri.parse(saved)
        else RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            activeChannelId(context), "Pengingat Rutinitas", NotificationManager.IMPORTANCE_HIGH
        ).apply {
            // Nada alarm (bisa dikustom user) + getar, sengaja beda dari channel screentime (spek fase 2)
            setSound(
                currentSoundUri(context),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                    .build()
            )
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 400, 200, 400)
        }
        context.getSystemService<NotificationManager>()!!.createNotificationChannel(channel)
    }

    /** Ganti nada alarm rutinitas. Bump versi channel karena suara channel immutable setelah dibuat. */
    fun setSound(context: Context, uri: Uri?) {
        val p = prefs(context)
        val oldId = activeChannelId(context)
        p.edit()
            .putString(KEY_SOUND_URI, uri?.toString())
            .putInt(KEY_CHANNEL_VERSION, p.getInt(KEY_CHANNEL_VERSION, 0) + 1)
            .apply()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService<NotificationManager>()!!.deleteNotificationChannel(oldId)
        }
        ensureChannel(context)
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
        val openApp = PendingIntent.getActivity(
            context,
            CONTENT_REQUEST_BASE + task.id, // request code terpisah dari action broadcast
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = Notification.Builder(context).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) setChannelId(RoutineAlarms.activeChannelId(context))
            setSmallIcon(android.R.drawable.ic_popup_reminder)
            setContentTitle("Saatnya: ${task.title}")
            setContentText(task.customMessage ?: task.subtitle ?: "Jadwal ${task.time}")
            setContentIntent(openApp) // tap body → buka Reality Check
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
        private const val CONTENT_REQUEST_BASE = 200_000
    }
}
