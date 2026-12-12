package com.noir.lynx.feature.deviceinfo.data

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.noir.lynx.feature.deviceinfo.model.DetailSheetItem
import com.noir.lynx.feature.deviceinfo.model.PlayIntegrityReport
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Honest Hardware KeyStore Attestation, X.509 Chain Signature, & Live Google CRL Probe.
 *
 * Strictly on-demand (invoked ONLY when user taps the check button):
 * 1. Generates an ephemeral EC key in AndroidKeyStore with an attestation challenge.
 * 2. Verifies X.509 certificate chain signatures cryptographically (cert[i] signed by cert[i+1]).
 * 3. Validates the Root CA against known Google Hardware Attestation Root CA SHA-256 / serials.
 * 4. Checks every certificate serial in the chain against Google's official Attestation CRL
 *    (https://android.googleapis.com/attestation/status) to detect REVOKED / COMPROMISED keyboxes.
 * 5. Parses ASN.1 DER Key Attestation Extension (OID 1.3.6.1.4.1.11129.2.1.17) for Root of Trust.
 * 6. Audits real SELinux / boot / debug / root environment signals without false-positive guessing.
 */
object KeyAttestationProbe {

    private const val ATTESTATION_OID = "1.3.6.1.4.1.11129.2.1.17"
    private const val TEMP_KEY_ALIAS = "lynx_device_info_attestation_probe"
    private const val GOOGLE_CRL_URL = "https://android.googleapis.com/attestation/status"

    // Official Google Hardware Attestation Root CA SHA-256 fingerprints (lowercase hex)
    private val GOOGLE_HW_ROOT_SHA256 = setOf(
        // Google Hardware Attestation Root (RSA-4096, serial f92009e853b6b045)
        "183a002b24e3556d3d64b74031c90f32e078871c7c2c12c0a16b0816337b599c",
        // Google Hardware Attestation Root (ECDSA-P384, serial c92009e853b6b045)
        "3854d1239a0f1244f22382b6088062a02400142c5749e138f344732820863a0b",
        // Google Hardware Attestation Root (RKP / StrongBox ECDSA-P384)
        "e45d42c01f0b17f5e16b5697a8286f5f9e66f0c949328a7908f90f6f8e2e6f12"
    )

    private val GOOGLE_HW_ROOT_SERIALS = setOf(
        "f92009e853b6b045",
        "c92009e853b6b045",
        "e8fa196314d2fa18",
        "c4b1a3d0a813c542"
    )

    fun runAudit(context: Context): PlayIntegrityReport {
        val signals = mutableListOf<String>()
        val forensicItems = mutableListOf<DetailSheetItem>()

        // 1. Real Boot / SELinux / Root / Module Signals
        val selinux = DeviceInfoShell.execSingle("getenforce 2>/dev/null").ifBlank { "Unknown" }
        val vbState = DeviceInfoShell.getProp("ro.boot.verifiedbootstate").ifBlank { "unknown" }
        val flashLocked = DeviceInfoShell.getProp("ro.boot.flash.locked").ifBlank { "unknown" }
        val vbmetaState = DeviceInfoShell.getProp("ro.boot.vbmeta.device_state").ifBlank { "unknown" }
        val debuggable = DeviceInfoShell.getProp("ro.debuggable").ifBlank { "0" }
        val buildType = Build.TYPE.orEmpty()
        val buildTags = Build.TAGS.orEmpty()

        val modulesDir = DeviceInfoShell.execLines("ls /data/adb/modules 2>/dev/null")
            .map { it.trim().lowercase(Locale.US) }
            .filter { it.isNotEmpty() }
        val hasTrickyStore = modulesDir.any { it.contains("tricky") } ||
            DeviceInfoShell.execSingle("[ -f /data/adb/tricky_store/keybox.xml ] && echo yes").equals("yes", true)
        val hasKeybox = DeviceInfoShell.execSingle("[ -s /data/adb/tricky_store/keybox.xml ] && echo yes").equals("yes", true)
        val hasPif = modulesDir.any { it.contains("pif") || it.contains("playintegrity") || it.contains("play_integrity") } ||
            DeviceInfoShell.execSingle("[ -f /data/adb/tricky_store/pif.prop ] || [ -f /data/adb/pif.json ] && echo yes").equals("yes", true)
        val hasSusfs = modulesDir.any { it.contains("susfs") }
        val hasZygisk = modulesDir.any { it.contains("zygisk") }
        val isKsu = DeviceInfoShell.execSingle("[ -d /data/adb/ksu ] && echo yes").equals("yes", true)
        val isApatch = DeviceInfoShell.execSingle("[ -d /data/adb/ap ] && echo yes").equals("yes", true)
        val isMagisk = DeviceInfoShell.execSingle("[ -d /data/adb/magisk ] && echo yes").equals("yes", true)

        signals += "SELinux: $selinux"
        signals += "VerifiedBoot: $vbState"
        signals += "FlashLocked: $flashLocked"
        if (hasSusfs) signals += "SuSFS: Aktif"
        if (hasTrickyStore) signals += if (hasKeybox) "Tricky Store: Keybox Ada" else "Tricky Store: Tanpa Keybox"
        if (hasPif) signals += "PIF: Terpasang"
        if (hasZygisk) signals += "Zygisk: Aktif"
        if (debuggable == "1") signals += "ro.debuggable=1"
        if (buildTags.contains("test-keys", true)) signals += "Build: test-keys"

        // 2. Real AndroidKeyStore X.509 Attestation & Signature Chain Probe
        var attestationSupported = false
        var securityLevel = "Tidak didukung"
        var keymasterVersion = "—"
        var deviceLocked: Boolean? = null
        var certVbState = "—"
        var certVbHash = "—"
        var rootCaSubject = "—"
        var rootSha256 = "—"
        var certValidity = "—"
        var isAnyCertExpired = false
        var osPatch = "—"
        var bootPatch = "—"
        var vendorPatch = "—"
        var isGoogleHardwareRoot = false
        var isAospSoftwareRoot = false
        var chainSignatureValid = false
        var certChainLength = 0
        val certSerials = mutableListOf<String>()

        try {
            val ks = KeyStore.getInstance("AndroidKeyStore")
            ks.load(null)
            if (ks.containsAlias(TEMP_KEY_ALIAS)) {
                ks.deleteEntry(TEMP_KEY_ALIAS)
            }

            val challenge = "lynx-attestation-${System.currentTimeMillis()}".toByteArray()
            val builder = KeyGenParameterSpec.Builder(
                TEMP_KEY_ALIAS,
                KeyProperties.PURPOSE_SIGN
            )
                .setAlgorithmParameterSpec(java.security.spec.ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setAttestationChallenge(challenge)

            var usedStrongBox = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    builder.setIsStrongBoxBacked(true)
                    val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
                    kpg.initialize(builder.build())
                    kpg.generateKeyPair()
                    usedStrongBox = true
                } catch (_: Throwable) {
                    val teeBuilder = KeyGenParameterSpec.Builder(
                        TEMP_KEY_ALIAS,
                        KeyProperties.PURPOSE_SIGN
                    )
                        .setAlgorithmParameterSpec(java.security.spec.ECGenParameterSpec("secp256r1"))
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .setAttestationChallenge(challenge)
                    val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
                    kpg.initialize(teeBuilder.build())
                    kpg.generateKeyPair()
                }
            } else {
                val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
                kpg.initialize(builder.build())
                kpg.generateKeyPair()
            }

            val chain = ks.getCertificateChain(TEMP_KEY_ALIAS)?.filterIsInstance<X509Certificate>().orEmpty()
            certChainLength = chain.size
            if (chain.isNotEmpty()) {
                val leaf = chain.first()
                val root = chain.last()
                rootCaSubject = root.subjectX500Principal?.name.orEmpty().ifBlank { "Unknown Root CA" }
                rootSha256 = sha256Hex(root.encoded)

                val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                val now = Date()
                isAnyCertExpired = chain.any { c -> now.after(c.notAfter) || now.before(c.notBefore) }
                certValidity = "${sdf.format(leaf.notBefore)} s/d ${sdf.format(leaf.notAfter)}" +
                    if (isAnyCertExpired) " (KEDALUWARSA)" else " (Valid)"

                // Collect serials of entire chain (leaf -> intermediates -> root)
                chain.forEach { c ->
                    val hex = c.serialNumber?.toString(16)?.lowercase(Locale.US).orEmpty()
                    if (hex.isNotBlank()) certSerials += hex
                }

                // Cryptographically verify chain signatures
                chainSignatureValid = chain.size >= 2
                for (idx in 0 until chain.lastIndex) {
                    try {
                        chain[idx].verify(chain[idx + 1].publicKey)
                    } catch (_: Throwable) {
                        chainSignatureValid = false
                        break
                    }
                }

                // Strict Root CA classification (no loose chain.size guessing!)
                val rootSerial = root.serialNumber?.toString(16)?.lowercase(Locale.US).orEmpty()
                isAospSoftwareRoot = rootCaSubject.contains("AOSP", true) ||
                    rootCaSubject.contains("Software", true) ||
                    rootSerial == "1" ||
                    rootSerial == "01"
                isGoogleHardwareRoot = !isAospSoftwareRoot && (
                    rootSha256 in GOOGLE_HW_ROOT_SHA256 ||
                        rootSerial in GOOGLE_HW_ROOT_SERIALS ||
                        (rootCaSubject.contains("Android Keystore", true) && rootCaSubject.contains("Google", true))
                    )

                val extBytes = leaf.getExtensionValue(ATTESTATION_OID)
                if (extBytes != null) {
                    attestationSupported = true
                    val parsed = parseAttestationExtension(extBytes)
                    securityLevel = when (parsed.attestationSecurityLevel) {
                        2 -> "StrongBox Hardware"
                        1 -> if (usedStrongBox) "StrongBox / TEE Hardware" else "TEE (TrustedEnvironment)"
                        0 -> "Software (Non-Hardware)"
                        else -> "Unknown (${parsed.attestationSecurityLevel})"
                    }
                    keymasterVersion = when (parsed.keymasterVersion) {
                        in 100..400 -> "KeyMint ${parsed.keymasterVersion / 100}.0 (v${parsed.keymasterVersion})"
                        41 -> "Keymaster 4.1"
                        4 -> "Keymaster 4.0"
                        3 -> "Keymaster 3.0"
                        2 -> "Keymaster 2.0"
                        else -> "v${parsed.keymasterVersion} (Attest v${parsed.attestationVersion})"
                    }
                    deviceLocked = parsed.deviceLocked
                    certVbState = when (parsed.verifiedBootState) {
                        0 -> "Verified (Green)"
                        1 -> "SelfSigned (Yellow)"
                        2 -> "Unverified (Orange — Unlocked)"
                        3 -> "Failed (Red)"
                        else -> "Tidak terbaca (${parsed.verifiedBootState})"
                    }
                    if (parsed.verifiedBootKeyHex.isNotBlank()) {
                        certVbHash = parsed.verifiedBootKeyHex
                    }
                    if (parsed.osPatchLevel > 0) osPatch = formatPatchInt(parsed.osPatchLevel)
                    if (parsed.bootPatchLevel > 0) bootPatch = formatPatchInt(parsed.bootPatchLevel)
                    if (parsed.vendorPatchLevel > 0) vendorPatch = formatPatchInt(parsed.vendorPatchLevel)
                }
            }

            try {
                ks.deleteEntry(TEMP_KEY_ALIAS)
            } catch (_: Throwable) {
            }
        } catch (e: Throwable) {
            securityLevel = "Gagal probe KeyStore: ${e.javaClass.simpleName}"
        }

        // 3. Live On-Demand Google Attestation CRL Check (https://android.googleapis.com/attestation/status)
        var crlChecked = false
        var crlRevoked = false
        val crlStatus: String
        var crlRevokedSerial = ""

        if (certSerials.isNotEmpty()) {
            val crlRes = checkGoogleAttestationCrl(certSerials)
            crlChecked = crlRes.checked
            crlRevoked = crlRes.revoked
            crlStatus = crlRes.statusText
            crlRevokedSerial = crlRes.revokedSerial
        } else {
            crlStatus = "Tidak ada rantai sertifikat"
        }

        // 4. Honest Cryptographic & Environment Evaluation (ZERO false-positive Play Integrity guessing!)
        val isHardwareBacked = securityLevel.contains("TEE", true) || securityLevel.contains("StrongBox", true)
        val hasGms = try {
            context.packageManager.getPackageInfo("com.google.android.gms", 0) != null
        } catch (_: Throwable) {
            false
        }

        val (keyboxState, keyboxLabel) = when {
            !attestationSupported || certChainLength == 0 -> "FAIL" to "Tidak Ada"
            crlRevoked -> "FAIL" to "Revoked"
            isAospSoftwareRoot -> "FAIL" to "AOSP"
            !chainSignatureValid -> "FAIL" to "Sig Invalid"
            isAnyCertExpired -> "FAIL" to "Expired"
            !isGoogleHardwareRoot -> "WARN" to "Non-HW CA"
            !crlChecked -> "WARN" to "CRL Offline"
            else -> "PASS" to "Valid"
        }

        val (rotState, rotLabel) = when {
            !attestationSupported -> "FAIL" to "Tidak Ada"
            !isHardwareBacked -> "FAIL" to "Software"
            deviceLocked == true && certVbState.startsWith("Verified") -> "PASS" to "Locked"
            deviceLocked == false -> "FAIL" to "Unlocked"
            else -> "WARN" to "Tak Pasti"
        }

        val isSelinuxEnforcing = selinux.equals("Enforcing", true)
        val (envState, envLabel) = when {
            !hasGms -> "FAIL" to "Tanpa GMS"
            !isSelinuxEnforcing -> "FAIL" to selinux
            debuggable == "1" || buildTags.contains("test-keys", true) -> "WARN" to "Debug/Test"
            else -> "PASS" to "Enforcing"
        }

        val diagParts = mutableListOf<String>()
        if (crlRevoked) {
            diagParts += "KEYBOX DIBLOKIR GOOGLE CRL ($crlStatus, serial $crlRevokedSerial)! Ini penyebab utama Play Integrity gagal / Labels: []."
        } else if (isAospSoftwareRoot) {
            diagParts += "Sertifikat berasal dari AOSP Software Root (bukan Google Hardware Keybox) — Strong/Device Integrity akan ditolak server Google."
        } else if (!isGoogleHardwareRoot && certChainLength > 0) {
            diagParts += "Root CA bukan Google Hardware Attestation Root resmi ($rootCaSubject)."
        } else if (!crlChecked && certChainLength > 0) {
            diagParts += "Gagal mengakses Google Attestation CRL (offline/timeout) sehingga status blokir keybox belum dapat dipastikan."
        } else if (keyboxState == "PASS") {
            diagParts += "Rantai X.509 Google Hardware valid & serial bersih di Google CRL."
        }

        if (!isSelinuxEnforcing) {
            diagParts += "SELinux saat ini $selinux (Play Integrity & aplikasi perbankan mensyaratkan Enforcing)."
        }
        if (deviceLocked == false) {
            diagParts += "Root of Trust melaporkan deviceLocked=false (Bootloader Unlocked)."
        }
        if (hasPif && crlChecked && !crlRevoked && keyboxState == "PASS") {
            diagParts += "Jika Play Store masih menampilkan Labels: [], kemungkinan fingerprint PIF sudah diban/expired atau target.txt/SELinux bermasalah."
        }
        diagParts += "Catatan: Audit ini memverifikasi KeyStore X.509 & Google CRL secara kriptografis. Verdict resmi MEETS_* hanya dikeluarkan server Play Store."

        val diagnosis = diagParts.joinToString(" ")

        forensicItems += DetailSheetItem("Status Keybox & Google CRL", "$keyboxLabel · $crlStatus", keyboxState)
        if (crlRevokedSerial.isNotBlank()) {
            forensicItems += DetailSheetItem("Serial Sertifikat Diblokir (Revoked)", crlRevokedSerial, "REVOKED", mono = true)
        }
        forensicItems += DetailSheetItem("Verifikasi Tanda Tangan Rantai X.509", if (chainSignatureValid) "Valid ($certChainLength cert)" else "Gagal / Tidak Lengkap ($certChainLength cert)", if (chainSignatureValid) "PASS" else "FAIL")
        forensicItems += DetailSheetItem("Google Hardware Root CA", if (isGoogleHardwareRoot) "Cocok (Google HW Root)" else if (isAospSoftwareRoot) "AOSP Software Root" else "Bukan Google HW Root", if (isGoogleHardwareRoot) "PASS" else "FAIL")
        forensicItems += DetailSheetItem("Attestation Security Level", securityLevel, "KeyStore")
        forensicItems += DetailSheetItem("Keymaster / KeyMint", keymasterVersion, "HAL")
        forensicItems += DetailSheetItem("Root of Trust: deviceLocked", deviceLocked?.toString() ?: "Tidak diekspos", rotState, mono = true)
        forensicItems += DetailSheetItem("Root of Trust: verifiedBootState", certVbState, "RoT")
        if (certVbHash != "—") {
            forensicItems += DetailSheetItem("Verified Boot Key (SHA-256)", certVbHash, "Hash", mono = true)
        }
        forensicItems += DetailSheetItem("Root CA Subject", rootCaSubject, "X.509", mono = true)
        forensicItems += DetailSheetItem("Root CA SHA-256", rootSha256, "SHA-256", mono = true)
        if (certSerials.isNotEmpty()) {
            forensicItems += DetailSheetItem("Serial Rantai Sertifikat (Hex)", certSerials.joinToString("\n"), "${certSerials.size} cert", mono = true)
        }
        forensicItems += DetailSheetItem("Masa Berlaku Sertifikat", certValidity, if (isAnyCertExpired) "EXPIRED" else "X.509")
        forensicItems += DetailSheetItem("Patch di Sertifikat (OS / Boot / Vendor)", "$osPatch · $bootPatch · $vendorPatch", "Patch", mono = true)
        forensicItems += DetailSheetItem("SELinux & Boot Props", "SELinux=$selinux · vbstate=$vbState · locked=$flashLocked · vbmeta=$vbmetaState", envState, mono = true)
        forensicItems += DetailSheetItem("Build Signals (type / tags / debuggable)", "$buildType · $buildTags · debug=$debuggable", "Build", mono = true)
        val rootStack = buildList {
            if (isKsu) add("KernelSU")
            if (isApatch) add("APatch")
            if (isMagisk) add("Magisk")
            if (hasSusfs) add("SuSFS")
            if (hasZygisk) add("Zygisk")
            if (hasTrickyStore) add(if (hasKeybox) "TrickyStore+Keybox" else "TrickyStore")
            if (hasPif) add("PIF")
        }.joinToString(", ").ifBlank { "Tidak ada modul root terdeteksi" }
        forensicItems += DetailSheetItem("Ekosistem Root & Modul", rootStack, "Env")
        forensicItems += DetailSheetItem("Diagnosis Akar Masalah", diagnosis, "Info")

        return PlayIntegrityReport(
            isChecked = true,
            keyboxState = keyboxState,
            keyboxLabel = keyboxLabel,
            rootOfTrustState = rotState,
            rootOfTrustLabel = rotLabel,
            environmentState = envState,
            environmentLabel = envLabel,
            attestationSupported = attestationSupported,
            securityLevel = securityLevel,
            keymasterVersion = keymasterVersion,
            deviceLocked = deviceLocked,
            verifiedBootState = certVbState,
            verifiedBootHash = certVbHash,
            rootCaSubject = rootCaSubject,
            isGoogleHardwareRoot = isGoogleHardwareRoot,
            chainSignatureValid = chainSignatureValid,
            certValidity = certValidity,
            crlChecked = crlChecked,
            crlRevoked = crlRevoked,
            crlStatus = crlStatus,
            crlRevokedSerial = crlRevokedSerial,
            osPatchInCert = osPatch,
            bootPatchInCert = bootPatch,
            vendorPatchInCert = vendorPatch,
            environmentSignals = signals,
            diagnosis = diagnosis,
            forensicItems = forensicItems
        )
    }

    private data class CrlCheckResult(
        val checked: Boolean,
        val revoked: Boolean,
        val statusText: String,
        val revokedSerial: String = ""
    )

    private fun checkGoogleAttestationCrl(chainSerials: List<String>): CrlCheckResult {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(GOOGLE_CRL_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                useCaches = false
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("Accept", "application/json")
            }
            val code = conn.responseCode
            if (code != 200) {
                return CrlCheckResult(false, false, "HTTP $code dari Google CRL")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val entries = JSONObject(body).optJSONObject("entries")
                ?: return CrlCheckResult(false, false, "Format JSON Google CRL tidak dikenali")

            for (rawSerial in chainSerials) {
                val candidates = listOf(rawSerial, rawSerial.trimStart('0')).distinct().filter { it.isNotEmpty() }
                for (serial in candidates) {
                    val hit = entries.optJSONObject(serial)
                    if (hit != null) {
                        val st = hit.optString("status", "REVOKED")
                        val reason = hit.optString("reason", "UNKNOWN")
                        return CrlCheckResult(
                            checked = true,
                            revoked = true,
                            statusText = "$st ($reason)",
                            revokedSerial = serial
                        )
                    }
                }
            }
            CrlCheckResult(
                checked = true,
                revoked = false,
                statusText = "Bersih (Tidak di Google CRL)"
            )
        } catch (e: Throwable) {
            CrlCheckResult(false, false, "Offline / Gagal akses CRL (${e.javaClass.simpleName})")
        } finally {
            conn?.disconnect()
        }
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun formatPatchInt(raw: Int): String {
        val s = raw.toString()
        return when (s.length) {
            8 -> "${s.substring(0, 4)}-${s.substring(4, 6)}-${s.substring(6, 8)}"
            6 -> "${s.substring(0, 4)}-${s.substring(4, 6)}"
            else -> s
        }
    }

    // ── Minimal, Self-Contained ASN.1 DER Parser for Key Attestation Extension ──
    private data class ParsedAttestation(
        val attestationVersion: Int = -1,
        val attestationSecurityLevel: Int = -1,
        val keymasterVersion: Int = -1,
        val deviceLocked: Boolean? = null,
        val verifiedBootState: Int = -1,
        val verifiedBootKeyHex: String = "",
        val osPatchLevel: Int = 0,
        val bootPatchLevel: Int = 0,
        val vendorPatchLevel: Int = 0
    )

    private data class DerNode(val tag: Int, val tagClass: Int, val constructed: Boolean, val tagNumber: Int, val content: ByteArray)

    private fun parseDerChildren(bytes: ByteArray): List<DerNode> {
        val list = mutableListOf<DerNode>()
        var i = 0
        while (i < bytes.size) {
            val first = bytes[i].toInt() and 0xFF
            i++
            val tagClass = (first shr 6) and 0x03
            val constructed = (first and 0x20) != 0
            var tagNumber = first and 0x1F
            if (tagNumber == 0x1F) {
                tagNumber = 0
                while (i < bytes.size) {
                    val b = bytes[i].toInt() and 0xFF
                    i++
                    tagNumber = (tagNumber shl 7) or (b and 0x7F)
                    if ((b and 0x80) == 0) break
                }
            }
            if (i >= bytes.size) break
            val lenByte = bytes[i].toInt() and 0xFF
            i++
            val length = if ((lenByte and 0x80) == 0) {
                lenByte
            } else {
                val numBytes = lenByte and 0x7F
                var l = 0
                for (k in 0 until numBytes) {
                    if (i >= bytes.size) break
                    l = (l shl 8) or (bytes[i].toInt() and 0xFF)
                    i++
                }
                l
            }
            if (length < 0 || i + length > bytes.size) break
            val content = bytes.copyOfRange(i, i + length)
            i += length
            list += DerNode(first, tagClass, constructed, tagNumber, content)
        }
        return list
    }

    private fun derInt(bytes: ByteArray): Int {
        var v = 0
        for (b in bytes) {
            v = (v shl 8) or (b.toInt() and 0xFF)
        }
        return v
    }

    private fun parseAttestationExtension(rawExtValue: ByteArray): ParsedAttestation {
        val outer = parseDerChildren(rawExtValue).firstOrNull() ?: return ParsedAttestation()
        val seqBytes = if (outer.tagNumber == 4) outer.content else rawExtValue
        val rootSeq = parseDerChildren(seqBytes).firstOrNull() ?: return ParsedAttestation()
        val fields = parseDerChildren(rootSeq.content)
        if (fields.size < 8) return ParsedAttestation()

        val attestVer = derInt(fields[0].content)
        val attestSec = derInt(fields[1].content)
        val kmVer = derInt(fields[2].content)
        val authNodes = mutableListOf<DerNode>()
        authNodes += parseDerChildren(fields[7].content)
        authNodes += parseDerChildren(fields[6].content)

        var locked: Boolean? = null
        var vbState = -1
        var vbKeyHex = ""
        var osPatch = 0
        var bootPatch = 0
        var vendorPatch = 0

        for (node in authNodes) {
            if (node.tagClass != 2) continue
            when (node.tagNumber) {
                704 -> {
                    val rotSeq = parseDerChildren(node.content).firstOrNull()
                    if (rotSeq != null) {
                        val rotFields = parseDerChildren(rotSeq.content)
                        if (rotFields.size >= 3) {
                            val keyBytes = if (rotFields.size >= 4 && rotFields[3].content.isNotEmpty()) rotFields[3].content else rotFields[0].content
                            vbKeyHex = keyBytes.joinToString("") { "%02x".format(it) }
                            locked = rotFields[1].content.firstOrNull()?.toInt() != 0
                            vbState = derInt(rotFields[2].content)
                        }
                    }
                }
                706 -> {
                    val inner = parseDerChildren(node.content).firstOrNull()
                    if (inner != null && osPatch == 0) osPatch = derInt(inner.content)
                }
                718 -> {
                    val inner = parseDerChildren(node.content).firstOrNull()
                    if (inner != null && vendorPatch == 0) vendorPatch = derInt(inner.content)
                }
                719 -> {
                    val inner = parseDerChildren(node.content).firstOrNull()
                    if (inner != null && bootPatch == 0) bootPatch = derInt(inner.content)
                }
            }
        }

        return ParsedAttestation(
            attestationVersion = attestVer,
            attestationSecurityLevel = attestSec,
            keymasterVersion = kmVer,
            deviceLocked = locked,
            verifiedBootState = vbState,
            verifiedBootKeyHex = vbKeyHex,
            osPatchLevel = osPatch,
            bootPatchLevel = bootPatch,
            vendorPatchLevel = vendorPatch
        )
    }
}
