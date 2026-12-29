// ============================================================================
// Lynx Feedback & Bug Reports — Supabase Edge Function (Deno TypeScript)
//
// Features:
// 1. Validates & sanitizes bug reports and feature suggestions (JSON or multipart).
// 2. Scrubs sensitive keys/tokens from device_info and metadata before saving.
// 3. Archives full JSON report + optional diagnostic .zip (<= 15 MB, ZIP magic checked)
//    directly into your private Google Drive folder via OAuth2 Refresh Token.
// 4. Persists structured metadata in `public.lynx_feedback_reports` using service_role.
// 5. Optionally pushes a concise formatted summary + Drive links to Telegram Bot.
// 6. Zero secrets hardcoded; every credential is read from `Deno.env.get(...)`.
//
// Deploy:
//   supabase functions deploy lynx-feedback --no-verify-jwt
// Docs:
//   docs/SUPABASE_FEEDBACK_SETUP.md
// ============================================================================

const MAX_ZIP_BYTES = 15 * 1024 * 1024; // 15 MB
const MAX_TITLE_LEN = 160;
const MAX_DESC_LEN = 5000;
const MAX_CONTACT_LEN = 160;
const MAX_DEVICE_INFO_BYTES = 24 * 1024;

// Lightweight per-isolate rate limiter (defense-in-depth; also configure WAF/Cloudflare).
const RATE_LIMIT_WINDOW_MS = 10 * 60 * 1000;
const RATE_LIMIT_MAX = 6;
const ipHits = new Map<string, number[]>();

const CORS_HEADERS: Record<string, string> = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Access-Control-Allow-Headers":
    "authorization, x-client-info, apikey, content-type, x-lynx-feedback-key",
  "Access-Control-Max-Age": "86400",
};

const SENSITIVE_KEY_RE =
  /(imei|imsi|iccid|serial|android_?id|bssid|ssid|mac_?addr|chip_?id|em\.did|keybox|private_?key|refresh_?token|client_?secret|bot_?token|service_?role|password|authorization|cookie|pin)/i;

const SECRET_VALUE_RE =
  /(Bearer\s+[A-Za-z0-9._\-+/=]+|\b\d{8,12}:[A-Za-z0-9_-]{30,}\b|AIza[0-9A-Za-z\-_]{30,}|ya29\.[0-9A-Za-z\-_]+)/gi;

function jsonResponse(body: Record<string, unknown>, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      ...CORS_HEADERS,
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
    },
  });
}

function scrubString(input: string, maxLen: number): string {
  return input
    .replace(/\u0000/g, "")
    .replace(SECRET_VALUE_RE, "[REDACTED]")
    .trim()
    .slice(0, maxLen);
}

function scrubJsonValue(value: unknown, depth = 0): unknown {
  if (depth > 5) return "[DEPTH_LIMIT]";
  if (typeof value === "string") return scrubString(value, 600);
  if (typeof value === "number" || typeof value === "boolean" || value === null) {
    return value;
  }
  if (Array.isArray(value)) {
    return value.slice(0, 60).map((item) => scrubJsonValue(item, depth + 1));
  }
  if (typeof value === "object") {
    const out: Record<string, unknown> = {};
    for (const [k, v] of Object.entries(value as Record<string, unknown>).slice(0, 80)) {
      if (SENSITIVE_KEY_RE.test(k)) {
        out[k] = "[REDACTED]";
      } else {
        out[k] = scrubJsonValue(v, depth + 1);
      }
    }
    return out;
  }
  return String(value).slice(0, 200);
}

