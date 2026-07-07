---
name: reality-check-blueprint
description: Peta jalan dan definisi ruang lingkup project Android "Reality Check" (app pelacak screentime + pengingat rutinitas harian). WAJIB dibaca dan diacu setiap kali mengerjakan fitur baru, mendiskusikan urutan fase pengembangan, menentukan apakah sebuah fitur termasuk MVP atau fase lanjutan, atau mengambil keputusan arsitektur/scope untuk project ini. Gunakan skill ini bahkan jika user hanya menyebut "Reality Check", "app screentime saya", atau menanyakan fase berapa suatu fitur seharusnya dikerjakan.
---

# Reality Check — Blueprint & Ruang Lingkup

Reality Check adalah nama project sekaligus nama app: aplikasi Android (Kotlin + Jetpack Compose) untuk memantau screentime media sosial dan mengingatkan rutinitas harian, dengan gaya notifikasi yang bisa dikustomisasi jadi sarkastik.

> Catatan: draft mockup awal masih memakai label "Disiplin" di header dashboard. Itu nama kerja lama — ganti ke "Reality Check" saat implementasi UI final (lihat `reality-check-frontend`).

## Prinsip MVP

Tujuan MVP: buktikan fungsi inti jalan tanpa fitur tambahan yang memperumit kode di awal.
- **Fungsi**: lacak durasi 1 app (misal TikTok), munculkan notifikasi begitu lewat 30 menit.
- **UI**: 1 layar sederhana — toggle aktifkan tracking + input nama package app.
- **Target validasi**: `UsageStatsManager` benar-benar bekerja di perangkat asli (bukan cuma emulator).

Jangan tambah fitur fase 2+ (Room, AlarmManager, multi-app, dst) sebelum fase 1 ini terbukti jalan. Kalau ada dorongan untuk "sekalian aja tambahin X", itu sinyal untuk berhenti dan cek dulu fase mana fitur itu seharusnya masuk, di bawah ini.

## Fase Pengembangan

### Fase 1 — The Foundation & Sentinel
Fokus: izin sistem + pembacaan data penggunaan app.
- Setup project: Android Studio + Jetpack Compose.
- **System Access**: alur permintaan izin `PACKAGE_USAGE_STATS` — bagian paling krusial & rawan gagal.
- **Tracking Engine**: background service ringan yang mengecek durasi app tertentu tiap 2–5 menit.
- **Basic Notification**: notifikasi standar Android saat limit tercapai.

### Fase 2 — The Daily Warden
Fokus: integrasi rutinitas harian.
- **Database (Room)**: tabel jadwal rutin (Weekdays vs Weekend).
- **Alarm Logic**: `AlarmManager` untuk memicu pengingat tugas di jam tertentu.
- **Customization**: teks notifikasi bisa diubah user (pesan sarkastik).
- **Sound & Vibration**: nada dering notifikasi tugas rutin beda dari notifikasi screentime biasa.

### Fase 3 — The Optimization & Polish
Fokus: efisiensi baterai + tampilan layak pakai.
- **Battery Tuning**: pengecekan hanya jalan saat layar menyala.
- **UI/UX**: perhalus daftar tugas pakai Jetpack Compose.
- **Multiple App Support**: user bisa pilih lebih dari 1 app sosial media untuk dipantau.
- **Auto-Reset**: `WorkManager` untuk reset hitungan screentime tiap tengah malam.

### Fase 4 — Refinement & Security
Fokus: edge case.
- **Persistence**: app otomatis jalan lagi setelah HP restart.
- **Snooze Logic**: pengingat berulang kalau tugas rutin belum ditandai "Selesai".
- **Final Testing**: pastikan alarm tetap bunyi saat HP mode hemat daya (Doze/battery saver).

## Stack Teknis

| Komponen | Teknologi | Keterangan |
|---|---|---|
| Bahasa | Kotlin | Standar modern Android |
| UI | Jetpack Compose | Cepat dikembangkan, mudah dikustomisasi |
| Storage | Room Database | Jadwal rutin & limit screentime |
| Tracking | UsageStatsManager | Data menit penggunaan app |
| Scheduler | AlarmManager | Alarm tugas rutin tepat waktu |
| Background | WorkManager | Reset data harian secara efisien |

## Kapan pakai skill lain

- **`reality-check-frontend`** — begitu kerjaan menyentuh layar/komponen Compose apa pun.
- **`reality-check-backend`** — begitu kerjaan menyentuh Room, service, AlarmManager, WorkManager, atau permission.
- **`agent-guardrails`** — sebelum mengambil keputusan scope yang ambigu (mis. "fitur X ini masuk fase 2 apa 3?", mengubah struktur fase, mengubah nama package/app) — konfirmasi dulu ke user, jangan asumsi sendiri.
- **`security-audit`** — sebelum menganggap selesai bagian apa pun yang menyentuh permission, background execution, atau penyimpanan data.
- **`qa-review`** — setelah satu fase dianggap "selesai", review implementasinya terhadap spesifikasi fase tsb di skill ini sebelum lanjut ke fase berikutnya.
