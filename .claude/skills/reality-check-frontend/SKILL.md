---
name: reality-check-frontend
description: Design system dan spesifikasi UI untuk app Android "Reality Check" (Jetpack Compose, gaya Minimalist Flat Design). WAJIB diacu setiap kali menulis, mengubah, atau me-review composable/layar untuk project ini — termasuk warna, tipografi, komponen (card, list row, bottom sheet, tab toggle, checkbox strikethrough), dan template notifikasi. Gunakan bahkan jika user hanya bilang "bikinin layar X" atau "perbaiki tampilan Y" tanpa menyebut design system secara eksplisit.
---

# Reality Check — Frontend / Design System

Gaya: **Minimalist Flat Design** — fungsionalitas murni, ketenangan visual, tanpa elemen dekoratif yang tidak perlu.

## Design Tokens

**Warna**
```kotlin
val BackgroundPrimary = Color(0xFFFFFFFF)   // Putih Bersih
val BackgroundSecondary = Color(0xFFF8F9FA) // Abu-abu Sangat Terang
val TextPrimary = Color(0xFF1A1A1A)         // Hitam Pekat — teks utama & tombol penting
val TextPrimaryAlt = Color(0xFF1E293B)      // alternatif Navy Gelap
val AccentWarning = Color(0xFFEF4444)       // Merah Terbakar — HANYA limit screentime & tombol hapus
val AccentWarningAlt = Color(0xFFF97316)    // alternatif Oranye Tomat
```
Aturan: warna aksen merah/oranye **hanya** untuk elemen kritis (limit terlampaui, hapus). Jangan pakai untuk dekorasi biasa.

**Tipografi**: font Inter (fallback Roboto). Kontras ukuran ekstrem — angka besar & tebal (jam, durasi, jam tugas), keterangan kecil & tipis (label, sub-teks).

**Elevation**: TIDAK ADA shadow. Semua card pakai border tipis 1dp abu-abu sebagai pengganti elevation.

## Pola Komponen Reusable

- **Bordered card**: persegi panjang, border 1dp abu-abu, tanpa shadow. Dipakai di ringkasan screentime dashboard & kartu "Tugas Terdekat".
- **List row**: ikon app (flat circle) kiri, nama di tengah, teks durasi/nilai + chevron kanan. Tap seluruh baris untuk buka detail — jangan taruh tombol dekoratif terpisah.
- **Bottom sheet flat**: panel putih solid muncul dari bawah. Input angka polos (tanpa stepper/panah scroll), text box polos untuk pesan kustom, tombol solid hitam full-width "Simpan" di bawah.
- **Tab toggle minimalis**: 2 teks berdampingan (mis. "Weekdays | Weekend"). Aktif = hitam tebal, non-aktif = abu-abu pudar — bukan tab Material biasa dengan indicator bar.
- **Checkbox strikethrough**: kotak outline kosong → tap → terisi hitam pekat + teks terkait berubah abu-abu pudar dengan strikethrough tipis.
- **Progress bar tipis**: bar hitam solid di atas track abu-abu terang, tanpa angka persen (cukup "24 / 30 Menit").

## Spesifikasi per Layar

### 1. Dashboard (Halaman Utama)
- Header: judul app "Reality Check" (bold, kiri) + tombol profil bulat abu-abu di kanan.
- Sapaan kecil "Halo, Mas." lalu jam digital besar-bold di bawahnya.
- Section "Ringkasan Screentime": bordered card per app (2–3 app teratas hari ini) — ikon, nama, chip kategori border-tipis di kanan atas (mis. "Hiburan", "Sosial"), angka durasi besar "24 / 30 Menit", progress bar tipis di bawah.
- Section "Tugas Terdekat": bordered card, label kecil kapital "TUGAS TERDEKAT", nama tugas besar-bold, badge waktu solid hitam (mis. "🕐 08:00 WIB").
- Bottom nav 3 tab — Fokus (ikon grid), Limit (ikon alarm-off), Rutin (ikon assignment/calendar). Tab aktif berlatar hitam solid ikon+label putih, tab lain outline abu-abu.

### 2. Pemantau Screentime (kelola app)
- Header besar-bold "Screentime" + subteks abu-abu penjelasan singkat.
- List row per app: ikon flat dalam kotak rounded abu-abu muda, nama app, durasi hari ini (mis. "2h 15m") + chevron kanan.
- Tap row → buka **bottom sheet flat**: input batas waktu (angka polos), input pesan kustom sarkastik, tombol "Simpan" solid hitam.
- Tidak ada tombol tambah/hapus dekoratif di list utama — semua aksi lewat tap row.

### 3. Rutinitas Harian
- Judul besar 2-baris "Rutinitas Harian".
- Tab toggle "Weekdays | Weekend" di bawah judul.
- List tugas, row longgar (spacious): jam besar-bold di kiri (mis. "07:30"), nama tugas + sub-keterangan kecil di kanan, checkbox strikethrough di ujung kanan.
- Tugas selesai: jam & nama tugas jadi abu-abu pudar + strikethrough tipis, checkbox terisi hitam dengan centang putih.

### 4. Notifikasi & Alarm
Pakai notifikasi sistem Android biasa (bukan overlay) — desain mengikuti style flat bawaan Android.
- **Notif limit screentime**: judul "Waktu Habis, Mas." (atau pesan kustom sarkastik user), isi "Mas sudah membuka [App] selama [X] menit hari ini.", 1 tombol aksi flat "Tutup Aplikasi".
- **Notif rutinitas (mode alarm)**: prioritas tinggi + getar/nada beda dari notif biasa, judul "Saatnya: [Nama Tugas]", 2 tombol aksi: "Selesai" (update DB → Completed) dan "Tunda 5 Menit" (snooze).
- Notif rutinitas boleh pakai aksen strip merah tipis di kiri kartu notif untuk bedakan dari notif screentime biasa.

## Kapan pakai skill lain

- **`reality-check-blueprint`** — cek fitur/layar ini termasuk fase berapa sebelum dikerjakan.
- **`reality-check-backend`** — untuk field data yang perlu ditampilkan (nama tabel Room, format waktu, dst) supaya UI & data model konsisten.
- **`agent-guardrails`** — sebelum menyimpang dari design system ini (warna baru, pola komponen baru, dsb) — konfirmasi ke user dulu.
- **`qa-review`** — setelah implementasi composable, cocokkan lagi ke spesifikasi layar di atas sebelum dianggap selesai.
