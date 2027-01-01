# Panduan Membuat Add-on Vision Pack v1

## 1. Kenapa Deklaratif (Bukan Script)?
Add-on Auto-Skip **tidak** boleh berisi `.dex`, `.jar`, JavaScript, atau Lua eksternal. Seluruh paket berupa JSON deklaratif + opsional potongan gambar `PNG` kecil (`patches/*.png`), sehingga:
- Aman terhadap crash dan eksekusi kode berbahaya di proses `:hud`.
- Mudah diaudit oleh manusia maupun AI.
- Langsung dapat divalidasi oleh `VisionPackCodec` saat impor.

## 2. Pengemasan File
### Opsi A — Satu file `.json`
Cocok bila rule hanya memakai `color_ratio`, `luma_band`, `pill_stack`, atau `patch_rgb` dengan `signature_hex` (1152 karakter hex = `16×12×3` byte).

### Opsi B — Bundel `.lynxskip.zip` (atau `.zip`)
```text
namagame.lynxskip.zip
├── rules.json          (wajib di root ZIP)
└── patches/            (opsional)
    ├── skip_btn.png    (area kecil tombol, disarankan 64×40..128×96 px)
    └── confirm_btn.png
```
Batas keamanan bawaan importer:
- Ukuran arsip ZIP ≤ **2 MB**, total ekstrak ≤ **4 MB**, maks. **32** file.
- Ukuran `rules.json` ≤ **256 KB**.
- Maks. **24** `rules`, **12** `exclude_when`, **16** `anchors`, **8** langkah per `tap_sequence`.
- Nama `patch_file` hanya boleh satu segmen berakhiran `.png` (tanpa `..`, `/`, atau `\`).

## 3. Memilih `coordinate_mode`
- **`ratio_landscape`**: koordinat `0.0–1.0` dipetakan ke seluruh layar lanskap fisik (mis. `2460×1080`). Cocok untuk UI yang menempel di tepi kanan/kiri layar (*anchored to bezel*, seperti tombol `Skip >>` di kanan atas).
- **`safe_16_9`**: koordinat `0.0–1.0` dipetakan ke area `16:9` di tengah layar. Cocok untuk game yang memusatkan HUD di tengah pada layar ultra-wide (`19.5:9`, `20.5:9`, `21:9`).

## 4. Primitif Detektor yang Didukung
| Primitif | Kapan Dipakai | Field Utama |
| :--- | :--- | :--- |
| `patch_rgb` | Tombol ikon/teks spesifik (`Skip >>`, `Konfirmasi`) di atas latar 3D yang bergerak | `roi`, `patch_file` atau `signature_hex`, `similarity_min` (`50–99`, disarankan `85`) |
| `color_ratio` | Area warna solid/khas (tombol emas, indikator krem, bar HP hijau) | `roi`, `min_r/max_r`, `min_g/max_g`, `min_b/max_b`, `min_ratio`, `max_ratio` |
| `luma_band` | Layar sangat gelap (narasi) atau sangat terang (loading putih) | `roi`, `min_luma`, `max_luma` (`0..1`), `min_ratio`, `max_ratio` |
| `pill_stack` | Deretan pilihan dialog vertikal di sisi kanan/tengah | `roi`, `min_luma`, `max_luma`, `min_pills`, `max_pills`, `min_row_width_ratio` |

> **Tips Performa:** Jaga ukuran `roi` sekecil dan serapat mungkin agar pemindaian *scanline band* lewat `RootFrameProbeClient` tetap ringan.

## 5. Aturan Emas Anti False-Positive
1. Selalu isi **`exclude_when`** minimal untuk layar loading putih dan layar pertempuran / HUD eksplorasi (minimap, HP bar, tombol skill).
2. Urutkan **`priority`** dari yang paling spesifik ke umum (`confirm_dialog`: `100` → `skip_button`: `80` → `dialogue_text`: `60` → `black_narration`: `40`).
3. Gunakan **`confirm_frames: 2`** agar animasi transisi singkat tidak langsung memicu ketukan.
4. Aktifkan **`require_quiet_touch: true`** agar ketukan otomatis selalu mengalah saat jari pemain sedang menyentuh layar.
5. Gunakan **`Bantu Kalibrasi Deteksi 2D`** di Lynx untuk mengumpulkan minimal 3 sampel `dialog/` dan 3 sampel `non_dialog/` di `/sdcard/Lynx/scenes/<game>/` sebelum menghapus flag `"draft": true`.
