package com.example.reality_check

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap

// Design tokens — reality-check-frontend
val BackgroundPrimary = Color(0xFFFFFFFF)
val BackgroundSecondary = Color(0xFFF8F9FA)
val TextPrimary = Color(0xFF1A1A1A)
val TextMuted = Color(0xFF9CA3AF)
val BorderGray = Color(0xFFE5E7EB)
val AccentWarning = Color(0xFFEF4444)

/** Ikon app flat dalam kotak rounded abu muda; fallback huruf awal kalau app tidak terpasang. */
@Composable
fun AppIconBox(packageName: String, appName: String, size: Int = 40) {
    val context = LocalContext.current
    val icon: ImageBitmap? = remember(packageName) {
        runCatching {
            context.packageManager.getApplicationIcon(packageName).toBitmap().asImageBitmap()
        }.getOrNull()
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size.dp)
            .background(BackgroundSecondary, RoundedCornerShape(8.dp))
    ) {
        if (icon != null) {
            Image(icon, contentDescription = appName, Modifier.size((size - 12).dp))
        } else {
            Text(
                appName.take(1).uppercase(),
                color = TextPrimary, fontSize = (size / 2).sp, fontWeight = FontWeight.Bold
            )
        }
    }
}

/** Progress bar tipis flat: bar hitam di atas track abu terang, tanpa persen. */
@Composable
fun ThinProgressBar(fraction: Float, overLimit: Boolean, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(4.dp).background(BackgroundSecondary)) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(4.dp)
                .background(if (overLimit) AccentWarning else TextPrimary)
        )
    }
}