function escapeHtml(raw: string): string {
  return raw
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

function isRateLimited(ipKey: string): boolean {
  const now = Date.now();
  const hits = (ipHits.get(ipKey) ?? []).filter((t) => now - t < RATE_LIMIT_WINDOW_MS);
  if (hits.length >= RATE_LIMIT_MAX) {
    ipHits.set(ipKey, hits);
    return true;
  }
  hits.push(now);
  ipHits.set(ipKey, hits);
  if (ipHits.size > 1000) {
    for (const [k, arr] of ipHits) {
      if (arr.every((t) => now - t >= RATE_LIMIT_WINDOW_MS)) ipHits.delete(k);
    }
  }
  return false;
}

async function sha256Short(input: string): Promise<string> {
  const data = new TextEncoder().encode(input);
  const digest = await crypto.subtle.digest("SHA-256", data);
  return Array.from(new Uint8Array(digest))
    .slice(0, 8)
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

function makeReportCode(kind: string): string {
  const now = new Date();
  const stamp = [
    now.getUTCFullYear(),
    String(now.getUTCMonth() + 1).padStart(2, "0"),
    String(now.getUTCDate()).padStart(2, "0"),
    String(now.getUTCHours()).padStart(2, "0"),
    String(now.getUTCMinutes()).padStart(2, "0"),
  ].join("");
  const rand = crypto.randomUUID().slice(0, 6).toUpperCase();
  return `${kind === "bug" ? "BUG" : "SUG"}-${stamp}-${rand}`;
}

function hasZipMagic(bytes: Uint8Array): boolean {
  // Accept standard PK\x03\x04, empty archive PK\x05\x06, or spanned PK\x07\x08.
  return (
    bytes.length >= 4 &&
    bytes[0] === 0x50 &&
    bytes[1] === 0x4b &&
    (bytes[2] === 0x03 || bytes[2] === 0x05 || bytes[2] === 0x07) &&
    (bytes[3] === 0x04 || bytes[3] === 0x06 || bytes[3] === 0x08)
  );
}

interface DriveConfig {
  clientId: string;
  clientSecret: string;
  refreshToken: string;
  folderId: string;
}

function readDriveConfig(): DriveConfig | null {
  const clientId = Deno.env.get("GDRIVE_CLIENT_ID")?.trim() ?? "";
  const clientSecret = Deno.env.get("GDRIVE_CLIENT_SECRET")?.trim() ?? "";
  const refreshToken = Deno.env.get("GDRIVE_REFRESH_TOKEN")?.trim() ?? "";
  const folderId = Deno.env.get("GDRIVE_FOLDER_ID")?.trim() ?? "";
  if (!clientId || !clientSecret || !refreshToken || !folderId) return null;
  return { clientId, clientSecret, refreshToken, folderId };
}

async function fetchGoogleAccessToken(cfg: DriveConfig): Promise<string> {
  const resp = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      client_id: cfg.clientId,
      client_secret: cfg.clientSecret,
      refresh_token: cfg.refreshToken,
      grant_type: "refresh_token",
    }),
  });
  if (!resp.ok) {
    throw new Error(`Google OAuth token exchange failed (${resp.status})`);
  }
  const data = await resp.json() as { access_token?: string };
  if (!data.access_token) {
    throw new Error("Google OAuth response missing access_token");
  }
  return data.access_token;
}

function buildMultipartBody(
  metadata: Record<string, unknown>,
  contentType: string,
  fileBytes: Uint8Array,
): { body: Uint8Array; boundary: string } {
  const boundary = `lynx_${crypto.randomUUID().replace(/-/g, "")}`;
  const enc = new TextEncoder();
  const part1 = enc.encode(
    `--${boundary}\r\n` +
      `Content-Type: application/json; charset=UTF-8\r\n\r\n` +
      `${JSON.stringify(metadata)}\r\n` +
      `--${boundary}\r\n` +
      `Content-Type: ${contentType}\r\n\r\n`,
  );
  const closing = enc.encode(`\r\n--${boundary}--\r\n`);
  const body = new Uint8Array(part1.length + fileBytes.length + closing.length);
  body.set(part1, 0);
  body.set(fileBytes, part1.length);
  body.set(closing, part1.length + fileBytes.length);
  return { body, boundary };
}

async function uploadToGoogleDrive(
  accessToken: string,
  folderId: string,
  fileName: string,
  mimeType: string,
  fileBytes: Uint8Array,
): Promise<{ id: string; url: string }> {
  const safeName = fileName.replace(/[^A-Za-z0-9._\-]/g, "_").slice(0, 140);
  const metadata = { name: safeName, parents: [folderId] };
  const { body, boundary } = buildMultipartBody(metadata, mimeType, fileBytes);
  const resp = await fetch(
    "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,webViewLink",
    {
      method: "POST",
      headers: {
        Authorization: `Bearer ${accessToken}`,
        "Content-Type": `multipart/related; boundary=${boundary}`,
      },
      body,
    },
  );
  if (!resp.ok) {
    throw new Error(`Google Drive upload failed (${resp.status})`);
  }
  const uploaded = await resp.json() as { id?: string; webViewLink?: string };
  if (!uploaded.id) throw new Error("Google Drive upload response missing file id");
  return {
    id: uploaded.id,
    url: uploaded.webViewLink ?? `https://drive.google.com/file/d/${uploaded.id}/view`,
  };
}

