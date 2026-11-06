package com.example.reality_check

import android.app.usage.UsageEvents
import org.junit.Assert.assertEquals
import org.junit.Test

private const val APP = "tiktok"
private const val OTHER = "launcher"

/** Satuan waktu di tes ini menit; 0 = tengah malam. Pola event diambil dari log emulator. */
private class Ev(val min: Long, val pkg: String, val cls: String?, val type: Int)

private fun resume(min: Long, cls: String = "A", pkg: String = APP) =
    Ev(min, pkg, cls, UsageEvents.Event.ACTIVITY_RESUMED)

private fun pause(min: Long, cls: String = "A") =
    Ev(min, APP, cls, UsageEvents.Event.ACTIVITY_PAUSED)

private fun stop(min: Long, cls: String = "A") =
    Ev(min, APP, cls, UsageEvents.Event.ACTIVITY_STOPPED)

private fun screenOff(min: Long) =
    Ev(min, "android", null, UsageEvents.Event.SCREEN_NON_INTERACTIVE)

private fun deviceShutdown(min: Long) =
    Ev(min, "android", null, UsageEvents.Event.DEVICE_SHUTDOWN)

private fun minutes(now: Long, vararg events: Ev): Long {
    val tally = ForegroundTally(APP, 0)
    events.forEach { tally.onEvent(it.min * 60_000, it.pkg, it.cls, it.type) }
    return tally.totalMs(now * 60_000) / 60_000
}

class ForegroundTallyTest {

    @Test
    fun normal_resumeLaluPause() =
        assertEquals(40, minutes(240, resume(0), pause(40), resume(40, pkg = OTHER)))

    @Test
    fun masihTerbuka_dihitungSampaiSekarang() =
        assertEquals(10, minutes(10, resume(0)))

    @Test
    fun crashAtauForceStop_pauseHilang_berhentiSaatAppLainResume() =
        assertEquals(40, minutes(240, resume(0), stop(40), resume(40, pkg = OTHER)))

    @Test
    fun pauseHilang_berhentiSaatLayarMati() =
        assertEquals(40, minutes(240, resume(0), screenOff(40)))

    @Test
    fun pauseHilang_waktuHpMatiTidakDihitung() =
        assertEquals(40, minutes(240, resume(0), deviceShutdown(40), resume(100, pkg = OTHER)))

    @Test
    fun appDibukaLagiSetelahPauseHilang_gapTidakIkutDihitung() =
        assertEquals(2, minutes(240, resume(0), resume(1, pkg = OTHER), resume(100), pause(101)))

    @Test
    fun layarMatiNormal_waktuMatiTidakDihitung() =
        assertEquals(20, minutes(240, resume(0), screenOff(10), pause(10), resume(200), pause(210)))

    @Test
    fun duaActivityTumpangTindih_tidakTerpotong() =
        assertEquals(40, minutes(240, resume(0, "A"), resume(1, "B"), pause(1, "A"), pause(40, "B")))

    @Test
    fun stopInstanceLama_tidakMemotongInstanceBaruClassSama() =
        assertEquals(20, minutes(240, resume(0), pause(10), resume(10), stop(11), pause(20)))

    @Test
    fun duaInstanceClassSamaTumpangTindih_pauseKeduaTetapDihitung() =
        assertEquals(40, minutes(240, resume(0), resume(1), pause(1), pause(40)))

    @Test
    fun pauseTakBerpasangan_saatSesiLainTerbuka_tidakMenambahGapLama() =
        assertEquals(106, minutes(240, resume(0), pause(100), resume(100, "X"), resume(101, "X"),
            resume(102, "Y"), pause(103, "X"), pause(105, "X"), pause(106, "Y")))

    @Test
    fun splitScreen_lengkapSetelahDitutup() {
        assertEquals(5, minutes(30, resume(0), resume(5, pkg = OTHER)))
        assertEquals(30, minutes(240, resume(0), resume(5, pkg = OTHER), pause(30)))
    }

    @Test
    fun terbukaSejakSebelumTengahMalam() =
        assertEquals(10, minutes(240, pause(10)))
}
