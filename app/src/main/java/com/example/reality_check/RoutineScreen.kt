package com.example.reality_check

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private val TIME_PATTERN = Regex("^([01]?\\d|2[0-3]):[0-5]\\d$")

private fun currentSoundName(context: Context): String =
    RingtoneManager.getRingtone(context, RoutineAlarms.currentSoundUri(context))
        ?.getTitle(context) ?: "Default"

@Composable
fun RoutineScreen() {
    val context = LocalContext.current
    val dao = remember { AppDb.get(context).routineDao() }
    val scope = rememberCoroutineScope()

    var dayType by rememberSaveable { mutableStateOf(DayType.WEEKDAY) }
    val tasks by dao.tasksFor(dayType).collectAsState(initial = emptyList())
    var editing by remember { mutableStateOf<RoutineTask?>(null) }
    var sheetOpen by remember { mutableStateOf(false) }

    var soundName by remember { mutableStateOf(currentSoundName(context)) }
    val soundPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val uri: Uri? = result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            RoutineAlarms.setSound(context, uri)
            soundName = currentSoundName(context)
        }
    }

    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Text(
            "Rutinitas\nHarian",
            color = TextPrimary, fontSize = 32.sp, fontWeight = FontWeight.Bold, lineHeight = 38.sp
        )
        Spacer(Modifier.height(16.dp))
        DayTypeToggle(dayType) { dayType = it }
        Spacer(Modifier.height(8.dp))

        if (!RoutineAlarms.canScheduleExact(context)) {
            Text(
                "Izin alarm exact belum aktif — pengingat bisa telat. Tap untuk mengaktifkan.",
                color = AccentWarning, fontSize = 12.sp,
                modifier = Modifier
                    .clickable {
                        context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM))
                    }
                    .padding(vertical = 4.dp)
            )
        }

        // Custom nada alarm — flat row, tap seluruh baris (idiom design system)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    soundPicker.launch(
                        Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                            putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Pilih nada alarm")
                            putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                            putExtra(
                                RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                                RoutineAlarms.currentSoundUri(context)
                            )
                        }
                    )
                }
                .padding(vertical = 12.dp)
        ) {
            Text(
                "Suara alarm", color = TextPrimary, fontSize = 16.sp,
                fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f)
            )
            Text(soundName, color = TextMuted, fontSize = 14.sp)
            Spacer(Modifier.width(8.dp))
            Text("›", color = TextMuted, fontSize = 24.sp)
        }

        LazyColumn(Modifier.weight(1f)) {
            items(tasks, key = { it.id }) { task ->
                TaskRow(
                    task = task,
                    onClick = { editing = task; sheetOpen = true },
                    onToggleDone = {
                        if (task.isCompleted) {
                            scope.launch {
                                ensureDailyReset(context)
                                dao.update(task.copy(isCompleted = false))
                            }
                        } else {
                            // Jalur yang sama dengan tombol Selesai: bunyi, notif, snooze, rekap ikut beres
                            context.sendBroadcast(RoutineAlarms.doneIntent(context, task.id))
                        }
                    }
                )
            }
            item {
                Text(
                    "+ Tambah tugas",
                    color = TextMuted, fontSize = 16.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { editing = null; sheetOpen = true }
                        .padding(vertical = 20.dp)
                )
            }
        }
    }

    if (sheetOpen) {
        TaskSheet(
            task = editing,
            dayType = dayType,
            onDismiss = { sheetOpen = false },
            onSave = { task ->
                scope.launch {
                    if (task.id == 0) {
                        val id = dao.insert(task).toInt()
                        RoutineAlarms.schedule(context, task.copy(id = id))
                    } else {
                        dao.update(task)
                        RoutineAlarms.schedule(context, task)
                    }
                }
                sheetOpen = false
            },
            onDelete = { task ->
                scope.launch {
                    dao.delete(task)
                    RoutineAlarms.cancel(context, task.id)
                    context.sendBroadcast(RoutineAlarms.doneIntent(context, task.id)) // tutup alarm yang sedang berbunyi
                }
                sheetOpen = false
            }
        )
    }
}

