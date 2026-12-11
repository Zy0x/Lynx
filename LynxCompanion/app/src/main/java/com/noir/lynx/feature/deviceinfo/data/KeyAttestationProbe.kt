package com.noir.lynx.feature.deviceinfo.data

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.noir.lynx.feature.deviceinfo.model.DetailSheetItem
import com.noir.lynx.feature.deviceinfo.model.PlayIntegrityReport
import java.io.File
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Real Hardware KeyStore Attestation & Play Integrity Readiness Forensic Probe.
 *
 * Generates an ephemeral EC key in AndroidKeyStore with an attestation challenge,
 * parses the X.509 Key Attestation Extension (OID 1.3.6.1.4.1.11129.2.1.17) directly
 * from ASN.1 DER bytes, inspects the certificate chain root CA & validity, deletes the
 * ephemeral key immediately, and correlates it with real kernel/boot/SELinux/module signals.
 */
object KeyAttestationProbe {

    private const val ATTESTATION_OID = "1.3.6.1.4.1.11129.2.1.17"
    private const val TEMP_KEY_ALIAS = "lynx_device_info_attestation_probe"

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

        // 2. Real AndroidKeyStore X.509 Attestation Probe
        var attestationSupported = false
        var securityLevel = "Tidak didukung"
        var keymasterVersion = "—"
        var deviceLocked: Boolean? = null
        var certVbState = "—"
        var certVbHash = "—"
        var rootCaSubject = "—"
        var certValidity = "—"
        var osPatch = "—"
        var bootPatch = "—"
        var vendorPatch = "—"
        var isGoogleHardwareRoot = false
        var certChainLength = 0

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

            // Try StrongBox first on Android 9+, fallback to TEE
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
                val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                val now = Date()
                val isExpired = now.after(leaf.notAfter) || now.before(leaf.notBefore)
                certValidity = "${sdf.format(leaf.notBefore)} s/d ${sdf.format(leaf.notAfter)}" +
                    if (isExpired) " (KEDALUWARSA)" else " (Valid)"

                // Check Google Hardware Attestation Root CA indicators (serial/subject)
                val rootSerial = root.serialNumber?.toString(16)?.lowercase(Locale.US).orEmpty()
                isGoogleHardwareRoot = rootSerial == "f92009e853b6b045" ||
                    rootSerial == "c92009e853b6b045" ||
                    rootCaSubject.contains("Android Keystore", true) ||
                    (chain.size >= 3 && !rootCaSubject.contains("AOSP", true) && !rootCaSubject.contains("Software", true))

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

