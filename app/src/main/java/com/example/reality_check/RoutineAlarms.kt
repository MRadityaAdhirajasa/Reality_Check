package com.example.reality_check

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.content.getSystemService
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Penjadwalan alarm exact untuk RoutineTask (fase 2). */
object RoutineAlarms {

    // Base "alarm": channel silent, bunyi+getar milik AlarmRinger (base lama bersuara, immutable)
    private const val CHANNEL_ROUTINE_BASE = "routine_alarm"
    private const val OLD_CHANNEL_BASE = "routine_reminder"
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

    // ponytail: jam rekap hardcoded; jadikan setelan user kalau nanti diminta
    val RECAP_TIMES = listOf("12:00", "15:00", "21:00")
    private const val RECAP_REQUEST_BASE = 400_000

    /** Jadwalkan ketiga alarm rekap harian. Idempoten — aman dipanggil berulang. */
    fun scheduleRecaps(context: Context) {
        RECAP_TIMES.indices.forEach { scheduleRecap(context, it) }
    }

    /** Satu alarm rekap: hari ini kalau jamnya belum lewat, else besok. */
    fun scheduleRecap(context: Context, index: Int) {
        val (hour, minute) = RECAP_TIMES[index].split(":").map { it.toInt() }
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            RECAP_REQUEST_BASE + index,
            Intent(context, AlarmReceiver::class.java)
                .setAction(AlarmReceiver.ACTION_RECAP)
                .putExtra(AlarmReceiver.EXTRA_RECAP_INDEX, index),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val am = context.getSystemService<AlarmManager>()!!
        if (canScheduleExact(context)) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
        } else {
            am.set(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
        }
    }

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
        val nm = context.getSystemService<NotificationManager>()!!
        // Bersihkan channel base lama (bersuara) dari install sebelum mode alarm
        nm.deleteNotificationChannel(
            OLD_CHANNEL_BASE + "_v" + prefs(context).getInt(KEY_CHANNEL_VERSION, 0)
        )
        val channel = NotificationChannel(
            activeChannelId(context), "Pengingat Rutinitas", NotificationManager.IMPORTANCE_HIGH
        ).apply {
            // Silent: nada custom user diputar AlarmRinger, bukan channel (hindari dobel bunyi)
            setSound(null, null)
            enableVibration(false)
        }
        nm.createNotificationChannel(channel)
    }

    /** Ganti nada alarm rutinitas. Channel silent, jadi cukup simpan URI — AlarmRinger membacanya saat bunyi. */
    fun setSound(context: Context, uri: Uri?) {
        prefs(context).edit().putString(KEY_SOUND_URI, uri?.toString()).apply()
    }
}

