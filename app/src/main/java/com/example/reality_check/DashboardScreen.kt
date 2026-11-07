package com.example.reality_check

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val TZ_LABELS = listOf("WIB", "WITA", "WIT")
private val TZ_IDS = mapOf(
    "WIB" to "Asia/Jakarta",
    "WITA" to "Asia/Makassar",
    "WIT" to "Asia/Jayapura",
)

private fun hmIn(tzLabel: String, date: Date): String =
    SimpleDateFormat("HH:mm", Locale.US).apply {
        timeZone = TimeZone.getTimeZone(TZ_IDS.getValue(tzLabel))
    }.format(date)

/** Jam tugas tersimpan dalam jam device; badge mengikuti zona waktu pilihan seperti jam besar. */
private fun taskTimeIn(time: String, tzLabel: String): String {
    val (hour, minute) = time.split(":").map { it.toInt() }
    val at = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
    }.time
    return hmIn(tzLabel, at)
}

/** Dashboard "Fokus": jam, ringkasan screentime, tugas terdekat (spek frontend layar 1). */
@Composable
fun DashboardScreen(hasUsageAccess: Boolean, onRecheckPermission: () -> Unit) {
    val context = LocalContext.current
    val db = remember { AppDb.get(context) }

    // Jam digital, tick per menit
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(60_000 - now % 60_000)
        }
    }

    val limits by db.limitDao().allFlow().collectAsState(initial = emptyList())
    var usage by remember { mutableStateOf(mapOf<String, Long>()) }
    LaunchedEffect(limits, now) {
        usage = withContext(Dispatchers.IO) {
            limits.associate { it.packageName to usageMinutesToday(context, it.packageName) }
        }
    }

    val todayType = remember(now) {
        val dow = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
        if (dow == Calendar.SATURDAY || dow == Calendar.SUNDAY) DayType.WEEKEND else DayType.WEEKDAY
    }
    val tasks by db.routineDao().tasksFor(todayType).collectAsState(initial = emptyList())
    // nowHm = jam DEVICE, dipakai untuk logika task (jadwal alarm berbasis jam device).
    // Zona waktu pilihan user hanya memengaruhi TAMPILAN jam besar + label badge.
    val nowHm = remember(now) { SimpleDateFormat("HH:mm", Locale.US).format(Date(now)) }
    val prefs = remember { context.getSharedPreferences("reality_check", Context.MODE_PRIVATE) }
    var tzLabel by remember { mutableStateOf(prefs.getString("tz_label", "WIB")!!) }
    val clockHm = remember(now, tzLabel) { hmIn(tzLabel, Date(now)) }
    // Task belum-selesai paling awal — yang sudah lewat jamnya tetap tampil sampai ditandai Selesai
    val nextTask = tasks.firstOrNull { !it.isCompleted }
    val isOverdue = nextTask != null && nextTask.time < nowHm

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp)
    ) {
        // Header: judul + tombol profil bulat abu (dekoratif, spek mockup)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Reality Check",
                color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            Box(Modifier.size(36.dp).background(BackgroundSecondary, CircleShape))
        }
        Spacer(Modifier.height(24.dp))

        Text(clockHm, color = TextPrimary, fontSize = 56.sp, fontWeight = FontWeight.Bold)
        Text(
            "Zona waktu: $tzLabel ›",
            color = TextMuted, fontSize = 12.sp,
            modifier = Modifier
                .clickable {
                    val next = TZ_LABELS[(TZ_LABELS.indexOf(tzLabel) + 1) % TZ_LABELS.size]
                    tzLabel = next
                    prefs.edit().putString("tz_label", next).apply()
                }
                .padding(vertical = 4.dp)
        )
        Spacer(Modifier.height(20.dp))

        if (!hasUsageAccess) {
            Column(Modifier.fillMaxWidth().border(1.dp, BorderGray).padding(16.dp)) {
                Text(
                    "Izin Usage Access belum aktif",
                    color = AccentWarning, fontSize = 14.sp, fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TextPrimary, contentColor = BackgroundPrimary
                    )
                ) { Text("Buka Settings") }
                Text(
                    "Sudah saya aktifkan — cek ulang",
                    color = TextMuted, fontSize = 12.sp,
                    modifier = Modifier.clickable(onClick = onRecheckPermission).padding(top = 8.dp)
                )
            }
            Spacer(Modifier.height(16.dp))
        }

        // Tanpa pengecualian ini, OEM bisa mematikan service pemantau diam-diam
        var batteryExempt by remember {
            mutableStateOf(
                context.getSystemService(PowerManager::class.java)
                    .isIgnoringBatteryOptimizations(context.packageName)
            )
        }
        // Cek saat kembali ke app supaya peringatan langsung hilang setelah dialog disetujui
        LifecycleResumeEffect(Unit) {
            batteryExempt = context.getSystemService(PowerManager::class.java)
                .isIgnoringBatteryOptimizations(context.packageName)
            onPauseOrDispose { }
        }
        if (!batteryExempt) {
            Column(Modifier.fillMaxWidth().border(1.dp, BorderGray).padding(16.dp)) {
                Text(
                    "Optimasi baterai bisa menghentikan pemantauan",
                    color = AccentWarning, fontSize = 14.sp, fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Izinkan Reality Check bebas dari optimasi baterai agar tracking tidak dimatikan HP diam-diam.",
                    color = TextPrimary, fontSize = 12.sp
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        @SuppressLint("BatteryLife")
                        val intent = Intent(
                            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:${context.packageName}")
                        )
                        context.startActivity(intent)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TextPrimary, contentColor = BackgroundPrimary
                    )
                ) { Text("Izinkan") }
            }
            Spacer(Modifier.height(16.dp))
        }

        Text("RINGKASAN SCREENTIME", color = TextMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        val top = limits.sortedByDescending { usage[it.packageName] ?: 0 }.take(3)
        if (top.isEmpty()) {
            Text(
                "Belum ada aplikasi dipantau. Tambahkan lewat tab Limit.",
                color = TextMuted, fontSize = 14.sp
            )
        }
        top.forEach { limit ->
            val minutes = usage[limit.packageName] ?: 0
            Column(
                Modifier
                    .fillMaxWidth()
                    .border(1.dp, BorderGray)
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppIconBox(limit.packageName, limit.appName, size = 32)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        limit.appName,
                        color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "$minutes / ${limit.dailyLimitMinutes} Menit",
                    color = if (minutes >= limit.dailyLimitMinutes) AccentWarning else TextPrimary,
                    fontSize = 28.sp, fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                ThinProgressBar(
                    fraction = minutes.toFloat() / limit.dailyLimitMinutes,
                    overLimit = minutes >= limit.dailyLimitMinutes
                )
            }
            Spacer(Modifier.height(8.dp))
        }
        Spacer(Modifier.height(16.dp))

        Column(Modifier.fillMaxWidth().border(1.dp, BorderGray).padding(16.dp)) {
            Row {
                Text(
                    "TUGAS TERDEKAT", color = TextMuted, fontSize = 12.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)
                )
                if (isOverdue) {
                    // Merah = elemen kritis (design system): jam sudah lewat, belum selesai
                    Text("TERLEWAT", color = AccentWarning, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(8.dp))
            if (nextTask == null) {
                Text("Tidak ada tugas tersisa hari ini.", color = TextMuted, fontSize = 14.sp)
            } else {
                Text(nextTask.title, color = TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(
                    "🕐 ${taskTimeIn(nextTask.time, tzLabel)} $tzLabel",
                    color = BackgroundPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.background(TextPrimary).padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}
