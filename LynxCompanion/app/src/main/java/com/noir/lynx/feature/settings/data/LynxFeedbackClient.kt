package com.noir.lynx.feature.settings.data

import com.noir.lynx.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

enum class FeedbackKind(val wireValue: String, val githubLabel: String) {
    BUG("bug", "bug"),
    SUGGESTION("suggestion", "enhancement")
}

data class FeedbackSubmissionPayload(
    val kind: FeedbackKind,
    val title: String,
    val description: String,
    val category: String = "",
    val contact: String = "",
    val appVersion: String = BuildConfig.VERSION_NAME,
    val moduleVersion: String = BuildConfig.MODULE_VERSION_NAME,
    val socLabel: String = "",
    val androidRelease: String = "",
    val includeSystemInfo: Boolean = true,
    val deviceInfoJson: JSONObject = JSONObject(),
    val diagnosticZip: File? = null
)

sealed interface FeedbackSubmitResult {
    data class Success(
        val reportId: String,
        val dbSaved: Boolean,
        val driveUploaded: Boolean,
        val driveFileUrl: String?,
        val telegramSent: Boolean,
        val warnings: List<String>
    ) : FeedbackSubmitResult

    data object NotConfigured : FeedbackSubmitResult

    data class Error(
        val message: String,
        val httpCode: Int? = null
    ) : FeedbackSubmitResult
}

/**
 * Pure HTTPS client for the `lynx-feedback` Supabase Edge Function plus
 * GitHub Issues URL builder, plain-text formatter, validator, and secret scrubber.
 * Zero secrets, bot tokens, or Google Drive credentials ever reside in the APK.
 */
object LynxFeedbackClient {

    const val GITHUB_PROFILE_URL = "https://github.com/Zy0x"
    const val GITHUB_ISSUES_NEW_URL = "https://github.com/Zy0x/Lynx/issues/new"
    const val TELEGRAM_SUPPORT_URL = "https://t.me/thuandmuda"
    const val DONATE_KOFI_URL = "https://ko-fi.com/zy0x_noir"
    const val DONATE_SAWERIA_URL = "https://saweria.co/zy0x"
    const val DONATE_PAYPAL_URL = "https://paypal.me/theamagenta"

    const val MAX_ZIP_BYTES = 15L * 1024L * 1024L
    const val MIN_TITLE_LEN = 3
    const val MAX_TITLE_LEN = 160
    const val MAX_DESC_LEN = 5000
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 60_000

    private val SECRET_VALUE_REGEX = Regex(
        """(Bearer\s+[A-Za-z0-9._\-+/=]+|\b\d{8,12}:[A-Za-z0-9_-]{30,}\b|AIza[0-9A-Za-z\-_]{30,}|ya29\.[0-9A-Za-z\-_]+|eyJ[A-Za-z0-9_\-]{16,}\.[A-Za-z0-9_\-]{16,}\.[A-Za-z0-9_\-]{10,})""",
        RegexOption.IGNORE_CASE
    )
    private val SENSITIVE_ASSIGN_REGEX = Regex(
        """(?i)\b(telegram_bot_token|bot_token|gdrive_client_secret|gdrive_refresh_token|service_role_key|service_role|api_key|apikey|access_token|refresh_token|client_secret|password|pin)\s*([:=])\s*("?)[^\s",;}\]]+\3"""
    )

    val configuredEdgeUrl: String
        get() = BuildConfig.FEEDBACK_EDGE_URL.trim()

    val isEdgeConfigured: Boolean
        get() = isValidHttpsEdgeUrl(configuredEdgeUrl)

    fun isValidHttpsEdgeUrl(rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return false
        return runCatching {
            val u = URL(trimmed)
            u.protocol.equals("https", ignoreCase = true) && !u.host.isNullOrBlank()
        }.getOrDefault(false)
    }

    fun redactSecrets(raw: String): String {
        if (raw.isEmpty()) return raw
        return raw
            .let { SECRET_VALUE_REGEX.replace(it, "[REDACTED]") }
            .let { SENSITIVE_ASSIGN_REGEX.replace(it) { m -> "${m.groupValues[1]}${m.groupValues[2]}${m.groupValues[3]}[REDACTED]${m.groupValues[3]}" } }
    }

    /**
     * Returns an error key ("title_short" | "desc_empty" | "zip_too_large") or null if valid.
     */
    fun validateInput(title: String, description: String, zipSizeBytes: Long = 0L): String? {
        if (title.trim().length < MIN_TITLE_LEN) return "title_short"
        if (description.trim().isEmpty()) return "desc_empty"
        if (zipSizeBytes > MAX_ZIP_BYTES) return "zip_too_large"
        return null
    }

