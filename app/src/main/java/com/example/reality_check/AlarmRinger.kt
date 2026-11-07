package com.example.reality_check

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator

/**
 * Bunyi + getar mode alarm (fase "alarm sungguhan"). Dimiliki proses, bukan channel
 * notifikasi, supaya bunyi tetap jalan baik saat full-screen tampil maupun saat Android
 * menurunkannya jadi heads-up (mis. user sedang aktif memakai HP). Berhenti sendiri
 * setelah [MAX_RING_MS], atau lebih cepat saat semua alarm yang berbunyi sudah ditangani.
 */
object AlarmRinger {

    private const val MAX_RING_MS = 60_000L
    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    // URI alarm yang sedang berbunyi; menangani satu alarm tak boleh membisukan alarm lain
    private val owners = HashSet<String?>()
    private val stopRunnable = Runnable { stopAll() }

    @Synchronized
    fun start(context: Context, soundUri: Uri, owner: String) {
        release() // satu bunyi pada satu waktu; pemicu baru menggantikan bunyi yang sedang jalan
        owners += owner
        runCatching {
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
                )
                setDataSource(context.applicationContext, soundUri)
                isLooping = true
                prepare()
                start()
            }
        }
        // runCatching: alarm tak boleh menjatuhkan app hanya karena getar gagal — bunyi tetap jalan
        runCatching {
            vibrator = context.getSystemService(Vibrator::class.java)?.also {
                val pattern = longArrayOf(0, 400, 200, 400, 600)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    it.vibrate(VibrationEffect.createWaveform(pattern, 0))
                } else {
                    @Suppress("DEPRECATION")
                    it.vibrate(pattern, 0)
                }
            }
        }
        handler.postDelayed(stopRunnable, MAX_RING_MS)
    }

    @Synchronized
    fun stop(owner: String?) {
        owners -= owner
        if (owners.isEmpty()) release()
    }

    @Synchronized
    private fun stopAll() {
        owners.clear()
        release()
    }

    private fun release() {
        handler.removeCallbacks(stopRunnable)
        runCatching {
            player?.stop()
            player?.release()
        }
        player = null
        vibrator?.cancel()
        vibrator = null
    }
}