class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (intent.action == ACTION_STOP_RINGER) {
                    AlarmRinger.stop() // swipe notif mana pun = bunyi berhenti
                    return@launch
                }
                val dao = AppDb.get(context).routineDao()
                if (intent.action == ACTION_RECAP) {
                    handleRecap(context, dao, intent.getIntExtra(EXTRA_RECAP_INDEX, 0))
                    return@launch
                }
                val taskId = intent.getIntExtra(EXTRA_TASK_ID, -1)
                if (taskId == -1) return@launch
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
                        AlarmRinger.stop()
                        dao.update(task.copy(isCompleted = true))
                        context.getSystemService<NotificationManager>()!!.cancel(NOTIF_BASE_ID + taskId)
                    }
                    ACTION_SNOOZE_DISMISS -> {
                        // Tombol "Tunda 5 Menit": tutup notif; bunyi ulang sudah terjadwal otomatis
                        AlarmRinger.stop()
                        context.getSystemService<NotificationManager>()!!.cancel(NOTIF_BASE_ID + taskId)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    private fun stopRingerOnDismiss(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context, STOP_RINGER_REQUEST,
            Intent(context, AlarmReceiver::class.java).setAction(ACTION_STOP_RINGER),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    /** Rekap checkpoint: tagih task hari ini yang sudah lewat jamnya tapi belum selesai. */
    private suspend fun handleRecap(context: Context, dao: RoutineDao, index: Int) {
        val dow = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
        val todayType =
            if (dow == Calendar.SATURDAY || dow == Calendar.SUNDAY) DayType.WEEKEND
            else DayType.WEEKDAY
        val nowHm = SimpleDateFormat("HH:mm", Locale.US).format(Date())
        val overdue = dao.tasksFor(todayType).first()
            .filter { !it.isCompleted && it.time <= nowHm }
        if (overdue.isNotEmpty()) notifyRecap(context, overdue)
        RoutineAlarms.scheduleRecap(context, index) // checkpoint yang sama besok
    }

    private fun notifyRecap(context: Context, tasks: List<RoutineTask>) {
        val title = "${tasks.size} tugas belum selesai"
        val body = tasks.joinToString(", ") { "${it.time} ${it.title}" }
        val openApp = PendingIntent.getActivity(
            context, NOTIF_RECAP_ID, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val fullScreen = PendingIntent.getActivity(
            context, RECAP_FSI_REQUEST,
            Intent(context, AlarmActivity::class.java)
                .setData(android.net.Uri.parse("realitycheck://recap"))
                .putExtra(AlarmActivity.EXTRA_TYPE, AlarmActivity.TYPE_RECAP)
                .putExtra(AlarmActivity.EXTRA_TITLE, title)
                .putExtra(AlarmActivity.EXTRA_MESSAGE, body)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = Notification.Builder(context).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) setChannelId(RoutineAlarms.activeChannelId(context))
            setSmallIcon(android.R.drawable.ic_popup_reminder)
            setContentTitle(title)
            setContentText(body)
            setContentIntent(openApp)
            setAutoCancel(true)
            setDeleteIntent(stopRingerOnDismiss(context))
            if (TrackingService.canUseFullScreenIntent(context)) {
                setFullScreenIntent(fullScreen, true)
            }
        }.build()
        context.getSystemService<NotificationManager>()!!.notify(NOTIF_RECAP_ID, notif)
        AlarmRinger.start(context, RoutineAlarms.currentSoundUri(context))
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
        val title = "Saatnya: ${task.title}"
        val body = task.customMessage ?: task.subtitle ?: "Jadwal ${task.time}"
        // Mode alarm: layar penuh saat layar mati/terkunci, heads-up saat HP sedang dipakai
        val fullScreen = PendingIntent.getActivity(
            context,
            FSI_REQUEST_BASE + task.id,
            Intent(context, AlarmActivity::class.java)
                .setData(android.net.Uri.parse("realitycheck://task/${task.id}"))
                .putExtra(AlarmActivity.EXTRA_TYPE, AlarmActivity.TYPE_ROUTINE)
                .putExtra(AlarmActivity.EXTRA_TITLE, title)
                .putExtra(AlarmActivity.EXTRA_MESSAGE, body)
                .putExtra(AlarmActivity.EXTRA_TASK_ID, task.id)
                .putExtra(AlarmActivity.EXTRA_SHOW_SNOOZE, showSnoozeHint)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = Notification.Builder(context).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) setChannelId(RoutineAlarms.activeChannelId(context))
            setSmallIcon(android.R.drawable.ic_popup_reminder)
            setContentTitle(title)
            setContentText(body)
            setContentIntent(openApp) // tap body → buka Reality Check
            setAutoCancel(true)
            setDeleteIntent(stopRingerOnDismiss(context))
            if (TrackingService.canUseFullScreenIntent(context)) {
                setFullScreenIntent(fullScreen, true)
            }
            addAction(Notification.Action.Builder(null, "Selesai", actionIntent(ACTION_DONE)).build())
            if (showSnoozeHint) {
                addAction(
                    Notification.Action.Builder(null, "Tunda 5 Menit", actionIntent(ACTION_SNOOZE_DISMISS)).build()
                )
            }
        }.build()
        context.getSystemService<NotificationManager>()!!.notify(NOTIF_BASE_ID + task.id, notif)
        AlarmRinger.start(context, RoutineAlarms.currentSoundUri(context))
    }

    companion object {
        const val ACTION_FIRE = "com.example.reality_check.ROUTINE_FIRE"
        const val ACTION_DONE = "com.example.reality_check.ROUTINE_DONE"
        const val ACTION_SNOOZE_DISMISS = "com.example.reality_check.ROUTINE_SNOOZE"
        const val ACTION_RECAP = "com.example.reality_check.ROUTINE_RECAP"
        const val ACTION_STOP_RINGER = "com.example.reality_check.STOP_RINGER"
        const val EXTRA_TASK_ID = "task_id"
        const val EXTRA_SNOOZE_COUNT = "snooze_count"
        const val EXTRA_RECAP_INDEX = "recap_index"
        const val NOTIF_RECAP_ID = 99
        private const val RECAP_FSI_REQUEST = 500_000
        private const val STOP_RINGER_REQUEST = 600_000
        // Offset supaya tidak tabrakan dengan notif TrackingService (id 1 & 2)
        const val NOTIF_BASE_ID = 100
        private const val CONTENT_REQUEST_BASE = 200_000
        private const val FSI_REQUEST_BASE = 300_000
    }
}