    fun buildDeviceSummaryObject(
        appVersion: String,
        moduleVersion: String,
        socLabel: String,
        androidRelease: String,
        selinux: String,
        rootManager: String,
        daemonRunning: Boolean,
        isSpoofed: Boolean,
        activeProfile: String
    ): JSONObject = JSONObject().apply {
        put("app", "Lynx")
        put("app_version", appVersion)
        put("module_version", moduleVersion)
        put("soc", socLabel)
        put("android", androidRelease)
        put("selinux", selinux)
        put("root_manager", rootManager)
        put("daemon_running", daemonRunning)
        put("soc_spoofed", isSpoofed)
        put("active_profile", activeProfile)
    }

    fun buildPrefixTag(
        kind: FeedbackKind,
        categoryLabel: String? = null,
        english: Boolean = false
    ): String {
        val base = when {
            kind == FeedbackKind.BUG && english -> "BUG REPORT"
            kind == FeedbackKind.BUG -> "LAPORAN BUG"
            english -> "IDEA"
            else -> "SARAN & IDE"
        }
        val cleanCat = categoryLabel?.trim().orEmpty()
        return if (cleanCat.isNotEmpty()) "[$base · $cleanCat]" else "[$base]"
    }

    fun formatPlainReport(
        kind: FeedbackKind,
        title: String,
        description: String,
        systemSummary: String,
        zipFileName: String? = null,
        includeSystemInfo: Boolean = true,
        categoryLabel: String? = null,
        english: Boolean = false
    ): String = buildString {
        appendLine(buildPrefixTag(kind, categoryLabel, english))
        val titleLbl = if (english) "Title" else "Judul"
        appendLine("$titleLbl: ${redactSecrets(title.trim())}")
        appendLine()
        appendLine(redactSecrets(description.trim()))
        if (includeSystemInfo && systemSummary.isNotBlank()) {
            appendLine()
            appendLine(if (english) "--- Device Info ---" else "--- Info Sistem ---")
            appendLine(redactSecrets(systemSummary.trim()))
        }
        if (!zipFileName.isNullOrBlank()) {
            appendLine()
            appendLine(
                if (english) "Diagnostic ZIP: $zipFileName (attach manually if sending outside the app)"
                else "Lampiran ZIP: $zipFileName (lampirkan manual jika mengirim di luar aplikasi)"
            )
        }
    }.trim()

    fun buildGitHubIssueUrl(
        kind: FeedbackKind,
        title: String,
        description: String,
        systemSummary: String,
        zipFileName: String? = null,
        includeSystemInfo: Boolean = true,
        categoryLabel: String? = null,
        english: Boolean = false
    ): String {
        val tagPrefix = buildPrefixTag(kind, categoryLabel, english)
        val cleanTitle = "$tagPrefix ${redactSecrets(title.trim())}".take(MAX_TITLE_LEN)
        val rawBody = buildString {
            appendLine(
                when {
                    kind == FeedbackKind.BUG && english -> "### Bug Description"
                    kind == FeedbackKind.BUG -> "### Deskripsi Bug"
                    english -> "### Suggestion / Feature Idea"
                    else -> "### Saran & Ide Fitur"
                }
            )
            appendLine(redactSecrets(description.trim()).take(2200))
            if (includeSystemInfo && systemSummary.isNotBlank()) {
                appendLine()
                appendLine(if (english) "### Device Info (Non-Personal)" else "### Info Sistem (Non-Pribadi)")
                appendLine("```")
                appendLine(redactSecrets(systemSummary.trim()).take(1200))
                appendLine("```")
            }
            if (!zipFileName.isNullOrBlank()) {
                appendLine()
                appendLine(
                    if (english) "> Attach local diagnostic archive manually: `$zipFileName`"
                    else "> Lampirkan file diagnostik secara manual: `$zipFileName`"
                )
            }
        }.trim()
        val encTitle = URLEncoder.encode(cleanTitle, Charsets.UTF_8.name())
        val encBody = URLEncoder.encode(rawBody, Charsets.UTF_8.name())
        val encLabel = URLEncoder.encode(kind.githubLabel, Charsets.UTF_8.name())
        return "$GITHUB_ISSUES_NEW_URL?labels=$encLabel&title=$encTitle&body=$encBody"
    }

