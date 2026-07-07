# Reality Check

Aplikasi Android (Kotlin + Jetpack Compose) untuk memantau screentime media sosial
dan mengingatkan rutinitas harian, dengan notifikasi yang bisa dikustomisasi jadi sarkastik.
Semua data hidup di perangkat — tidak ada server/API.

## Stack

| Komponen | Teknologi |
|---|---|
| Bahasa | Kotlin |
| UI | Jetpack Compose (Material 3) |
| Storage | Room |
| Tracking | UsageStatsManager |
| Scheduler | AlarmManager |
| Background | WorkManager + Foreground Service |

## Status Fase

- [x] **Fase 1 — Foundation & Sentinel**: izin usage access, foreground service pelacak, notifikasi limit.
- [x] **Fase 2 — Daily Warden**: Room, alarm exact rutinitas, channel notifikasi terpisah, pesan kustom.
- [x] **Fase 3 — Optimization & Polish**: battery tuning (pause saat layar mati), multi-app, auto-reset tengah malam, UI dashboard.
- [x] **Fase 4 — Refinement & Security**: persistence lintas reboot, snooze (maks 3x), kesiapan Doze.

## Build

`JAVA_HOME` harus menunjuk ke JDK (mis. JBR bawaan Android Studio), lalu:

```
./gradlew assembleDebug
```

APK hasil ada di `app/build/outputs/apk/debug/`.

## Alur kontribusi

Fitur baru dikerjakan di branch terpisah, lalu push dan buka Pull Request:

```
git checkout -b fitur/nama-fitur
# ... ubah kode, commit ...
git push -u origin fitur/nama-fitur
```
