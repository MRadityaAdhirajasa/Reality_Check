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

        val type = intent.getStringExtra(EXTRA_TYPE) ?: TYPE_ROUTINE
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "Reality Check"
        val message = intent.getStringExtra(EXTRA_MESSAGE) ?: ""
        val taskId = intent.getIntExtra(EXTRA_TASK_ID, -1)
        val showSnooze = intent.getBooleanExtra(EXTRA_SHOW_SNOOZE, false)
        val limitPackage = intent.getStringExtra(EXTRA_LIMIT_PACKAGE)

        setContent {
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
                            AlarmRinger.stop()
                            getSystemService(NotificationManager::class.java)
                                .cancel(AlarmReceiver.NOTIF_RECAP_ID)
                            finish()
                        }
                    } else if (type == TYPE_ROUTINE) {
                        PrimaryButton("Selesai") {
                            AlarmRinger.stop()
                            sendBroadcast(receiverIntent(AlarmReceiver.ACTION_DONE, taskId))
                            finish()
                        }
                        if (showSnooze) {
                            Spacer(Modifier.height(8.dp))
                            SecondaryButton("Tunda 5 Menit") {
                                AlarmRinger.stop()
                                sendBroadcast(receiverIntent(AlarmReceiver.ACTION_SNOOZE_DISMISS, taskId))
                                finish()
                            }
                        }
                    } else {
                        PrimaryButton("Tutup Aplikasi") {
                            AlarmRinger.stop()
                            dismissLimitNotif(limitPackage)
                            startActivity(
                                Intent(Intent.ACTION_MAIN)
                                    .addCategory(Intent.CATEGORY_HOME)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                            finish()
                        }
                        Spacer(Modifier.height(8.dp))
                        SecondaryButton("Oke, Saya Paham") {
                            AlarmRinger.stop()
                            dismissLimitNotif(limitPackage)
                            finish()
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        // Back / dismiss apa pun: pastikan bunyi berhenti
        AlarmRinger.stop()
        super.onDestroy()
    }

    private fun receiverIntent(action: String, taskId: Int) =
        Intent(this, AlarmReceiver::class.java)
            .setAction(action)
            .putExtra(AlarmReceiver.EXTRA_TASK_ID, taskId)

    private fun dismissLimitNotif(packageName: String?) {
        if (packageName != null) {
            getSystemService(NotificationManager::class.java)
                .cancel(packageName, TrackingService.NOTIF_ID_LIMIT)
        }
    }

    companion object {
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
