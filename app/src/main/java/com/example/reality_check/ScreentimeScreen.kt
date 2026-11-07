package com.example.reality_check

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Layar "Limit": kelola app yang dipantau. Semua aksi lewat tap row (spek frontend). */
@Composable
fun ScreentimeScreen() {
    val context = LocalContext.current
    val dao = remember { AppDb.get(context).limitDao() }
    val scope = rememberCoroutineScope()

    val limits by dao.allFlow().collectAsState(initial = emptyList())
    var usage by remember { mutableStateOf(mapOf<String, Long>()) }
    var editing by remember { mutableStateOf<AppLimit?>(null) }
    var adding by remember { mutableStateOf(false) }

    // Tick per menit supaya angka pemakaian ikut jalan selama layar terbuka
    var tick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            tick = System.currentTimeMillis()
            delay(60_000 - tick % 60_000)
        }
    }
    LaunchedEffect(limits, tick) {
        usage = withContext(Dispatchers.IO) {
            limits.associate { it.packageName to usageMinutesToday(context, it.packageName) }
        }
    }

    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Text("Screentime", color = TextPrimary, fontSize = 32.sp, fontWeight = FontWeight.Bold)
        Text(
            "Atur batas harian per aplikasi. Tap untuk mengubah.",
            color = TextMuted, fontSize = 14.sp
        )
        Spacer(Modifier.height(16.dp))

        LazyColumn(Modifier.weight(1f)) {
            items(limits, key = { it.packageName }) { limit ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { editing = limit }
                        .padding(vertical = 12.dp)
                ) {
                    AppIconBox(limit.packageName, limit.appName)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(limit.appName, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "${usage[limit.packageName] ?: 0} / ${limit.dailyLimitMinutes} menit",
                            color = TextMuted, fontSize = 12.sp
                        )
                    }
                    Text("›", color = TextMuted, fontSize = 24.sp)
                }
            }
            item {
                Text(
                    "+ Tambah aplikasi",
                    color = TextMuted, fontSize = 16.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { adding = true }
                        .padding(vertical = 20.dp)
                )
            }
        }
    }

    editing?.let { limit ->
        LimitSheet(
            limit = limit,
            onDismiss = { editing = null },
            onSave = { updated ->
                scope.launch { dao.upsert(updated) }
                editing = null
            },
            onDelete = {
                scope.launch { dao.delete(limit) }
                editing = null
            }
        )
    }

    if (adding) {
        AppPickerSheet(
            existing = limits.map { it.packageName }.toSet(),
            onDismiss = { adding = false },
            onPick = { pkg, label ->
                scope.launch { dao.upsert(AppLimit(pkg, label, 30)) }
                TrackingService.startIfPossible(context)
                adding = false
            }
        )
    }
}

/** Bottom sheet flat: input batas menit polos + pesan kustom + Simpan solid hitam. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LimitSheet(
    limit: AppLimit,
    onDismiss: () -> Unit,
    onSave: (AppLimit) -> Unit,
    onDelete: () -> Unit,
) {
    var minutes by remember { mutableStateOf(limit.dailyLimitMinutes.toString()) }
    var message by remember { mutableStateOf(limit.customMessage ?: "") }
    val valid = minutes.toIntOrNull()?.let { it > 0 } == true

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = BackgroundPrimary,
    ) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
            Text(limit.appName, color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = minutes, onValueChange = { minutes = it },
                label = { Text("Batas harian (menit)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                isError = minutes.isNotEmpty() && !valid,
                singleLine = true, modifier = Modifier.fillMaxWidth()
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
                        limit.copy(
                            dailyLimitMinutes = minutes.toInt(),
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
            TextButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
                Text("Hapus", color = AccentWarning)
            }
        }
    }
}

/** Pilih app terpasang (yang punya launcher) untuk mulai dipantau; limit awal 30 menit. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppPickerSheet(
    existing: Set<String>,
    onDismiss: () -> Unit,
    onPick: (packageName: String, label: String) -> Unit,
) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf(listOf<Pair<String, String>>()) }
    var query by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(launcher, 0)
                .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
                .distinctBy { it.first }
                .filter { it.first !in existing && it.first != context.packageName }
                .sortedBy { it.second.lowercase() }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = BackgroundPrimary) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
            Text("Pilih Aplikasi", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                label = { Text("Cari aplikasi") },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            val filtered = apps.filter {
                query.isBlank() ||
                    it.second.contains(query, ignoreCase = true) ||
                    it.first.contains(query, ignoreCase = true)
            }
            LazyColumn(Modifier.heightIn(max = 400.dp)) {
                items(filtered, key = { it.first }) { (pkg, label) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(pkg, label) }
                            .padding(vertical = 10.dp)
                    ) {
                        AppIconBox(pkg, label, size = 32)
                        Spacer(Modifier.width(12.dp))
                        Text(label, color = TextPrimary, fontSize = 16.sp)
                    }
                }
            }
        }
    }
}
