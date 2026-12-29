# Panduan Setup Backend Supabase Edge Function + Google Drive (`lynx-feedback`)

Panduan ini menyiapkan endpoint **Laporan bug & saran** Lynx langsung di proyek **Supabase eksternal milik Anda**, dengan arsip otomatis file `.json` & paket log diagnostik `.zip` ke **Google Drive**, serta notifikasi opsional ke **Bot Telegram**.

> [!IMPORTANT]
> **Keamanan (Wajib):** Jangan pernah menaruh `service_role`, `GDRIVE_CLIENT_SECRET`, `GDRIVE_REFRESH_TOKEN`, atau `TELEGRAM_BOT_TOKEN` di dalam APK maupun di repositori Git. Seluruh secret hanya disimpan di **Supabase Edge Functions → Secrets** (`Deno.env.get(...)`).

---

## 1. Buat Tabel Database & Aktifkan RLS

1. Buka **Supabase Dashboard** → **SQL Editor** → **New Query**.
2. Salin seluruh isi [supabase_feedback_setup.sql](file:///e:/Data/GitHub/Lynx/docs/supabase_feedback_setup.sql) dan klik **Run**.
3. Jalankan query verifikasi di bagian bawah file untuk memastikan:
   - Tabel `public.lynx_feedback_reports` sudah ada.
   - `rowsecurity = true`.
   - Policy `deny_anon_*` aktif (klien anon tidak bisa membaca/menghapus laporan pengguna lain).

---

## 2. Siapkan Google Drive OAuth2 (Folder Pribadi Anda)

1. Buat folder khusus di Google Drive (mis. `Lynx Reports`).
2. Salin **Folder ID** dari URL browser:
   `https://drive.google.com/drive/folders/<GDRIVE_FOLDER_ID>`
3. Di **Google Cloud Console**:
   - Aktifkan **Google Drive API**.
   - Konfigurasi **OAuth consent screen** (tambahkan email Anda sebagai *Test user* jika status *Testing*).
   - Buat **OAuth 2.0 Client ID** tipe *Web application* dengan Redirect URI sementara `https://developers.google.com/oauthplayground`.
   - Catat `Client ID` dan `Client Secret`.
4. Di **Google OAuth 2.0 Playground**:
   - Klik ikon ⚙️ (kanan atas) → centang **Use your own OAuth credentials** → masukkan `Client ID` & `Client Secret`.
   - Pilih scope: `https://www.googleapis.com/auth/drive.file` → **Authorize APIs** → **Exchange authorization code for tokens**.
   - Salin **`refresh_token`** (`GDRIVE_REFRESH_TOKEN`).

> [!TIP]
> Gunakan status OAuth app **Production** (atau gunakan akun Google Workspace internal) agar `refresh_token` tidak kedaluwarsa tiap 7 hari.

---

## 3. Opsional: Siapkan Bot Telegram

1. Buat bot lewat `@BotFather` → simpan `TELEGRAM_BOT_TOKEN`.
2. Kirim 1 pesan ke grup/channel/chat pribadi tujuan (bisa pakai *Forum Topics* terpisah untuk Bug & Saran).
3. Ambil `chat_id` (dan `message_thread_id` jika memakai topik) melalui `getUpdates` atau `@userinfobot`.

---

## 4. Set Secrets & Deploy Edge Function via Supabase CLI

```powershell
# Login & hubungkan ke proyek Supabase Anda
supabase login
supabase link --project-ref <PROJECT_REF>

# Set Secrets (ganti dengan nilai asli Anda)
supabase secrets set `
  GDRIVE_CLIENT_ID="<CLIENT_ID>" `
  GDRIVE_CLIENT_SECRET="<CLIENT_SECRET>" `
  GDRIVE_REFRESH_TOKEN="<REFRESH_TOKEN>" `
  GDRIVE_FOLDER_ID="<FOLDER_ID>" `
  TELEGRAM_BOT_TOKEN="<BOT_TOKEN_OPSIONAL>" `
  TELEGRAM_CHAT_ID="<CHAT_ID_OPSIONAL>" `
  TELEGRAM_THREAD_BUG_ID="<THREAD_ID_BUG_OPSIONAL>" `
  TELEGRAM_THREAD_SUGGESTION_ID="<THREAD_ID_SARAN_OPSIONAL>"

# Deploy Edge Function
supabase functions deploy lynx-feedback --no-verify-jwt
```

`SUPABASE_URL` dan `SUPABASE_SERVICE_ROLE_KEY` otomatis disediakan oleh runtime Supabase Edge Functions.

Endpoint final Anda berbentuk:
```
https://<PROJECT_REF>.supabase.co/functions/v1/lynx-feedback
```

---

## 5. Hubungkan ke Build APK Lynx (Non-Git)

Tambahkan baris berikut ke `LynxCompanion/local.properties` (file ini diabaikan Git):

```properties
lynx.feedbackEdgeUrl=https://<PROJECT_REF>.supabase.co/functions/v1/lynx-feedback
lynx.feedbackAnonKey=<SUPABASE_ANON_PUBLIC_KEY_OPSIONAL>
```

Build ulang APK. Saat `lynx.feedbackEdgeUrl` masih kosong, aplikasi akan menampilkan pemberitahuan jujur *"Endpoint Supabase belum dikonfigurasi"* dan tetap menyediakan tombol **`GitHub Issues`**, **`Ekspor .zip`**, dan **`Salin teks`**.

---

## 6. Uji Cepat Endpoint (Smoke Test)

```powershell
curl.exe -X POST "https://<PROJECT_REF>.supabase.co/functions/v1/lynx-feedback" `
  -F "kind=suggestion" `
  -F "title=Tes integrasi Supabase Drive" `
  -F "description=Verifikasi penyimpanan DB dan arsip Google Drive." `
  -F "app_version=3.4.246" `
  -F "module_version=7.0.0-RC648" `
  -F "soc_label=SD660" `
  -F "android_release=14"
```

Respons sukses mengembalikan JSON:
```json
{
  "ok": true,
  "reportId": "SUG-202612291130-AB12CD",
  "dbSaved": true,
  "driveUploaded": true,
  "driveFileUrl": "https://drive.google.com/file/d/...",
  "telegramSent": false,
  "warnings": []
}
```