async function sendTelegramSummary(params: {
  reportCode: string;
  kind: "bug" | "suggestion";
  category: string | null;
  title: string;
  description: string;
  appVersion: string;
  moduleVersion: string;
  socLabel: string;
  androidRelease: string;
  contact: string | null;
  zipSizeBytes: number | null;
  driveReportUrl: string | null;
  driveZipUrl: string | null;
}): Promise<boolean> {
  const botToken = Deno.env.get("TELEGRAM_BOT_TOKEN")?.trim() ?? "";
  const chatId = Deno.env.get("TELEGRAM_CHAT_ID")?.trim() ?? "";
  if (!botToken || !chatId) return false;

  const threadRaw = params.kind === "bug"
    ? Deno.env.get("TELEGRAM_THREAD_BUG_ID")?.trim()
    : Deno.env.get("TELEGRAM_THREAD_SUGGESTION_ID")?.trim();
  const threadId = threadRaw && /^\d+$/.test(threadRaw) ? Number(threadRaw) : undefined;

  const badge = params.kind === "bug" ? "🐞 BUG REPORT" : "💡 SARAN & IDE";
  const catSuffix = params.category ? ` · ${escapeHtml(params.category.toUpperCase())}` : "";
  const descPreview = escapeHtml(params.description.slice(0, 700)) +
    (params.description.length > 700 ? "…" : "");

  const lines: string[] = [
    `<b>${badge}${catSuffix}</b> · <code>${escapeHtml(params.reportCode)}</code>`,
    `<b>${escapeHtml(params.title)}</b>`,
    "",
    descPreview,
    "",
    `<b>App:</b> ${escapeHtml(params.appVersion || "—")} · <b>Modul:</b> ${escapeHtml(params.moduleVersion || "—")}`,
    `<b>Perangkat:</b> ${escapeHtml(params.socLabel || "—")} · Android ${escapeHtml(params.androidRelease || "—")}`,
  ];
  if (params.contact) {
    lines.push(`<b>Kontak:</b> ${escapeHtml(params.contact)}`);
  }
  if (params.driveReportUrl) {
    lines.push(`📄 <a href="${escapeHtml(params.driveReportUrl)}">Laporan Lengkap (JSON)</a>`);
  }
  if (params.driveZipUrl) {
    const mb = params.zipSizeBytes ? `${(params.zipSizeBytes / (1024 * 1024)).toFixed(2)} MB` : "";
    lines.push(`🗜 <a href="${escapeHtml(params.driveZipUrl)}">Paket Log &amp; Diagnostik (.zip${mb ? ` · ${mb}` : ""})</a>`);
  }

  const payload: Record<string, unknown> = {
    chat_id: chatId,
    text: lines.join("\n"),
    parse_mode: "HTML",
    disable_web_page_preview: true,
  };
  if (threadId !== undefined) payload.message_thread_id = threadId;

  const resp = await fetch(`https://api.telegram.org/bot${botToken}/sendMessage`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(payload),
  });
  return resp.ok;
}

