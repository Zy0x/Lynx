# Lynx Auto-Skip Vision Pack SDK (`schema_version = 1`)

Folder ini menyediakan **template deklaratif resmi** untuk membuat add-on *Native Vision* game baru di **Auto-Skip Dialog Game** milik Lynx — baik ditulis manual maupun dengan bantuan AI — **tanpa menulis ulang kode Kotlin** dan **tanpa kode dinamis yang berisiko**.

## Isi Folder
- `schema/lynx_vision_pack.schema.json` — JSON Schema Draft 2020-12 untuk validasi struktur, batas angka, dan nama primitif yang sah.
- `TEMPLATE_RULES.json` — Kerangka kosong siap pakai untuk game baru.
- `EXAMPLE_GENSHIN_RULES.json` — Referensi terjemahan konseptual aturan dialog Genshin Impact (untuk Genshin asli, engine native bawaan Lynx tetap dipakai sebagai prioritas).
- `EXAMPLE_HSR_DRAFT.json` — Contoh *draft* untuk Honkai: Star Rail (gunakan **Dry-Run** dan sesuaikan ROI/patch PNG dari perangkat nyata).
- `GUIDE.md` — Panduan desain ROI, `exclude_when`, pengemasan `.lynxskip.zip`, dan uji aman.
- `AI_AUTHORING_PROMPT.md` — Prompt siap salin untuk memberi tangkapan layar `/sdcard/Lynx/scenes/<game>/` ke AI agar menghasilkan `rules.json` yang valid.

## Cara Impor ke Lynx
1. Siapkan satu file **`rules.json`** (atau ZIP **`namagame.lynxskip.zip`** berisi `rules.json` dan folder `patches/*.png` bila memakai `patch_rgb`).
2. Buka **Lynx → Tuning → Ekstensi Game → Auto-Skip Dialog Game**.
3. Tekan **Impor Pack** (di Hub atau di dalam halaman game target) lalu pilih file `.json` / `.zip`.
4. Masuk ke dalam game → geser tepi layar → **Sidebar Lynx → Alat → Auto-Skip → Uji Dry-Run** untuk memverifikasi rule yang cocok **tanpa mengetuk layar**.
