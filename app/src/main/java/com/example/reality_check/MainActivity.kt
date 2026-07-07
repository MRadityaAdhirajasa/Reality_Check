package com.example.reality_check

import android.app.AppOpsManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Process
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val requestNotifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestNotifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
        RoutineAlarms.ensureChannel(this)
        ResetWorker.schedule(this)
        startTrackingIfNeeded()

        setContent {
            MaterialTheme {
                var tab by rememberSaveable { mutableIntStateOf(0) }
                var hasAccess by remember { mutableStateOf(hasUsageAccess()) }
                Column(Modifier.fillMaxSize().background(BackgroundPrimary)) {
                    Box(Modifier.weight(1f)) {
                        when (tab) {
                            0 -> DashboardScreen(
                                hasUsageAccess = hasAccess,
                                onRecheckPermission = {
                                    hasAccess = hasUsageAccess()
                                    startTrackingIfNeeded()
                                }
                            )
                            1 -> ScreentimeScreen()
                            2 -> RoutineScreen()
                        }
                    }
                    BottomNav(tab) { tab = it }
                }
            }
        }
    }

    /** Start hanya kalau izin ada DAN ada app dipantau — hindari notif berkedip lalu stopSelf. */
    private fun startTrackingIfNeeded() {
        lifecycleScope.launch {
            if (hasUsageAccess() && AppDb.get(this@MainActivity).limitDao().all().isNotEmpty()) {
                TrackingService.startIfPossible(this@MainActivity)
            }
        }
    }

    private fun hasUsageAccess(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }
}

/** Bottom nav flat 3 tab: aktif solid hitam ikon+label putih, lainnya outline abu. */
@Composable
private fun BottomNav(selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(16.dp)) {
        NavItem("Fokus", Icons.Default.Home, selected == 0, Modifier.weight(1f)) { onSelect(0) }
        Spacer(Modifier.width(8.dp))
        NavItem("Limit", Icons.Default.Notifications, selected == 1, Modifier.weight(1f)) { onSelect(1) }
        Spacer(Modifier.width(8.dp))
        NavItem("Rutin", Icons.Default.DateRange, selected == 2, Modifier.weight(1f)) { onSelect(2) }
    }
}

@Composable
private fun NavItem(
    label: String,
    icon: ImageVector,
    active: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val fg = if (active) BackgroundPrimary else TextMuted
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .then(
                if (active) Modifier.background(TextPrimary)
                else Modifier.border(1.dp, BorderGray)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp)
    ) {
        Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(20.dp))
        Text(
            label, color = fg, fontSize = 12.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
        )
    }
}