Deno.serve(async (req: Request): Promise<Response> => {
  if (req.method === "OPTIONS") {
    return new Response(null, { status: 204, headers: CORS_HEADERS });
  }
  if (req.method !== "POST") {
    return jsonResponse({ ok: false, error: "Method not allowed" }, 405);
  }

  // Optional shared key check (defense-in-depth if configured in Edge Secrets).
  const expectedKey = Deno.env.get("LYNX_FEEDBACK_SHARED_SECRET")?.trim() ?? "";
  if (expectedKey) {
    const provided = req.headers.get("x-lynx-feedback-key")?.trim() ?? "";
    if (provided !== expectedKey) {
      return jsonResponse({ ok: false, error: "Unauthorized" }, 401);
    }
  }

  const ipRaw =
    req.headers.get("cf-connecting-ip") ??
    req.headers.get("x-forwarded-for")?.split(",")[0]?.trim() ??
    "unknown";
  const ipHash = await sha256Short(ipRaw);
  if (isRateLimited(ipHash)) {
    return jsonResponse(
      { ok: false, error: "Terlalu banyak pengiriman. Coba lagi dalam beberapa menit." },
      429,
    );
  }

  try {
    const contentType = (req.headers.get("content-type") ?? "").toLowerCase();
    let kindRaw = "";
    let categoryRaw = "";
    let titleRaw = "";
    let descRaw = "";
    let contactRaw = "";
    let appVersionRaw = "";
    let moduleVersionRaw = "";
    let socLabelRaw = "";
    let androidReleaseRaw = "";
    let deviceInfoRaw = "";
    let zipFile: File | null = null;

    if (contentType.includes("multipart/form-data")) {
      const form = await req.formData();
      kindRaw = String(form.get("kind") ?? "");
      categoryRaw = String(form.get("category") ?? "");
      titleRaw = String(form.get("title") ?? "");
      descRaw = String(form.get("description") ?? "");
      contactRaw = String(form.get("contact") ?? "");
      appVersionRaw = String(form.get("app_version") ?? "");
      moduleVersionRaw = String(form.get("module_version") ?? "");
      socLabelRaw = String(form.get("soc_label") ?? "");
      androidReleaseRaw = String(form.get("android_release") ?? "");
      deviceInfoRaw = String(form.get("device_info") ?? "");
      const maybeFile = form.get("diagnostic_zip");
      if (maybeFile instanceof File && maybeFile.size > 0) {
        zipFile = maybeFile;
      }
    } else if (contentType.includes("application/json")) {
      const body = await req.json() as Record<string, unknown>;
      kindRaw = String(body.kind ?? "");
      categoryRaw = String(body.category ?? "");
      titleRaw = String(body.title ?? "");
      descRaw = String(body.description ?? "");
      contactRaw = String(body.contact ?? "");
      appVersionRaw = String(body.app_version ?? "");
      moduleVersionRaw = String(body.module_version ?? "");
      socLabelRaw = String(body.soc_label ?? "");
      androidReleaseRaw = String(body.android_release ?? "");
      deviceInfoRaw = typeof body.device_info === "string"
        ? body.device_info
        : JSON.stringify(body.device_info ?? {});
    } else {
      return jsonResponse({ ok: false, error: "Unsupported Content-Type" }, 415);
    }

    const kind = kindRaw.trim().toLowerCase();
    if (kind !== "bug" && kind !== "suggestion") {
      return jsonResponse({ ok: false, error: "kind must be 'bug' or 'suggestion'" }, 400);
    }
    const allowedCategories = new Set(["battery", "performance", "hud", "thermal", "feature", "ui", "other"]);
    const categoryClean = categoryRaw.trim().toLowerCase();
    const category = allowedCategories.has(categoryClean) ? categoryClean : null;
    const title = scrubString(titleRaw, MAX_TITLE_LEN);
    const description = scrubString(descRaw, MAX_DESC_LEN);
    if (title.length < 3) {
      return jsonResponse({ ok: false, error: "Judul minimal 3 karakter" }, 400);
    }
    if (description.length < 1) {
      return jsonResponse({ ok: false, error: "Deskripsi tidak boleh kosong" }, 400);
    }

    const contact = scrubString(contactRaw, MAX_CONTACT_LEN) || null;
    const appVersion = scrubString(appVersionRaw, 64);
    const moduleVersion = scrubString(moduleVersionRaw, 64);
    const socLabel = scrubString(socLabelRaw, 120);
    const androidRelease = scrubString(androidReleaseRaw, 64);

    let deviceInfoObj: Record<string, unknown> = {};
    if (deviceInfoRaw.trim()) {
      if (deviceInfoRaw.length > MAX_DEVICE_INFO_BYTES) {
        return jsonResponse({ ok: false, error: "device_info exceeds 24 KB limit" }, 413);
      }
      try {
        const parsed = JSON.parse(deviceInfoRaw);
        if (parsed && typeof parsed === "object" && !Array.isArray(parsed)) {
          deviceInfoObj = scrubJsonValue(parsed) as Record<string, unknown>;
        } else {
          deviceInfoObj = { summary: scrubString(deviceInfoRaw, 1200) };
        }
      } catch {
        deviceInfoObj = { summary: scrubString(deviceInfoRaw, 1200) };
      }
    }

    let zipBytes: Uint8Array | null = null;
    let zipName: string | null = null;
    if (zipFile) {
      if (zipFile.size > MAX_ZIP_BYTES) {
        return jsonResponse({ ok: false, error: "Ukuran ZIP melebihi batas 15 MB" }, 413);
      }
      const rawBytes = new Uint8Array(await zipFile.arrayBuffer());
      if (!hasZipMagic(rawBytes)) {
        return jsonResponse({ ok: false, error: "Lampiran bukan arsip ZIP yang valid" }, 400);
      }
      zipBytes = rawBytes;
      zipName = zipFile.name.replace(/[^A-Za-z0-9._\-]/g, "_").slice(0, 120) || "diagnostic.zip";
    }

    const reportCode = makeReportCode(kind);
    const warnings: string[] = [];

    // 1. Archive to Google Drive (JSON report + optional ZIP)
    let driveReportId: string | null = null;
    let driveReportUrl: string | null = null;
    let driveZipId: string | null = null;
    let driveZipUrl: string | null = null;
    let driveUploaded = false;

    const driveCfg = readDriveConfig();
    if (driveCfg) {
      try {
        const accessToken = await fetchGoogleAccessToken(driveCfg);
        const reportPayload = {
          report_code: reportCode,
          kind,
          category,
          title,
          description,
          contact,
          app_version: appVersion,
          module_version: moduleVersion,
          soc_label: socLabel,
          android_release: androidRelease,
          device_info: deviceInfoObj,
          has_diagnostic_zip: zipBytes !== null,
          zip_filename: zipName,
          zip_size_bytes: zipBytes?.length ?? null,
          received_at_utc: new Date().toISOString(),
        };
        const reportBytes = new TextEncoder().encode(JSON.stringify(reportPayload, null, 2));
        const reportUp = await uploadToGoogleDrive(
          accessToken,
          driveCfg.folderId,
          `Lynx_${reportCode}.json`,
          "application/json",
          reportBytes,
        );
        driveReportId = reportUp.id;
        driveReportUrl = reportUp.url;
        driveUploaded = true;

        if (zipBytes) {
          const zipUp = await uploadToGoogleDrive(
            accessToken,
            driveCfg.folderId,
            `Lynx_${reportCode}_${zipName ?? "diag.zip"}`,
            "application/zip",
            zipBytes,
          );
          driveZipId = zipUp.id;
          driveZipUrl = zipUp.url;
        }
      } catch (err) {
        console.error("Drive archive error:", err instanceof Error ? err.message : String(err));
        warnings.push("Arsip Google Drive gagal; metadata tetap dicoba disimpan ke database.");
      }
    } else {
      warnings.push("Integrasi Google Drive belum dikonfigurasi pada Edge Secrets.");
    }

    // 2. Optional Telegram notification (never leaks bot token)
    let telegramSent = false;
    try {
      telegramSent = await sendTelegramSummary({
        reportCode,
        kind,
        category,
        title,
        description,
        appVersion,
        moduleVersion,
        socLabel,
        androidRelease,
        contact,
        zipSizeBytes: zipBytes?.length ?? null,
        driveReportUrl,
        driveZipUrl,
      });
    } catch (err) {
      console.error("Telegram notify error:", err instanceof Error ? err.message : String(err));
      warnings.push("Notifikasi Telegram gagal dikirim.");
    }

    // 3. Persist metadata row in Supabase Postgres
    let dbSaved = false;
    const supabaseUrl = Deno.env.get("SUPABASE_URL")?.trim() ?? "";
    const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")?.trim() ?? "";
    if (supabaseUrl && serviceKey) {
      try {
        const insertResp = await fetch(`${supabaseUrl}/rest/v1/lynx_feedback_reports`, {
          method: "POST",
          headers: {
            apikey: serviceKey,
            Authorization: `Bearer ${serviceKey}`,
            "Content-Type": "application/json",
            Prefer: "return=minimal",
          },
          body: JSON.stringify({
            report_code: reportCode,
            kind,
            category,
            title,
            description,
            contact,
            app_version: appVersion || null,
            module_version: moduleVersion || null,
            soc_label: socLabel || null,
            android_release: androidRelease || null,
            device_info: deviceInfoObj,
            has_diagnostic_zip: zipBytes !== null,
            zip_filename: zipName,
            zip_size_bytes: zipBytes?.length ?? null,
            drive_report_id: driveReportId,
            drive_report_url: driveReportUrl,
            drive_zip_id: driveZipId,
            drive_zip_url: driveZipUrl,
            telegram_sent: telegramSent,
            client_ip_hash: ipHash,
          }),
        });
        if (insertResp.ok) {
          dbSaved = true;
        } else {
          console.error("Supabase insert failed:", insertResp.status);
          warnings.push(`Penyimpanan database gagal (${insertResp.status}).`);
        }
      } catch (err) {
        console.error("Supabase insert error:", err instanceof Error ? err.message : String(err));
        warnings.push("Koneksi ke database Supabase gagal.");
      }
    } else {
      warnings.push("SUPABASE_URL atau SUPABASE_SERVICE_ROLE_KEY belum tersedia.");
    }

    const ok = dbSaved || driveUploaded || telegramSent;
    return jsonResponse(
      {
        ok,
        reportId: reportCode,
        dbSaved,
        driveUploaded,
        driveFileUrl: driveZipUrl ?? driveReportUrl,
        telegramSent,
        warnings,
      },
      ok ? 200 : 502,
    );
  } catch (err) {
    console.error("Unhandled lynx-feedback error:", err instanceof Error ? err.message : String(err));
    return jsonResponse({ ok: false, error: "Terjadi kesalahan saat memproses laporan." }, 500);
  }
});
