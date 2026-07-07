---
name: reality-check-backend
description: Arsitektur data & logic layer app Android "Reality Check" — Room database, UsageStatsManager, AlarmManager, WorkManager, background service, dan notification channel. WAJIB diacu setiap kali menulis atau mengubah kode yang menyentuh permission, service, database schema, scheduler, atau logic tracking/reset. Catatan: "backend" di sini murni on-device (tidak ada server/API) — gunakan skill ini kapan pun user minta kerjakan "logic"-nya, bukan hanya saat kata "backend" disebut eksplisit.
---

# Reality Check — Backend / Data & Logic Layer

Tidak ada server. "Backend" = layer data lokal (Room) + Android system services (UsageStatsManager, AlarmManager, WorkManager, Service, BroadcastReceiver). Semua state hidup di perangkat.

## Per Fase

### Fase 1 — Foundation & Sentinel
- **Permission `PACKAGE_USAGE_STATS`**: special permission, TIDAK bisa lewat dialog runtime biasa. Cek via `AppOpsManager`, lalu arahkan user ke `Settings.ACTION_USAGE_ACCESS_SETTINGS` kalau belum diizinkan. Titik paling rawan gagal di seluruh app — selalu test di device fisik, bukan cuma asumsi dari emulator.
- **Tracking engine**: service ringan (polling periodik lewat `WorkManager` atau foreground service, tergantung kebutuhan real-time) yang query `UsageStatsManager` tiap 2–5 menit untuk 1 package tertentu.
- **Notifikasi dasar**: `NotificationManager` standar, dipicu saat durasi > limit.

### Fase 2 — Daily Warden
- **Room schema (draf awal, sesuaikan saat implementasi)**:
  ```kotlin
  @Entity
  data class RoutineTask(
      @PrimaryKey(autoGenerate = true) val id: Int = 0,
      val dayType: DayType, // WEEKDAY, WEEKEND
      val time: String,     // "07:30"
      val title: String,
      val subtitle: String?,
      val isCompleted: Boolean = false,
      val customMessage: String? = null
  )
  ```
- **AlarmManager**: jadwalkan tiap `RoutineTask` pakai `setExactAndAllowWhileIdle` (perlu exact alarm permission di Android 12+ — cek `docs-freshness-check` untuk API terbaru sebelum implementasi).
- **Notification channel terpisah**: 1 channel untuk alert screentime, 1 channel lain untuk pengingat rutinitas (beda suara/getar) — wajib Android 8+.
- Pesan kustom sarkastik disimpan per app-limit atau per task (field `customMessage`), dirender ke notifikasi saat trigger.

### Fase 3 — Optimization & Polish
- **Battery tuning**: `BroadcastReceiver` untuk `ACTION_SCREEN_ON`/`ACTION_SCREEN_OFF` agar loop pengecekan hanya aktif saat layar menyala.
- **Multi-app support**: perluas schema jadi tabel `AppLimit` terpisah (packageName, appName, dailyLimitMinutes, customMessage) — jangan hardcode 1 package lagi seperti fase 1.
- **Auto-reset**: `WorkManager` periodic job tengah malam untuk reset counter screentime harian.

### Fase 4 — Refinement & Security
- **Persistence lintas reboot**: `BroadcastReceiver` untuk `BOOT_COMPLETED`, re-schedule semua alarm & restart tracking service.
- **Snooze logic**: kalau task belum "Completed" setelah alarm awal, jadwalkan ulang alarm +5 menit — beri batas wajar, jangan loop tanpa henti.
- **Testing mode hemat daya**: verifikasi alarm tetap bunyi di Doze mode — mungkin perlu `setAlarmClock()` atau exemption battery optimization, cek dokumentasi terbaru dulu.

## Aturan Umum

- Fase 1 hanya boleh menyentuh 1 package hardcoded — jangan generalize ke multi-app sebelum fase 3 (lihat `reality-check-blueprint`).
- Setiap permission baru yang diminta ke user (usage access, exact alarm, notification, boot receiver) → catat di mana user harus approve manual, karena beberapa tidak bisa di-trigger otomatis lewat dialog standar.

## Kapan pakai skill lain

- **`reality-check-blueprint`** — cek fitur ini termasuk fase mana sebelum implementasi meluas.
- **`reality-check-frontend`** — untuk field/data apa yang perlu diekspos ke UI (format waktu, status completed, dst).
- **`security-audit`** — WAJIB sebelum menganggap selesai bagian permission, background service, exact alarm, atau boot receiver.
- **`agent-guardrails`** — sebelum perubahan struktural (ubah schema Room yang sudah berisi data, ganti arsitektur service, dsb) — konfirmasi dulu, jangan migrasi diam-diam.
- **`qa-review`** — setelah logic tracking/alarm/reset diimplementasi, cek lagi terhadap spesifikasi fase di atas (mis. apakah reset benar-benar jalan tengah malam, apakah snooze benar-benar reschedule).
- **`docs-freshness-check`** — otomatis relevan untuk AlarmManager/WorkManager/Room karena Android sering mengetatkan aturan background & exact alarm tiap versi baru.