/** Tab toggle minimalis: teks berdampingan, aktif hitam tebal, non-aktif abu pudar. */
@Composable
private fun DayTypeToggle(selected: DayType, onSelect: (DayType) -> Unit) {
    Row {
        Text(
            "Weekdays",
            color = if (selected == DayType.WEEKDAY) TextPrimary else TextMuted,
            fontWeight = if (selected == DayType.WEEKDAY) FontWeight.Bold else FontWeight.Normal,
            fontSize = 16.sp,
            modifier = Modifier.clickable { onSelect(DayType.WEEKDAY) }
        )
        Text("  |  ", color = TextMuted, fontSize = 16.sp)
        Text(
            "Weekend",
            color = if (selected == DayType.WEEKEND) TextPrimary else TextMuted,
            fontWeight = if (selected == DayType.WEEKEND) FontWeight.Bold else FontWeight.Normal,
            fontSize = 16.sp,
            modifier = Modifier.clickable { onSelect(DayType.WEEKEND) }
        )
    }
}

/** Row longgar: jam besar-bold kiri, judul + sub kanan, checkbox strikethrough ujung kanan. */
@Composable
private fun TaskRow(task: RoutineTask, onClick: () -> Unit, onToggleDone: () -> Unit) {
    val muted = task.isCompleted
    val textColor = if (muted) TextMuted else TextPrimary
    val strike = if (muted) TextDecoration.LineThrough else TextDecoration.None
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 16.dp)
    ) {
        Text(
            task.time, color = textColor, fontSize = 24.sp,
            fontWeight = FontWeight.Bold, textDecoration = strike
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                task.title, color = textColor, fontSize = 16.sp,
                fontWeight = FontWeight.Medium, textDecoration = strike
            )
            task.subtitle?.takeIf { it.isNotBlank() }?.let {
                Text(it, color = TextMuted, fontSize = 12.sp)
            }
        }
        StrikethroughCheckbox(checked = task.isCompleted, onClick = onToggleDone)
    }
}

/** Kotak outline kosong → tap → terisi hitam pekat dengan centang putih. */
@Composable
private fun StrikethroughCheckbox(checked: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(24.dp)
            .then(
                if (checked) Modifier.background(TextPrimary)
                else Modifier.border(1.dp, TextMuted)
            )
            .clickable(onClick = onClick)
    ) {
        if (checked) Text("✓", color = BackgroundPrimary, fontSize = 14.sp)
    }
}

/** Bottom sheet flat: input polos + tombol solid hitam full-width. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskSheet(
    task: RoutineTask?,
    dayType: DayType,
    onDismiss: () -> Unit,
    onSave: (RoutineTask) -> Unit,
    onDelete: (RoutineTask) -> Unit,
) {
    var time by remember { mutableStateOf(task?.time ?: "") }
    var title by remember { mutableStateOf(task?.title ?: "") }
    var subtitle by remember { mutableStateOf(task?.subtitle ?: "") }
    var message by remember { mutableStateOf(task?.customMessage ?: "") }
    val valid = TIME_PATTERN.matches(time) && title.isNotBlank()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = BackgroundPrimary,
    ) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
            Text(
                if (task == null) "Tugas Baru" else "Ubah Tugas",
                color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = time, onValueChange = { time = it },
                label = { Text("Jam (24h, mis. 07:30)") },
                isError = time.isNotEmpty() && !TIME_PATTERN.matches(time),
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = title, onValueChange = { title = it },
                label = { Text("Nama tugas") }, singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = subtitle, onValueChange = { subtitle = it },
                label = { Text("Keterangan (opsional)") }, singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = message, onValueChange = { message = it },
                label = { Text("Pesan notifikasi kustom (opsional, boleh sarkastik)") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = {
                    onSave(
                        RoutineTask(
                            id = task?.id ?: 0,
                            dayType = task?.dayType ?: dayType,
                            time = time.padStart(5, '0'),
                            title = title.trim(),
                            subtitle = subtitle.trim().ifBlank { null },
                            isCompleted = task?.isCompleted ?: false,
                            customMessage = message.trim().ifBlank { null },
                        )
                    )
                },
                enabled = valid,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = TextPrimary, contentColor = BackgroundPrimary
                )
            ) { Text("Simpan") }
            if (task != null) {
                TextButton(
                    onClick = { onDelete(task) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Hapus", color = AccentWarning) }
            }
        }
    }
}