    suspend fun submitToEdge(
        payload: FeedbackSubmissionPayload,
        edgeUrl: String = configuredEdgeUrl,
        anonKey: String = BuildConfig.FEEDBACK_ANON_KEY.trim()
    ): FeedbackSubmitResult = withContext(Dispatchers.IO) {
        if (!isValidHttpsEdgeUrl(edgeUrl)) {
            return@withContext FeedbackSubmitResult.NotConfigured
        }
        val zip = payload.diagnosticZip?.takeIf { it.exists() && it.isFile && it.length() > 0L }
        val validationErr = validateInput(payload.title, payload.description, zip?.length() ?: 0L)
        if (validationErr != null) {
            return@withContext FeedbackSubmitResult.Error(validationErr)
        }

        val boundary = "----LynxBoundary${UUID.randomUUID().toString().replace("-", "")}"
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(edgeUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                useCaches = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setChunkedStreamingMode(0)
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                setRequestProperty("Accept", "application/json")
                if (anonKey.isNotBlank()) {
                    setRequestProperty("apikey", anonKey)
                    setRequestProperty("Authorization", "Bearer $anonKey")
                }
            }

            DataOutputStream(BufferedOutputStream(conn.outputStream)).use { out ->
                fun writeField(name: String, value: String) {
                    out.write("--$boundary\r\n".toByteArray(Charsets.UTF_8))
                    out.write("Content-Disposition: form-data; name=\"$name\"\r\n".toByteArray(Charsets.UTF_8))
                    out.write("Content-Type: text/plain; charset=UTF-8\r\n\r\n".toByteArray(Charsets.UTF_8))
                    out.write(value.toByteArray(Charsets.UTF_8))
                    out.write("\r\n".toByteArray(Charsets.UTF_8))
                }

                writeField("kind", payload.kind.wireValue)
                if (payload.category.isNotBlank()) {
                    writeField("category", redactSecrets(payload.category.trim()).take(32))
                }
                writeField("title", redactSecrets(payload.title.trim()).take(MAX_TITLE_LEN))
                writeField("description", redactSecrets(payload.description.trim()).take(MAX_DESC_LEN))
                if (payload.contact.isNotBlank()) {
                    writeField("contact", redactSecrets(payload.contact.trim()).take(160))
                }
                writeField("app_version", payload.appVersion)
                writeField("module_version", payload.moduleVersion)
                writeField("soc_label", payload.socLabel)
                writeField("android_release", payload.androidRelease)
                if (payload.includeSystemInfo) {
                    writeField("device_info", redactSecrets(payload.deviceInfoJson.toString()))
                }

                if (zip != null) {
                    val safeName = zip.name.replace(Regex("[^A-Za-z0-9._\\-]"), "_").take(120)
                    out.write("--$boundary\r\n".toByteArray(Charsets.UTF_8))
                    out.write("Content-Disposition: form-data; name=\"diagnostic_zip\"; filename=\"$safeName\"\r\n".toByteArray(Charsets.UTF_8))
                    out.write("Content-Type: application/zip\r\n\r\n".toByteArray(Charsets.UTF_8))
                    FileInputStream(zip).use { fis ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val read = fis.read(buf)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                        }
                    }
                    out.write("\r\n".toByteArray(Charsets.UTF_8))
                }

                out.write("--$boundary--\r\n".toByteArray(Charsets.UTF_8))
                out.flush()
            }

            val code = conn.responseCode
            val rawResp = runCatching {
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            }.getOrDefault("")

            val json = runCatching { JSONObject(rawResp) }.getOrNull()
            if (code in 200..299 && json?.optBoolean("ok", false) == true) {
                val warningsArr = json.optJSONArray("warnings")
                val warnings = buildList {
                    if (warningsArr != null) {
                        for (i in 0 until warningsArr.length()) {
                            val w = warningsArr.optString(i).trim()
                            if (w.isNotEmpty()) add(w)
                        }
                    }
                }
                FeedbackSubmitResult.Success(
                    reportId = json.optString("reportId", "OK"),
                    dbSaved = json.optBoolean("dbSaved", false),
                    driveUploaded = json.optBoolean("driveUploaded", false),
                    driveFileUrl = json.optString("driveFileUrl").takeIf { it.isNotBlank() && it != "null" },
                    telegramSent = json.optBoolean("telegramSent", false),
                    warnings = warnings
                )
            } else {
                val errMsg = json?.optString("error")?.takeIf { it.isNotBlank() }
                    ?: rawResp.take(180).ifBlank { "HTTP $code" }
                FeedbackSubmitResult.Error(errMsg, httpCode = code)
            }
        } catch (t: Throwable) {
            FeedbackSubmitResult.Error(t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName)
        } finally {
            conn?.disconnect()
        }
    }
}
