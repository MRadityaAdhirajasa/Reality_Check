package com.example.reality_check

import android.app.NotificationManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Layar alarm penuh (mode "alarm sungguhan") — dipakai bersama oleh pengingat rutinitas
 * dan limit screentime. Dipicu lewat setFullScreenIntent; bunyi/getar dikelola AlarmRinger
 * (sudah menyala sebelum layar ini tampil). Layar bertahan sampai user menekan aksi/back.
 */
class AlarmActivity : ComponentActivity() {

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        enqueue(intent)
    }

    override fun onResume() {
        super.onResume()
        // Alarm bisa sudah ditangani lewat notifikasi selama layar ini di belakang
        val active = getSystemService(NotificationManager::class.java).activeNotifications
        alarms.removeAll { alarm ->
            active.none { it.id == notifId(alarm) && it.tag == alarm.getStringExtra(EXTRA_LIMIT_PACKAGE) }
        }
        if (alarms.isEmpty()) finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Tampil di atas lockscreen + nyalakan layar (persis perilaku alarm HP)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }

        enqueue(intent)
        setContent {
            val alarm = alarms.firstOrNull() ?: return@setContent
            val type = alarm.getStringExtra(EXTRA_TYPE) ?: TYPE_ROUTINE
            val title = alarm.getStringExtra(EXTRA_TITLE) ?: "Reality Check"
            val message = alarm.getStringExtra(EXTRA_MESSAGE) ?: ""
            val taskId = alarm.getIntExtra(EXTRA_TASK_ID, -1)
            val showSnooze = alarm.getBooleanExtra(EXTRA_SHOW_SNOOZE, false)

            MaterialTheme {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(BackgroundPrimary)
                        .padding(32.dp)
                ) {
                    Spacer(Modifier.height(80.dp))
                    Text(
                        when (type) {
                            TYPE_ROUTINE -> "PENGINGAT RUTINITAS"
                            TYPE_RECAP -> "TUGAS BELUM SELESAI"
                            else -> "LIMIT SCREENTIME"
                        },
                        color = if (type == TYPE_ROUTINE) TextMuted else AccentWarning,
                        fontSize = 12.sp, fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        title, color = TextPrimary, fontSize = 32.sp,
                        fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        message, color = TextMuted, fontSize = 16.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.weight(1f))

                    if (type == TYPE_RECAP) {
                        PrimaryButton("Oke, Saya Paham") {
                            closeAlarm(alarm)
                            next()
                        }
                    } else if (type == TYPE_ROUTINE) {
                        PrimaryButton("Selesai") {
                            sendBroadcast(RoutineAlarms.doneIntent(this@AlarmActivity, taskId))
                            next()
                        }
                        if (showSnooze) {
                            Spacer(Modifier.height(8.dp))
                            SecondaryButton("Tunda 5 Menit") {
                                sendBroadcast(
                                    Intent(this@AlarmActivity, AlarmReceiver::class.java)
                                        .setAction(AlarmReceiver.ACTION_SNOOZE_DISMISS)
                                        .putExtra(AlarmReceiver.EXTRA_TASK_ID, taskId)
                                        .putExtra(
                                            AlarmReceiver.EXTRA_SNOOZE_COUNT,
                                            alarm.getIntExtra(AlarmReceiver.EXTRA_SNOOZE_COUNT, 1)
                                        )
                                )
                                next()
                            }
                        }
                    } else {
                        PrimaryButton("Tutup Aplikasi") {
                            closeAlarm(alarm)
                            if (alarms.size == 1) {
                                startActivity(
                                    Intent(Intent.ACTION_MAIN)
                                        .addCategory(Intent.CATEGORY_HOME)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                            next()
                        }
                        Spacer(Modifier.height(8.dp))
                        SecondaryButton("Oke, Saya Paham") {
                            closeAlarm(alarm)
                            next()
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        // Back: alarm yang masih antre berhenti berbunyi. Rotasi layar bukan berarti ditutup.
        if (!isChangingConfigurations) alarms.forEach { AlarmRinger.stop(it.dataString) }
        super.onDestroy()
    }

    /** Alarm terdepan sudah ditangani: tampilkan antrean berikutnya atau tutup layar. */
    private fun next() {
        if (alarms.isNotEmpty()) alarms.removeAt(0)
        if (alarms.isEmpty()) finish()
    }

    private fun closeAlarm(alarm: Intent) {
        AlarmRinger.stop(alarm.dataString)
        getSystemService(NotificationManager::class.java)
            .cancel(alarm.getStringExtra(EXTRA_LIMIT_PACKAGE), notifId(alarm))
    }

    private fun notifId(alarm: Intent): Int = when (alarm.getStringExtra(EXTRA_TYPE)) {
        TYPE_ROUTINE -> AlarmReceiver.NOTIF_BASE_ID + alarm.getIntExtra(EXTRA_TASK_ID, -1)
        TYPE_RECAP -> AlarmReceiver.NOTIF_RECAP_ID
        else -> TrackingService.NOTIF_ID_LIMIT
    }

    companion object {
        // Alarm yang belum ditangani; layar menampilkan yang terdepan. Tingkat proses, bukan milik
        // activity: saat layar sudah menyala Android tidak menjalankan full-screen intent alarm
        // baru, jadi alarm tidak boleh hanya mengandalkan intent itu untuk masuk antrean.
        private val alarms = mutableStateListOf<Intent>()

        /** Tambah alarm ke antrean; alarm yang sama (snooze, isi rekap baru) cukup menggantikan entrinya. */
        fun enqueue(alarm: Intent) {
            val index = alarms.indexOfFirst { it.data == alarm.data }
            if (index >= 0) alarms[index] = alarm else alarms += alarm
        }

        const val EXTRA_TYPE = "type"
        const val TYPE_ROUTINE = "ROUTINE"
        const val TYPE_LIMIT = "LIMIT"
        const val TYPE_RECAP = "RECAP"
        const val EXTRA_TITLE = "title"
        const val EXTRA_MESSAGE = "message"
        const val EXTRA_TASK_ID = "task_id"
        const val EXTRA_SHOW_SNOOZE = "show_snooze"
        const val EXTRA_LIMIT_PACKAGE = "limit_package"
    }
}

@androidx.compose.runtime.Composable
private fun PrimaryButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(
            containerColor = TextPrimary, contentColor = BackgroundPrimary
        )
    ) { Text(label, fontSize = 16.sp) }
}

@androidx.compose.runtime.Composable
private fun SecondaryButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().border(1.dp, BorderGray),
        colors = ButtonDefaults.buttonColors(
            containerColor = BackgroundPrimary, contentColor = TextPrimary
        )
    ) { Text(label, fontSize = 16.sp) }
}
