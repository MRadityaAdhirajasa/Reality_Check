package com.example.reality_check

import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.os.Bundle

/**
 * Activity tanpa UI (Theme.NoDisplay) untuk tombol "Tutup Aplikasi" di notifikasi limit:
 * hentikan alarm, tutup notif, lempar user ke home. Harus berupa activity karena Android 12+
 * melarang receiver/service memulai activity dari aksi notifikasi (notification trampoline).
 */
class StopAlarmActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AlarmRinger.stop()
        intent.getStringExtra(EXTRA_PACKAGE)?.let {
            getSystemService(NotificationManager::class.java)
                .cancel(it, TrackingService.NOTIF_ID_LIMIT)
        }
        startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        finish()
    }

    companion object {
        const val EXTRA_PACKAGE = "package"
    }
}
