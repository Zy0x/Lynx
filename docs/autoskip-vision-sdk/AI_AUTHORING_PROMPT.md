# Prompt Standar AI — Pembuat `rules.json` Lynx Vision Pack v1

Salin prompt di bawah ini ke model AI multimodal pilihan Anda, lalu lampirkan tangkapan layar asli game dari folder `/sdcard/Lynx/scenes/<game>/` (minimal: 1 layar dialog biasa, 1 layar konfirmasi skip jika ada, dan 1–2 layar eksplorasi/pertempuran non-dialog).

---

```text
Buat satu file JSON valid untuk Lynx Auto-Skip Vision Pack v1 berdasarkan tangkapan layar game yang saya lampirkan.

ATURAN WAJIB:
1. Keluarkan HANYA objek JSON murni (tanpa kode Kotlin/JS/Lua, tanpa penjelasan panjang di luar JSON).
2. Patuhi tepat skema Lynx Vision Pack v1:
   - Required top-level keys: schema_version (1), id, name, author, version, draft, packages, coordinate_mode, anchors, exclude_when, rules.
   - coordinate_mode: "ratio_landscape" (tombol menempel bezel) atau "safe_16_9" (UI terpusat di 16:9).
   - Semua koordinat (x, y, w, h) WAJIB berupa rasio desimal 0.0–1.0 (DILARANG memakai piksel 1080p statis).
   - Primitif yang BOLEH dipakai di all/any/none HANYA 4 jenis ini:
     1) patch_rgb: { type, roi, patch_file (mis. "skip_btn.png"), similarity_min (50-99) }
     2) color_ratio: { type, roi, min_r, max_r, min_g, max_g, min_b, max_b, min_ratio, max_ratio }
     3) luma_band: { type, roi, min_luma (0-1), max_luma (0-1), min_ratio, max_ratio }
     4) pill_stack: { type, roi, min_luma, max_luma, min_pills, max_pills, min_row_width_ratio }
   - Jangan pernah membuat field atau tipe primitif baru di luar daftar di atas.
3. Wajib tambahkan minimal 2 aturan `exclude_when` dari tangkapan layar NON-dialog (loading putih, HUD eksplorasi/minimap/battle) agar tidak terjadi salah ketuk.
4. Urutkan `rules` dari prioritas tertinggi (confirm_dialog -> 100, skip_button -> 80, choice_list -> 70, dialogue_text -> 60, black_narration -> 40).
5. Gunakan action.type berupa "tap", "tap_sequence", atau "block", dengan guard confirm_frames: 2, cooldown_ms >= 260, dan require_quiet_touch: true.
6. Jika memakai patch_rgb dengan patch_file, tuliskan pula daftar crop area (x, y, w, h) agar saya bisa memotong file PNG-nya ke folder patches/.
7. Set draft: true sampai saya lulus uji Dry-Run di Sidebar Lynx.

Data game saya:
- Nama game: <ISI NAMA GAME>
- Package name Android: <ISI PACKAGE NAME, mis. com.example.game>
- Alur skip yang diinginkan: <mis. ketuk Skip kanan atas lalu Konfirmasi di tengah>
```
