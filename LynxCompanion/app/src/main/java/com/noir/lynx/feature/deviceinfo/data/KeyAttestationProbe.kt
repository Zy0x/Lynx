package com.noir.lynx.feature.deviceinfo.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.noir.lynx.feature.deviceinfo.model.DetailSheetItem
import com.noir.lynx.feature.deviceinfo.model.PlayIntegrityReport
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.net.HttpURLConnection
import java.net.URL
import java.security.InvalidKeyException
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.NoSuchAlgorithmException
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Honest Hardware KeyStore Attestation, X.509 Chain Signature, & Live Google CRL Probe.
 *
 * Strictly on-demand (invoked ONLY when user taps the check button):
 * 1. Generates an ephemeral EC key in AndroidKeyStore with a 32-byte SecureRandom challenge.
 * 2. Verifies X.509 certificate chain signatures, BasicConstraints, and KeyUsage cryptographically.
 * 3. Pins the Root CA via exact SHA-256 against Google's 6 official attestation root certificates
 *    (honoring Google's rule to trust legacy root f92009e853b6b045 regardless of expiry).
 * 4. Checks every certificate serial in the chain against Google's official Attestation CRL
 *    (https://android.googleapis.com/attestation/status, capped at 2 MB), distinguishing REVOKED vs SUSPENDED.
 * 5. Parses ASN.1 DER Key Attestation Extension (OID 1.3.6.1.4.1.11129.2.1.17) strictly, verifying
 *    the challenge and prioritizing hardwareEnforced [704] Root of Trust over softwareEnforced.
 * 6. Audits real SELinux / boot / debug / root & hook ecosystem signals in a single batched shell call.
 */
object KeyAttestationProbe {

    private const val ATTESTATION_OID = "1.3.6.1.4.1.11129.2.1.17"
    private const val TEMP_KEY_ALIAS = "lynx_device_info_attestation_probe"
    private const val GOOGLE_CRL_URL = "https://android.googleapis.com/attestation/status"
    private const val MAX_CRL_BYTES = 2 * 1024 * 1024 // 2 MB hard cap

    // RSA-4096 legacy root e8fa196314d2fa18 (SERIALNUMBER=f92009e853b6b045, expired 2026-05-25).
    // Official Google documentation explicitly requires trusting this root regardless of validity period.
    private const val LEGACY_EXPIRED_ALLOWED_ROOT_SHA256 =
        "c1984a3ef45c1e2a918551de10603c86f7051b2249c4891cae3230eabd0c97d5"
    private const val LEGACY_EXPIRED_ROOT_SERIAL = "f92009e853b6b045"

    // ML-DSA-87 PQC Key Attestation CA1 (valid to 2036-10-31); JCA may lack provider support.
    private const val PQC_ML_DSA_ROOT_SHA256 =
        "186b2e7eeb8d5b6a644fb6cf26d03ffed25c803da1fb7791d798dac390c4ae28"

    // Official Google Hardware Attestation Root CA SHA-256 pins (lowercase hex),
    // fetched from developer.android.com/privacy-and-security/security-key-attestation
    // and android.googleapis.com/attestation/root (2026-12-26).
    private val GOOGLE_HW_ROOT_SHA256 = setOf(
        // RSA-4096 (f1c172a699eaf51d, valid to 2042-03-16)
        "cedb1cb6dc896ae5ec797348bce9286753c2b38ee71ce0fbe34a9a1248800dfc",
        // ECDSA P-384 (Key Attestation CA1, valid to 2035-07-16)
        "6d9db4ce6c5c0b293166d08986e05774a8776ceb525d9e4329520de12ba4bcc0",
        // ML-DSA-87 (PQC Key Attestation CA1, valid to 2036-10-31)
        PQC_ML_DSA_ROOT_SHA256,
        // RSA-4096 legacy (e8fa196314d2fa18 / SERIALNUMBER=f92009e853b6b045, expired 2026-05-25)
        LEGACY_EXPIRED_ALLOWED_ROOT_SHA256,
        // RSA-4096 (d50ff25ba3f2d6b3, valid to 2034-11-19)
        "1ef1a04b8ba58ab94589ac498c8982a783f24ea7307e0159a0c3a73b377d87cc",
        // RSA-4096 (c36b7c44b9ae1831, valid to 2036-11-14)
        "ab6641178a36e179aa0c1cdddf9a16eb45fa20943e2b8cd7c7c05c26cf8b487a"
    )

    fun runAudit(context: Context): PlayIntegrityReport {
        val signals = mutableListOf<String>()
        val forensicItems = mutableListOf<DetailSheetItem>()

        // 1. Batched SELinux / Boot / Root / Active Module Signals (1 shell round-trip)
        val shellBatch = DeviceInfoShell.execBatch(
            mapOf(
                "uid" to "id -u 2>/dev/null",
                "selinux" to "getenforce 2>/dev/null",
                "modules" to """
                    for m in /data/adb/modules/*; do
                      [ -d "${'$'}m" ] || continue
                      [ -f "${'$'}m/disable" ] && continue
                      [ -f "${'$'}m/remove" ] && continue
                      mid="${'$'}{m##*/}"
                      mnm=$(grep -m1 '^name=' "${'$'}m/module.prop" 2>/dev/null | cut -d= -f2-)
                      echo "${'$'}mid|${'$'}mnm"
                    done 2>/dev/null
                """.trimIndent(),
                "flags" to """
                    [ -f /data/adb/tricky_store/keybox.xml ] && echo tricky_file
                    [ -s /data/adb/tricky_store/keybox.xml ] && echo tricky_nonempty
                    ( [ -f /data/adb/tricky_store/pif.prop ] || [ -f /data/adb/pif.json ] ) && echo pif_file
                    [ -d /data/adb/ksu ] && echo ksu
                    [ -d /data/adb/sukisu ] && echo sukisu
                    [ -d /data/adb/ap ] && echo apatch
                    [ -d /data/adb/magisk ] && echo magisk
                    [ -d /data/adb/lspd ] && echo lspd
                    if [ -d /data/adb/ksu ] && command -v ksud >/dev/null 2>&1; then
                      kv=$(ksud --version 2>/dev/null | head -n 1)
                      [ -n "${'$'}kv" ] && echo "ksud_ver:${'$'}kv"
                    fi
                    if [ -f /data/adb/magisk.db ] && command -v magisk >/dev/null 2>&1; then
                      mz=$(magisk --sqlite "SELECT value FROM settings WHERE key='zygisk';" 2>/dev/null | head -n 1)
                      [ -n "${'$'}mz" ] && echo "magisk_zygisk:${'$'}mz" || echo "magisk_zygisk:unknown"
                    fi
                """.trimIndent()
            )
        )

        val isRooted = shellBatch["uid"]?.firstOrNull()?.trim() == "0"
        val selinuxRaw = shellBatch["selinux"]?.firstOrNull()?.trim().orEmpty()
        val selinux = when {
            selinuxRaw.isNotBlank() -> selinuxRaw
            !isRooted -> "Tidak diketahui (non-root)"
            else -> "Unknown"
        }

        val vbState = DeviceInfoShell.getProp("ro.boot.verifiedbootstate").ifBlank { "unknown" }
        val flashLocked = DeviceInfoShell.getProp("ro.boot.flash.locked").ifBlank { "unknown" }
        val vbmetaState = DeviceInfoShell.getProp("ro.boot.vbmeta.device_state").ifBlank { "unknown" }
        val propVbmetaDigest = DeviceInfoShell.getProp("ro.boot.vbmeta.digest")
            .replace(Regex("[:\\s]"), "")
            .lowercase(Locale.US)
        val debuggable = DeviceInfoShell.getProp("ro.debuggable").ifBlank { "0" }
        val roSecure = DeviceInfoShell.getProp("ro.secure").ifBlank { "1" }
        val buildType = Build.TYPE.orEmpty()
        val buildTags = Build.TAGS.orEmpty()

        val activeModules = shellBatch["modules"].orEmpty()
            .map { it.trim().lowercase(Locale.US) }
            .filter { it.isNotEmpty() }
        val flags = shellBatch["flags"].orEmpty().map { it.trim() }.filter { it.isNotEmpty() }
        val ksudVer = flags.firstOrNull { it.startsWith("ksud_ver:") }?.removePrefix("ksud_ver:")?.lowercase(Locale.US).orEmpty()
        val magiskZygiskFlag = flags.firstOrNull { it.startsWith("magisk_zygisk:") }?.removePrefix("magisk_zygisk:")
        val magiskBuiltinZygisk: Boolean? = when {
            magiskZygiskFlag == null -> null
            magiskZygiskFlag.contains("=1") -> true
            magiskZygiskFlag.contains("=0") -> false
            else -> null
        }

        val hasTrickyStore = activeModules.any { it.contains("tricky") } || "tricky_file" in flags
        val hasKeybox = "tricky_nonempty" in flags
        val hasPif = activeModules.any {
            it.contains("pif") || it.contains("playintegrity") || it.contains("play_integrity")
        } || "pif_file" in flags
        val hasSusfs = activeModules.any { it.contains("susfs") }
        val hasZygiskModule = activeModules.any {
            it.contains("zygisk") || it.contains("rezygisk")
        }
        val hasZygisk = hasZygiskModule || magiskBuiltinZygisk == true
        val hasLsposed = "lspd" in flags || activeModules.any {
            it.contains("lsposed") || it.contains("lspd") || it.contains("jingmatrix")
        }
        val hasShamiko = activeModules.any { it.contains("shamiko") }
        val hasHma = activeModules.any { it.contains("hma") || it.contains("hidemyapplist") }
        val isSukiSu = "sukisu" in flags || ksudVer.contains("sukisu") || activeModules.any { it.contains("sukisu") }
        val isKsuNext = ksudVer.contains("next") || activeModules.any { it.contains("ksu_next") || it.contains("kernelsunext") }
        val isKsu = ("ksu" in flags) && !isSukiSu && !isKsuNext
        val isApatch = "apatch" in flags
        val isMagisk = "magisk" in flags

        signals += "SELinux: $selinux"
        signals += "VerifiedBoot: $vbState"
        signals += "FlashLocked: $flashLocked"
        if (vbmetaState != "unknown") signals += "VBMeta: $vbmetaState"
        if (isSukiSu) signals += "SukiSU: Aktif"
        if (isKsuNext) signals += "KernelSU Next: Aktif"
        if (isKsu) signals += "KernelSU: Aktif"
        if (isApatch) signals += "APatch: Aktif"
        if (isMagisk) signals += "Magisk: Aktif"
        if (hasSusfs) signals += "SuSFS: Aktif"
        if (hasTrickyStore) signals += if (hasKeybox) "Tricky Store: Keybox Ada" else "Tricky Store: Tanpa Keybox"
        if (hasPif) signals += "PIF: Terpasang"
        if (hasZygisk) {
            signals += if (magiskBuiltinZygisk == true && !hasZygiskModule) "Zygisk: Aktif (Magisk Built-in)" else "Zygisk: Aktif"
        } else if (magiskZygiskFlag == "unknown") {
            signals += "Magisk Zygisk: Tidak terverifikasi"
        }
        if (hasLsposed) signals += "LSPosed: Aktif"
        if (hasShamiko) signals += "Shamiko: Aktif"
        if (hasHma) signals += "HideMyApplist: Aktif"
        if (debuggable == "1") signals += "ro.debuggable=1"
        if (roSecure == "0") signals += "ro.secure=0"
        if (buildType.equals("userdebug", true) || buildType.equals("eng", true)) signals += "BuildType: $buildType"
        if (buildTags.contains("test-keys", true)) signals += "Build: test-keys"

        // 2. Real AndroidKeyStore X.509 Attestation & Signature Chain Probe
        var attestationSupported = false
        var securityLevel = "Tidak didukung"
        var keymasterSecurityLevel = "—"
        var keymasterVersion = "—"
        var deviceLocked: Boolean? = null
        var rotFromHardware = false
        var certVbState = "—"
        var certVbKey = "—"
        var certVbHash = "—"
        var rootCaSubject = "—"
        var rootSha256 = "—"
        var certValidity = "—"
        var isAnyCertExpired = false
        var isPinnedLegacyRoot = false
        var osPatch = "—"
        var bootPatch = "—"
        var vendorPatch = "—"
        var isGoogleHardwareRoot = false
        var isAospSoftwareRoot = false
        var chainSignatureValid = false
        var chainVerifyDetail = "Tidak ada rantai sertifikat"
        var challengeMatched = false
        var strongBoxDowngraded = false
        var hasNegativeSerial = false
        var certChainLength = 0
        val certSerials = mutableListOf<String>()
        val certSerialDisplay = mutableListOf<String>()

        var ksRef: KeyStore? = null
        try {
            val ks = KeyStore.getInstance("AndroidKeyStore")
            ks.load(null)
            ksRef = ks
            if (ks.containsAlias(TEMP_KEY_ALIAS)) {
                ks.deleteEntry(TEMP_KEY_ALIAS)
            }

            val challenge = ByteArray(32).also { SecureRandom().nextBytes(it) }
            var usedStrongBox = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    val sbSpec = KeyGenParameterSpec.Builder(TEMP_KEY_ALIAS, KeyProperties.PURPOSE_SIGN)
                        .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .setAttestationChallenge(challenge)
                        .setIsStrongBoxBacked(true)
                        .build()
                    val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
                    kpg.initialize(sbSpec)
                    kpg.generateKeyPair()
                    usedStrongBox = true
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    val teeSpec = KeyGenParameterSpec.Builder(TEMP_KEY_ALIAS, KeyProperties.PURPOSE_SIGN)
                        .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                        .setDigests(KeyProperties.DIGEST_SHA256)
                        .setAttestationChallenge(challenge)
                        .build()
                    val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
                    kpg.initialize(teeSpec)
                    kpg.generateKeyPair()
                }
            } else {
                val spec = KeyGenParameterSpec.Builder(TEMP_KEY_ALIAS, KeyProperties.PURPOSE_SIGN)
                    .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .setAttestationChallenge(challenge)
                    .build()
                val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
                kpg.initialize(spec)
                kpg.generateKeyPair()
            }

            val chain = ks.getCertificateChain(TEMP_KEY_ALIAS)?.filterIsInstance<X509Certificate>().orEmpty()
            certChainLength = chain.size
            if (chain.isNotEmpty()) {
                val leaf = chain.first()
                val root = chain.last()
                rootCaSubject = root.subjectX500Principal?.name.orEmpty().ifBlank { "Unknown Root CA" }
                rootSha256 = sha256Hex(root.encoded)
                isPinnedLegacyRoot = rootSha256 == LEGACY_EXPIRED_ALLOWED_ROOT_SHA256

                val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                val now = Date()
                // Never reject a chain solely because the pinned legacy Google root (f92009e853b6b045) is past notAfter.
                val nonRootExpired = chain.dropLast(1).any { c -> now.after(c.notAfter) || now.before(c.notBefore) }
                val rootOutOfWindow = now.after(root.notAfter) || now.before(root.notBefore)
                isAnyCertExpired = nonRootExpired || (rootOutOfWindow && !isPinnedLegacyRoot)
                certValidity = "${sdf.format(leaf.notBefore)} s/d ${sdf.format(leaf.notAfter)}" + when {
                    isAnyCertExpired -> " (KEDALUWARSA)"
                    rootOutOfWindow && isPinnedLegacyRoot -> " (Valid — Root Legacy $LEGACY_EXPIRED_ROOT_SERIAL Dipercaya)"
                    else -> " (Valid)"
                }

                // Collect serials of entire chain (leaf -> intermediates -> root), guarding negative BigInteger
                chain.forEach { c ->
                    val (hex, wasNegative) = formatCertSerialHex(c.serialNumber)
                    if (wasNegative) hasNegativeSerial = true
                    if (hex.isNotBlank()) {
                        certSerials += hex
                        certSerialDisplay += if (wasNegative) "$hex (negatif/non-standar)" else hex
                    }
                }

                // Cryptographically verify chain signatures + BasicConstraints + KeyUsage (keyCertSign)
                val verifyIssues = mutableListOf<String>()
                var allLinksValid = chain.size >= 2
                if (chain.size < 2) {
                    verifyIssues += "rantai < 2 sertifikat"
                } else {
                    for (idx in 0 until chain.lastIndex) {
                        val subject = chain[idx]
                        val issuer = chain[idx + 1]
                        val issuerSha = sha256Hex(issuer.encoded)
                        val isPqcIssuer = issuerSha == PQC_ML_DSA_ROOT_SHA256 ||
                            subject.sigAlgName.contains("ML-DSA", true)
                        try {
                            subject.verify(issuer.publicKey)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: NoSuchAlgorithmException) {
                            if (!isPqcIssuer) {
                                allLinksValid = false
                                verifyIssues += "algoritma tidak didukung pada cert[$idx] (${e.message ?: subject.sigAlgName})"
                            }
                        } catch (e: InvalidKeyException) {
                            if (!isPqcIssuer) {
                                allLinksValid = false
                                verifyIssues += "kunci issuer tidak valid pada cert[$idx]"
                            }
                        } catch (_: Exception) {
                            allLinksValid = false
                            verifyIssues += "tanda tangan cert[$idx] tidak cocok"
                        }
                        if (issuer.basicConstraints < 0) {
                            allLinksValid = false
                            verifyIssues += "cert[${idx + 1}] bukan CA (basicConstraints < 0)"
                        }
                        if (issuer.keyUsage?.let { it.size <= 5 || !it[5] } == true) {
                            allLinksValid = false
                            verifyIssues += "cert[${idx + 1}] tanpa bit keyCertSign"
                        }
                    }
                }

                // Root CA self-signature & constraints check (skip signature failure only when JCA lacks ML-DSA-87)
                var rootSelfSigValid = true
                var rootPqcSkipped = false
                val isPqcRoot = rootSha256 == PQC_ML_DSA_ROOT_SHA256 || root.sigAlgName.contains("ML-DSA", true)
                try {
                    root.verify(root.publicKey)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: NoSuchAlgorithmException) {
                    if (isPqcRoot) {
                        rootPqcSkipped = true
                    } else {
                        rootSelfSigValid = false
                        verifyIssues += "algoritma self-sign root tidak didukung"
                    }
                } catch (_: InvalidKeyException) {
                    if (isPqcRoot) {
                        rootPqcSkipped = true
                    } else {
                        rootSelfSigValid = false
                        verifyIssues += "kunci publik root tidak valid"
                    }
                } catch (_: Exception) {
                    rootSelfSigValid = false
                    verifyIssues += "self-signature root gagal"
                }
                if (root.basicConstraints < 0) {
                    rootSelfSigValid = false
                    verifyIssues += "root bukan CA (basicConstraints < 0)"
                }
                if (root.keyUsage?.let { it.size <= 5 || !it[5] } == true) {
                    rootSelfSigValid = false
                    verifyIssues += "root tanpa bit keyCertSign"
                }

                chainSignatureValid = allLinksValid && rootSelfSigValid
                chainVerifyDetail = when {
                    chainSignatureValid && rootPqcSkipped -> "Valid ($certChainLength cert · ML-DSA-87 self-verify dilewati JCA)"
                    chainSignatureValid -> "Valid ($certChainLength cert)"
                    else -> "Gagal ($certChainLength cert): ${verifyIssues.joinToString("; ")}"
                }

                // Exact cryptographic SHA-256 Root CA pinning (no Subject-DN substring or bare-serial bypass!)
                val rootSerial = formatCertSerialHex(root.serialNumber).first
                val isPinnedGoogleRoot = rootSha256 in GOOGLE_HW_ROOT_SHA256
                isAospSoftwareRoot = !isPinnedGoogleRoot && (
                    rootCaSubject.contains("AOSP", true) ||
                        rootCaSubject.contains("Software", true) ||
                        rootSerial == "1" ||
                        rootSerial == "01"
                    )
                isGoogleHardwareRoot = isPinnedGoogleRoot

                val extBytes = leaf.getExtensionValue(ATTESTATION_OID)
                if (extBytes != null) {
                    attestationSupported = true
                    val parsed = parseAttestationExtension(extBytes, challenge)
                    challengeMatched = parsed.challengeMatched
                    strongBoxDowngraded = usedStrongBox && parsed.attestationSecurityLevel == 1
                    securityLevel = formatSecurityLevel(parsed.attestationSecurityLevel, strongBoxDowngraded)
                    keymasterSecurityLevel = formatSecurityLevel(parsed.keymasterSecurityLevel, false)
                    keymasterVersion = formatKeymasterVersion(parsed.keymasterVersion, parsed.attestationVersion)
                    deviceLocked = parsed.deviceLocked
                    rotFromHardware = parsed.rotFromHardware
                    certVbState = when (parsed.verifiedBootState) {
                        0 -> "Verified (Green)"
                        1 -> "SelfSigned (Yellow)"
                        2 -> "Unverified (Orange — Unlocked)"
                        3 -> "Failed (Red)"
                        else -> "Tidak terbaca (${parsed.verifiedBootState})"
                    }
                    if (parsed.verifiedBootKeyHex.isNotBlank()) {
                        certVbKey = parsed.verifiedBootKeyHex
                    }
                    if (parsed.verifiedBootHashHex.isNotBlank()) {
                        certVbHash = parsed.verifiedBootHashHex
                    }
                    if (parsed.osPatchLevel > 0) osPatch = formatPatchInt(parsed.osPatchLevel)
                    if (parsed.bootPatchLevel > 0) bootPatch = formatPatchInt(parsed.bootPatchLevel)
                    if (parsed.vendorPatchLevel > 0) vendorPatch = formatPatchInt(parsed.vendorPatchLevel)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            securityLevel = "Gagal probe KeyStore: ${e.javaClass.simpleName}"
        } finally {
            try {
                ksRef?.deleteEntry(TEMP_KEY_ALIAS)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }

        // 3. Live On-Demand Google Attestation CRL Check (https://android.googleapis.com/attestation/status)
        var crlChecked = false
        var crlRevoked = false
        var crlSuspended = false
        val crlStatus: String
        var crlRevokedSerial = ""

        if (certSerials.isNotEmpty()) {
            val crlRes = checkGoogleAttestationCrl(certSerials)
            crlChecked = crlRes.checked
            crlRevoked = crlRes.revoked
            crlSuspended = crlRes.suspended
            crlStatus = crlRes.statusText
            crlRevokedSerial = crlRes.revokedSerial
        } else {
            crlStatus = "Tidak ada rantai sertifikat"
        }

        // 4. Cross-checks & Honest Cryptographic / Environment Evaluation
        val isHardwareBacked = securityLevel.contains("TEE", true) || securityLevel.contains("StrongBox", true)
        val hasGms = try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    "com.google.android.gms",
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo("com.google.android.gms", 0)
            }
            info.applicationInfo?.enabled == true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }

        val vbHashMismatch = certVbHash != "—" && propVbmetaDigest.isNotBlank() && certVbHash != propVbmetaDigest
        val propLocked = when (flashLocked) {
            "1" -> true
            "0" -> false
            else -> null
        }
        val propVbmetaLocked = when (vbmetaState.lowercase(Locale.US)) {
            "locked" -> true
            "unlocked" -> false
            else -> null
        }
        val rotPropMismatch = (deviceLocked != null && propLocked != null && deviceLocked != propLocked) ||
            (deviceLocked != null && propVbmetaLocked != null && deviceLocked != propVbmetaLocked) ||
            (vbState.equals("green", true) && certVbState != "—" && !certVbState.startsWith("Verified")) ||
            (vbState.equals("orange", true) && certVbState.startsWith("Verified"))

        val (keyboxState, keyboxLabel) = when {
            !attestationSupported || certChainLength == 0 -> "FAIL" to "Tidak Ada"
            crlRevoked -> "FAIL" to "Revoked"
            crlSuspended -> "WARN" to "Suspended"
            isAospSoftwareRoot -> "FAIL" to "AOSP"
            !challengeMatched -> "FAIL" to "Challenge Beda"
            !chainSignatureValid -> "FAIL" to "Sig Invalid"
            isAnyCertExpired -> "FAIL" to "Expired"
            !isGoogleHardwareRoot -> "WARN" to "Non-HW CA"
            strongBoxDowngraded -> "WARN" to "SB Downgrade"
            !crlChecked -> "WARN" to "CRL Offline"
            else -> "PASS" to "Valid"
        }

        val (rotState, rotLabel) = when {
            !attestationSupported -> "FAIL" to "Tidak Ada"
            !isHardwareBacked -> "FAIL" to "Software"
            deviceLocked != null && !rotFromHardware -> "FAIL" to "Software RoT"
            deviceLocked == true && certVbState.startsWith("Verified") && (vbHashMismatch || rotPropMismatch) ->
                "WARN" to "Mismatch Prop"
            deviceLocked == true && certVbState.startsWith("Verified") -> "PASS" to "Locked"
            deviceLocked == false -> "FAIL" to "Unlocked"
            else -> "WARN" to "Tak Pasti"
        }

        val hasHookModules = hasTrickyStore || hasPif || hasZygisk || hasLsposed || hasShamiko || hasHma
        val hasAnyRoot = isKsu || isSukiSu || isKsuNext || isApatch || isMagisk || hasSusfs
        val hasInsecureBuild = debuggable == "1" ||
            roSecure == "0" ||
            buildType.equals("userdebug", true) ||
            buildType.equals("eng", true) ||
            buildTags.contains("test-keys", true)
        val isSelinuxEnforcing = selinux.equals("Enforcing", true)
        val isSelinuxUnknownNonRoot = selinux.startsWith("Tidak diketahui", true) && !isRooted

        val (envState, envLabel) = when {
            !hasGms -> "FAIL" to "Tanpa GMS"
            isSelinuxUnknownNonRoot -> "WARN" to "Tak Pasti (Non-Root)"
            !isSelinuxEnforcing -> if (selinux.equals("Unknown", true)) "WARN" to "SELinux Unknown" else "FAIL" to selinux
            hasInsecureBuild -> "WARN" to "Debug/Insecure"
            hasHookModules -> "WARN" to "Hook Aktif"
            hasAnyRoot -> "WARN" to "Root Aktif"
            rotPropMismatch || vbHashMismatch -> "WARN" to "Prop Mismatch"
            else -> "PASS" to "Enforcing"
        }

        val diagParts = mutableListOf<String>()
        when {
            crlRevoked -> diagParts += "Sertifikat perangkat/keybox diblokir permanen di daftar Google CRL ($crlStatus, serial $crlRevokedSerial). Verifikasi integritas perangkat keras akan gagal."
            crlSuspended -> diagParts += "Sertifikat perangkat/keybox berstatus SUSPENDED sementara di Google CRL ($crlStatus, serial $crlRevokedSerial). Ini berbeda dari blokir permanen, namun tetap dapat memengaruhi verifikasi Google."
            isAospSoftwareRoot -> diagParts += "Sertifikat berasal dari AOSP Software Root (bukan kunci perangkat keras resmi Google), sehingga integritas tingkat perangkat keras tidak terpenuhi."
            !challengeMatched && attestationSupported -> diagParts += "Nilai challenge di ekstensi attestation tidak cocok dengan challenge acak 32-byte yang baru dibuat — indikasi respons usang atau modifikasi KeyStore."
            !isGoogleHardwareRoot && certChainLength > 0 -> diagParts += "Root CA bukan salah satu dari 6 Google Hardware Attestation Root resmi ($rootCaSubject)."
            !crlChecked && certChainLength > 0 -> diagParts += "Tidak dapat menjangkau server Google CRL saat ini (offline/timeout), sehingga status pencabutan sertifikat belum dapat dipastikan."
            keyboxState == "PASS" -> diagParts += "Rantai sertifikat perangkat keras Google valid, challenge cocok, dan serial tidak tercatat di Google CRL."
        }

        if (strongBoxDowngraded) {
            diagParts += "Permintaan kunci StrongBox dialihkan turun ke TEE (attestationSecurityLevel=1)."
        }
        if (deviceLocked != null && !rotFromHardware) {
            diagParts += "Data Root of Trust hanya ditemukan di blok softwareEnforced (bukan hardwareEnforced), sehingga tidak dapat dipercaya penuh."
        }
        if (vbHashMismatch) {
            diagParts += "Verified Boot Hash (VBMeta Digest) di sertifikat berbeda dari ro.boot.vbmeta.digest — indikasi ketidaksesuaian boot image atau spoofing properti."
        }
        if (rotPropMismatch) {
            diagParts += "Properti boot sistem (vbstate=$vbState, flash.locked=$flashLocked, vbmeta=$vbmetaState) tidak konsisten dengan Root of Trust sertifikat ($certVbState, locked=$deviceLocked)."
        }
        if (isSelinuxUnknownNonRoot) {
            diagParts += "Mode SELinux tidak bisa dibaca tanpa akses root (normal pada perangkat non-root)."
        } else if (!isSelinuxEnforcing && !selinux.equals("Unknown", true)) {
            diagParts += "SELinux saat ini $selinux. Untuk keamanan optimal dan aplikasi perbankan, SELinux seharusnya Enforcing."
        }
        if (deviceLocked == false) {
            diagParts += "Bootloader terdeteksi terbuka (deviceLocked=false). Sebagian aplikasi perbankan dan layanan pembayaran membatasi fitur pada perangkat dengan bootloader terbuka."
        }
        if (hasAnyRoot || hasHookModules) {
            diagParts += "Terdeteksi lingkungan root atau modul aktif di perangkat ini; aplikasi sensitif dapat mendeteksinya meskipun rantai sertifikat bersih."
        }
        if ((hasPif || hasTrickyStore) && crlChecked && !crlRevoked && !crlSuspended && keyboxState == "PASS") {
            diagParts += "Modul PIF/Tricky Store terpasang dan serial bersih di CRL. Jika pemeriksaan Play Integrity masih gagal, periksa kesegaran fingerprint PIF, target.txt, atau status SELinux."
        }
        diagParts += "Catatan: Audit ini memeriksa sertifikat Android KeyStore & Google CRL secara langsung. Hasil resmi Play Integrity hanya dikeluarkan oleh server Google Play."

        val diagnosis = diagParts.joinToString(" ")

        forensicItems += DetailSheetItem("Status Keybox & Google CRL", "$keyboxLabel · $crlStatus", keyboxState)
        if (crlRevokedSerial.isNotBlank()) {
            forensicItems += DetailSheetItem(
                if (crlSuspended) "Serial Sertifikat Ditangguhkan (Suspended)" else "Serial Sertifikat Diblokir (Revoked)",
                crlRevokedSerial,
                if (crlSuspended) "SUSPENDED" else "REVOKED",
                mono = true
            )
        }
        forensicItems += DetailSheetItem("Verifikasi Tanda Tangan & Constraints X.509", chainVerifyDetail, if (chainSignatureValid) "PASS" else "FAIL")
        forensicItems += DetailSheetItem("Attestation Challenge (32B SecureRandom)", if (challengeMatched) "Cocok (Match)" else if (attestationSupported) "TIDAK COCOK" else "Tidak diuji", if (challengeMatched) "PASS" else "FAIL")
        forensicItems += DetailSheetItem(
            "Google Hardware Root CA (SHA-256 Pin)",
            when {
                isGoogleHardwareRoot && isPinnedLegacyRoot -> "Cocok (Legacy Google Root $LEGACY_EXPIRED_ROOT_SERIAL)"
                isGoogleHardwareRoot -> "Cocok (Pinned Google HW Root)"
                isAospSoftwareRoot -> "AOSP Software Root"
                else -> "Bukan Google HW Root"
            },
            if (isGoogleHardwareRoot) "PASS" else "FAIL"
        )
        forensicItems += DetailSheetItem("Attestation Security Level", securityLevel, if (strongBoxDowngraded) "WARN" else "KeyStore")
        forensicItems += DetailSheetItem("Keymaster Security Level", keymasterSecurityLevel, "KeyStore")
        forensicItems += DetailSheetItem("Keymaster / KeyMint", keymasterVersion, "HAL")
        forensicItems += DetailSheetItem(
            "Root of Trust: deviceLocked",
            (deviceLocked?.toString() ?: "Tidak diekspos") + if (deviceLocked != null && !rotFromHardware) " (softwareEnforced!)" else "",
            rotState,
            mono = true
        )
        forensicItems += DetailSheetItem("Root of Trust: verifiedBootState", certVbState, "RoT")
        if (certVbKey != "—") {
            forensicItems += DetailSheetItem("Verified Boot Key (SHA-256)", certVbKey, "Key", mono = true)
        }
        if (certVbHash != "—") {
            val vbHashTag = if (vbHashMismatch) "MISMATCH" else if (propVbmetaDigest.isNotBlank()) "MATCH" else "Hash"
            forensicItems += DetailSheetItem("Verified Boot Hash (VBMeta Digest)", certVbHash, vbHashTag, mono = true)
        }
        if (propVbmetaDigest.isNotBlank()) {
            forensicItems += DetailSheetItem("Prop ro.boot.vbmeta.digest", propVbmetaDigest, if (vbHashMismatch) "MISMATCH" else "Prop", mono = true)
        }
        forensicItems += DetailSheetItem("Root CA Subject", rootCaSubject, "X.509", mono = true)
        forensicItems += DetailSheetItem("Root CA SHA-256", rootSha256, "SHA-256", mono = true)
        if (certSerialDisplay.isNotEmpty()) {
            forensicItems += DetailSheetItem(
                "Serial Rantai Sertifikat (Hex)",
                certSerialDisplay.joinToString("\n"),
                if (hasNegativeSerial) "ANOMALI" else "${certSerialDisplay.size} cert",
                mono = true
            )
        }
        forensicItems += DetailSheetItem("Masa Berlaku Sertifikat", certValidity, if (isAnyCertExpired) "EXPIRED" else "X.509")
        forensicItems += DetailSheetItem("Patch di Sertifikat (OS / Boot / Vendor)", "$osPatch · $bootPatch · $vendorPatch", "Patch", mono = true)
        forensicItems += DetailSheetItem(
            "SELinux & Boot Props",
            "SELinux=$selinux · vbstate=$vbState · locked=$flashLocked · vbmeta=$vbmetaState",
            if (rotPropMismatch) "MISMATCH" else envState,
            mono = true
        )
        forensicItems += DetailSheetItem(
            "Build Signals (type / tags / debug / secure)",
            "$buildType · $buildTags · debug=$debuggable · secure=$roSecure",
            if (hasInsecureBuild) "WARN" else "Build",
            mono = true
        )
        val rootStack = buildList {
            if (isSukiSu) add("SukiSU")
            if (isKsuNext) add("KernelSU Next")
            if (isKsu) add("KernelSU")
            if (isApatch) add("APatch")
            if (isMagisk) add("Magisk")
            if (hasSusfs) add("SuSFS")
            if (hasZygisk) add(if (magiskBuiltinZygisk == true && !hasZygiskModule) "Zygisk (Magisk)" else "Zygisk")
            if (hasLsposed) add("LSPosed")
            if (hasShamiko) add("Shamiko")
            if (hasHma) add("HideMyApplist")
            if (hasTrickyStore) add(if (hasKeybox) "TrickyStore+Keybox" else "TrickyStore")
            if (hasPif) add("PIF")
        }.joinToString(", ").ifBlank {
            if (isRooted) "Root aktif (tanpa modul hook dikenal)" else "Tidak ada root/modul aktif terdeteksi"
        }
        forensicItems += DetailSheetItem("Ekosistem Root & Modul Aktif", rootStack, "Env", sensitive = true)
        forensicItems += DetailSheetItem("Diagnosis Akar Masalah", diagnosis, "Info", sensitive = true)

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

    private fun formatSecurityLevel(level: Int, strongBoxDowngraded: Boolean): String = when (level) {
        2 -> "StrongBox Hardware"
        1 -> if (strongBoxDowngraded) "TEE (Downgrade dari StrongBox!)" else "TEE (TrustedEnvironment)"
        0 -> "Software (Non-Hardware)"
        else -> "Unknown ($level)"
    }

    private fun formatKeymasterVersion(kmVer: Int, attestVer: Int): String = when {
        kmVer >= 100 -> {
            val major = kmVer / 100
            val rem = kmVer % 100
            val minor = if (rem in 10..99 && rem % 10 == 0) rem / 10 else rem
            "KeyMint $major.$minor (v$kmVer)"
        }
        kmVer == 41 -> "Keymaster 4.1"
        kmVer == 4 -> "Keymaster 4.0"
        kmVer == 3 -> "Keymaster 3.0"
        kmVer == 2 -> "Keymaster 2.0"
        kmVer > 0 -> "v$kmVer (Attest v$attestVer)"
        else -> "— (Attest v$attestVer)"
    }

    private fun formatCertSerialHex(serial: BigInteger?): Pair<String, Boolean> {
        if (serial == null) return "" to false
        return if (serial.signum() < 0) {
            // RFC 5280 requires positive serial numbers; derive unsigned hex safely without leading '-'
            BigInteger(1, serial.toByteArray()).toString(16).lowercase(Locale.US) to true
        } else {
            serial.toString(16).lowercase(Locale.US) to false
        }
    }

    private data class CrlCheckResult(
        val checked: Boolean,
        val revoked: Boolean,
        val suspended: Boolean = false,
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
                setRequestProperty("User-Agent", "LynxCompanion/7.0")
            }
            val code = conn.responseCode
            if (code != 200) {
                return CrlCheckResult(false, false, false, "HTTP $code dari Google CRL")
            }
            val contentLength = conn.contentLengthLong
            if (contentLength > MAX_CRL_BYTES) {
                return CrlCheckResult(false, false, false, "Respons Google CRL melebihi batas 2 MB")
            }
            val out = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read < 0) break
                    total += read
                    if (total > MAX_CRL_BYTES) {
                        return CrlCheckResult(false, false, false, "Respons Google CRL melebihi batas 2 MB")
                    }
                    out.write(buf, 0, read)
                }
            }
            val body = out.toString(Charsets.UTF_8.name())
            val entries = JSONObject(body).optJSONObject("entries")
                ?: return CrlCheckResult(false, false, false, "Format JSON Google CRL tidak dikenali")

            var suspendedHit: CrlCheckResult? = null
            for (rawSerial in chainSerials) {
                val candidates = listOf(rawSerial, rawSerial.trimStart('0')).distinct().filter { it.isNotEmpty() }
                for (serial in candidates) {
                    val hit = entries.optJSONObject(serial)
                    if (hit != null) {
                        val st = hit.optString("status", "REVOKED").uppercase(Locale.US)
                        val reason = hit.optString("reason", "UNKNOWN")
                        if (st == "SUSPENDED") {
                            if (suspendedHit == null) {
                                suspendedHit = CrlCheckResult(
                                    checked = true,
                                    revoked = false,
                                    suspended = true,
                                    statusText = "SUSPENDED ($reason)",
                                    revokedSerial = serial
                                )
                            }
                        } else {
                            return CrlCheckResult(
                                checked = true,
                                revoked = true,
                                suspended = false,
                                statusText = "$st ($reason)",
                                revokedSerial = serial
                            )
                        }
                    }
                }
            }
            suspendedHit ?: CrlCheckResult(
                checked = true,
                revoked = false,
                suspended = false,
                statusText = "Bersih (Tidak di Google CRL)"
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CrlCheckResult(false, false, false, "Offline / Gagal akses CRL (${e.javaClass.simpleName})")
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

    // ── Hardened, Self-Contained ASN.1 DER Parser for Key Attestation Extension ──
    private data class ParsedAttestation(
        val attestationVersion: Int = -1,
        val attestationSecurityLevel: Int = -1,
        val keymasterVersion: Int = -1,
        val keymasterSecurityLevel: Int = -1,
        val challengeMatched: Boolean = false,
        val deviceLocked: Boolean? = null,
        val rotFromHardware: Boolean = false,
        val verifiedBootState: Int = -1,
        val verifiedBootKeyHex: String = "",
        val verifiedBootHashHex: String = "",
        val osPatchLevel: Int = 0,
        val bootPatchLevel: Int = 0,
        val vendorPatchLevel: Int = 0
    )

    private data class DerNode(
        val tag: Int,
        val tagClass: Int,
        val constructed: Boolean,
        val tagNumber: Int,
        val content: ByteArray
    )

    private fun isSequence(node: DerNode): Boolean =
        node.tagClass == 0 && node.tagNumber == 16 && node.constructed

    private fun isOctetString(node: DerNode): Boolean =
        node.tagClass == 0 && node.tagNumber == 4 && !node.constructed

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
                var tagBytes = 0
                var terminated = false
                while (i < bytes.size) {
                    val b = bytes[i].toInt() and 0xFF
                    i++
                    tagBytes++
                    // Prevent integer overflow on multi-byte DER tag numbers
                    if (tagBytes > 4 || tagNumber > 0x00FFFFFF) return list
                    tagNumber = (tagNumber shl 7) or (b and 0x7F)
                    if ((b and 0x80) == 0) {
                        terminated = true
                        break
                    }
                }
                if (!terminated) return list
            }
            if (i >= bytes.size) break
            val lenByte = bytes[i].toInt() and 0xFF
            i++
            // Reject indefinite BER length (0x80)
            if (lenByte == 0x80) return list
            val length = if ((lenByte and 0x80) == 0) {
                lenByte
            } else {
                val numBytes = lenByte and 0x7F
                if (numBytes == 0 || numBytes > 4 || i + numBytes > bytes.size) return list
                var l = 0
                for (k in 0 until numBytes) {
                    l = (l shl 8) or (bytes[i].toInt() and 0xFF)
                    i++
                }
                // Reject overflow / negative lengths
                if (l < 0 || l < 128) return list
                l
            }
            if (length < 0 || length > bytes.size - i) return list
            val content = bytes.copyOfRange(i, i + length)
            i += length
            list += DerNode(first, tagClass, constructed, tagNumber, content)
        }
        return list
    }

    /**
     * Decodes a DER non-negative INTEGER (tag 2) or ENUMERATED (tag 10).
     * Returns null for wrong tags, constructed nodes, empty content, >4 value bytes,
     * or negative two's-complement values.
     */
    private fun derNonNegativeInt(node: DerNode, allowEnum: Boolean = false): Int? {
        val validTag = node.tagClass == 0 && !node.constructed &&
            (node.tagNumber == 2 || (allowEnum && node.tagNumber == 10))
        if (!validTag || node.content.isEmpty()) return null
        val bytes = node.content
        // Reject negative two's-complement encoding
        if ((bytes[0].toInt() and 0x80) != 0) return null
        // Allow 5 bytes only if leading byte is 0x00 sign-padding byte
        val start = if (bytes.size == 5 && bytes[0].toInt() == 0) 1 else 0
        if (bytes.size - start > 4) return null
        var v = 0
        for (idx in start until bytes.size) {
            v = (v shl 8) or (bytes[idx].toInt() and 0xFF)
        }
        return if (v < 0) null else v
    }

    private fun parseAttestationExtension(rawExtValue: ByteArray, expectedChallenge: ByteArray): ParsedAttestation {
        val outer = parseDerChildren(rawExtValue).firstOrNull() ?: return ParsedAttestation()
        if (!isOctetString(outer)) return ParsedAttestation()
        val rootSeq = parseDerChildren(outer.content).firstOrNull() ?: return ParsedAttestation()
        if (!isSequence(rootSeq)) return ParsedAttestation()
        val fields = parseDerChildren(rootSeq.content)
        if (fields.size < 8) return ParsedAttestation()

        val attestVer = derNonNegativeInt(fields[0]) ?: -1
        val attestSec = if (fields[1].tagClass == 0 && fields[1].tagNumber == 10) {
            derNonNegativeInt(fields[1], allowEnum = true) ?: -1
        } else -1
        val kmVer = derNonNegativeInt(fields[2]) ?: -1
        val kmSec = if (fields[3].tagClass == 0 && fields[3].tagNumber == 10) {
            derNonNegativeInt(fields[3], allowEnum = true) ?: -1
        } else -1
        val challengeMatched = isOctetString(fields[4]) &&
            MessageDigest.isEqual(fields[4].content, expectedChallenge)

        // Parse hardwareEnforced (fields[7]) STRICTLY BEFORE softwareEnforced (fields[6])
        val hwNodes = if (isSequence(fields[7])) parseDerChildren(fields[7].content) else emptyList()
        val swNodes = if (isSequence(fields[6])) parseDerChildren(fields[6].content) else emptyList()

        var locked: Boolean? = null
        var rotParsed = false
        var hwHadRotTag = false
        var rotFromHardware = false
        var vbState = -1
        var vbKeyHex = ""
        var vbHashHex = ""
        var osPatch = 0
        var bootPatch = 0
        var vendorPatch = 0

        fun processAuthList(nodes: List<DerNode>, fromHardware: Boolean) {
            for (node in nodes) {
                if (node.tagClass != 2 || !node.constructed) continue
                when (node.tagNumber) {
                    704 -> {
                        if (fromHardware) hwHadRotTag = true
                        // Never let softwareEnforced overwrite or substitute for hardwareEnforced [704]
                        if (rotParsed || (!fromHardware && hwHadRotTag)) continue
                        val rotSeq = parseDerChildren(node.content).firstOrNull()
                        if (rotSeq != null && isSequence(rotSeq)) {
                            val rotFields = parseDerChildren(rotSeq.content)
                            if (rotFields.size >= 3) {
                                if (isOctetString(rotFields[0])) {
                                    vbKeyHex = rotFields[0].content.joinToString("") { "%02x".format(it) }
                                }
                                // Strict DER BOOLEAN check: must be primitive universal tag 1 with exactly 1 byte
                                val boolNode = rotFields[1]
                                locked = if (boolNode.tagClass == 0 && boolNode.tagNumber == 1 &&
                                    !boolNode.constructed && boolNode.content.size == 1
                                ) {
                                    boolNode.content[0].toInt() != 0
                                } else {
                                    null
                                }
                                vbState = if (rotFields[2].tagClass == 0 && rotFields[2].tagNumber == 10) {
                                    derNonNegativeInt(rotFields[2], allowEnum = true) ?: -1
                                } else {
                                    -1
                                }
                                if (rotFields.size >= 4 && isOctetString(rotFields[3]) && rotFields[3].content.isNotEmpty()) {
                                    vbHashHex = rotFields[3].content.joinToString("") { "%02x".format(it) }
                                }
                                rotParsed = true
                                rotFromHardware = fromHardware
                            }
                        }
                    }
                    706 -> {
                        if (osPatch == 0) {
                            val inner = parseDerChildren(node.content).firstOrNull()
                            val parsedInt = inner?.let { derNonNegativeInt(it) } ?: 0
                            if (parsedInt > 0) osPatch = parsedInt
                        }
                    }
                    718 -> {
                        if (vendorPatch == 0) {
                            val inner = parseDerChildren(node.content).firstOrNull()
                            val parsedInt = inner?.let { derNonNegativeInt(it) } ?: 0
                            if (parsedInt > 0) vendorPatch = parsedInt
                        }
                    }
                    719 -> {
                        if (bootPatch == 0) {
                            val inner = parseDerChildren(node.content).firstOrNull()
                            val parsedInt = inner?.let { derNonNegativeInt(it) } ?: 0
                            if (parsedInt > 0) bootPatch = parsedInt
                        }
                    }
                }
            }
        }

        processAuthList(hwNodes, fromHardware = true)
        processAuthList(swNodes, fromHardware = false)

        return ParsedAttestation(
            attestationVersion = attestVer,
            attestationSecurityLevel = attestSec,
            keymasterVersion = kmVer,
            keymasterSecurityLevel = kmSec,
            challengeMatched = challengeMatched,
            deviceLocked = locked,
            rotFromHardware = rotFromHardware,
            verifiedBootState = vbState,
            verifiedBootKeyHex = vbKeyHex,
            verifiedBootHashHex = vbHashHex,
            osPatchLevel = osPatch,
            bootPatchLevel = bootPatch,
            vendorPatchLevel = vendorPatch
        )
    }
}
