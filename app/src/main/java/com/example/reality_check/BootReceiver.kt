package com.example.reality_check

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Fase 4: setelah HP restart, jadwalkan ulang semua alarm rutinitas & nyalakan lagi tracking. */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = AppDb.get(context)
                db.routineDao().allTasks().forEach { RoutineAlarms.schedule(context, it) }
                if (db.limitDao().all().isNotEmpty()) {
                    // ponytail: bisa gagal kalau OS batasi FGS dari boot; tracking tetap
                    // jalan lagi saat app berikutnya dibuka (MainActivity.onCreate)
                    runCatching { TrackingService.startIfPossible(context) }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