            // Always clean up ephemeral test key
            try {
                ks.deleteEntry(TEMP_KEY_ALIAS)
            } catch (_: Throwable) {
            }
        } catch (e: Throwable) {
            securityLevel = "Gagal probe KeyStore: ${e.javaClass.simpleName}"
        }

        // 3. Honest Readiness Evaluation for Basic / Device / Strong Integrity
        val isHardwareBacked = securityLevel.contains("TEE", true) || securityLevel.contains("StrongBox", true)
        val isBootLocked = deviceLocked == true || (vbState.equals("green", true) && flashLocked == "1")
        val hasGms = try {
            context.packageManager.getPackageInfo("com.google.android.gms", 0) != null
        } catch (_: Throwable) {
            false
        }

        val basicReady = hasGms && (selinux.equals("Enforcing", true) || hasPif || hasSusfs)
        val deviceReady = basicReady && (
            (isHardwareBacked && isBootLocked) ||
                (hasPif && (hasTrickyStore && hasKeybox)) ||
                (hasPif && vbState.equals("green", true))
            )
        val strongReady = deviceReady && isHardwareBacked && deviceLocked == true &&
            certVbState.startsWith("Verified") && isGoogleHardwareRoot &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || securityLevel.contains("StrongBox", true) || (hasTrickyStore && hasKeybox))

        val diagParts = mutableListOf<String>()
        if (!hasGms) diagParts += "Google Play Services tidak terdeteksi."
        if (!selinux.equals("Enforcing", true)) diagParts += "SELinux saat ini $selinux (beberapa app bank/Play Integrity mensyaratkan Enforcing)."
        if (deviceLocked == false) diagParts += "Root of Trust KeyStore melaporkan deviceLocked=false (Bootloader Unlocked)."
        if (hasTrickyStore && hasKeybox) diagParts += "Tricky Store + keybox.xml terdeteksi aktif."
        if (hasPif) diagParts += "Modul Play Integrity Fix (PIF) terdeteksi."
        if (hasSusfs) diagParts += "SuSFS kernel stealth terdeteksi aktif."
        if (isHardwareBacked && deviceLocked == true && certVbState.startsWith("Verified")) {
            diagParts += "Hardware KeyStore Attestation ($securityLevel) melaporkan Verified Boot Green & deviceLocked=true."
        }
        val diagnosis = diagParts.joinToString(" ").ifBlank {
            "Hardware Attestation selesai dipindai. Gunakan tombol Uji Ulang setelah mengubah konfigurasi modul."
        }

        forensicItems += DetailSheetItem("Evaluasi Basic Integrity", if (basicReady) "Siap / Terpenuhi" else "Berisiko Gagal", if (basicReady) "PASS" else "WARN")
        forensicItems += DetailSheetItem("Evaluasi Device Integrity", if (deviceReady) "Siap / Terpenuhi" else "Berisiko Gagal", if (deviceReady) "PASS" else "WARN")
        forensicItems += DetailSheetItem("Evaluasi Strong Integrity", if (strongReady) "Siap / Terpenuhi" else "Belum Terpenuhi", if (strongReady) "PASS" else "FAIL")
        forensicItems += DetailSheetItem("Attestation Security Level", securityLevel, "KeyStore")
        forensicItems += DetailSheetItem("Keymaster / KeyMint", keymasterVersion, "HAL")
        forensicItems += DetailSheetItem("Root of Trust: deviceLocked", deviceLocked?.toString() ?: "Tidak diekspos", "RoT", mono = true)
        forensicItems += DetailSheetItem("Root of Trust: verifiedBootState", certVbState, "RoT")
        if (certVbHash != "—") {
            forensicItems += DetailSheetItem("Verified Boot Key (SHA-256)", certVbHash, "Hash", mono = true)
        }
        forensicItems += DetailSheetItem("Root CA Sertifikat ($certChainLength cert)", rootCaSubject, "X.509", mono = true)
        forensicItems += DetailSheetItem("Masa Berlaku Sertifikat", certValidity, "X.509")
        forensicItems += DetailSheetItem("Patch di Sertifikat (OS / Boot / Vendor)", "$osPatch · $bootPatch · $vendorPatch", "Patch", mono = true)
        forensicItems += DetailSheetItem("Boot Props (vbstate / locked / vbmeta)", "$vbState · $flashLocked · $vbmetaState", "Props", mono = true)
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
            meetsBasic = basicReady,
            meetsDevice = deviceReady,
            meetsStrong = strongReady,
            attestationSupported = attestationSupported,
            securityLevel = securityLevel,
            keymasterVersion = keymasterVersion,
            deviceLocked = deviceLocked,
            verifiedBootState = certVbState,
            verifiedBootHash = certVbHash,
            rootCaSubject = rootCaSubject,
            certValidity = certValidity,
            osPatchInCert = osPatch,
            bootPatchInCert = bootPatch,
            vendorPatchInCert = vendorPatch,
            environmentSignals = signals,
            diagnosis = diagnosis,
            forensicItems = forensicItems
        )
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
        // getExtensionValue wraps the extension payload in an OCTET STRING (0x04)
        val outer = parseDerChildren(rawExtValue).firstOrNull() ?: return ParsedAttestation()
        val seqBytes = if (outer.tagNumber == 4) outer.content else rawExtValue
        val rootSeq = parseDerChildren(seqBytes).firstOrNull() ?: return ParsedAttestation()
        val fields = parseDerChildren(rootSeq.content)
        if (fields.size < 8) return ParsedAttestation()

        val attestVer = derInt(fields[0].content)
        val attestSec = derInt(fields[1].content)
        val kmVer = derInt(fields[2].content)
        // fields[6] = softwareEnforced AuthorizationList, fields[7] = teeEnforced AuthorizationList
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
            if (node.tagClass != 2) continue // context-specific tags
            when (node.tagNumber) {
                704 -> { // rootOfTrust SEQUENCE { verifiedBootKey OCTET STRING, deviceLocked BOOLEAN, verifiedBootState ENUMERATED, verifiedBootHash OCTET STRING }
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
                706 -> { // osPatchLevel
                    val inner = parseDerChildren(node.content).firstOrNull()
                    if (inner != null && osPatch == 0) osPatch = derInt(inner.content)
                }
                718 -> { // vendorPatchLevel
                    val inner = parseDerChildren(node.content).firstOrNull()
                    if (inner != null && vendorPatch == 0) vendorPatch = derInt(inner.content)
                }
                719 -> { // bootPatchLevel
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
