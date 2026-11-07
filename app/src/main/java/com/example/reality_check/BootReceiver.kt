package com.example.reality_check

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Fase 4: setelah HP restart, jadwalkan ulang semua alarm rutinitas & nyalakan lagi tracking.
 * Zona waktu berubah juga dijadwalkan ulang: jam tugas mengikuti jam device, sedangkan alarm
 * tersimpan sebagai waktu absolut.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_TIMEZONE_CHANGED
        ) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                RoutineAlarms.scheduleAll(context)
                // ponytail: bisa gagal kalau OS batasi FGS dari boot; watchdog 15 menit
                // dan MainActivity.onCreate jadi jalur pemulihan berikutnya
                runCatching { TrackingService.startIfNeeded(context) }
            } finally {
                pending.finish()
            }
        }
    }
}
