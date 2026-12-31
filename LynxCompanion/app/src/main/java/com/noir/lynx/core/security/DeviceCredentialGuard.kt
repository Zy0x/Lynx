package com.noir.lynx.core.security

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.ContextWrapper
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.noir.lynx.core.security.DeviceCredentialGuard.findActivity

enum class CredentialAuthResult {
    SUCCESS,
    CANCELLED,
    ERROR,
    NO_DEVICE_CREDENTIAL
}

enum class CredentialAuthStrategy {
    NO_DEVICE_CREDENTIAL,
    BIOMETRIC_PROMPT_API_30,
    BIOMETRIC_PROMPT_API_29,
    KEYGUARD_INTENT_LEGACY
}

data class CredentialAuthOutcome(
    val result: CredentialAuthResult,
    val message: String? = null
)

/**
 * Zero-dependency device lockscreen / biometric credential guard (API 26–35).
 * Works directly with ComponentActivity without pulling in androidx.biometric.
 */
object DeviceCredentialGuard {
    const val DEFAULT_UNLOCK_TTL_MS: Long = 60_000L

    fun decideStrategy(sdkInt: Int, isDeviceSecure: Boolean): CredentialAuthStrategy {
        if (!isDeviceSecure) return CredentialAuthStrategy.NO_DEVICE_CREDENTIAL
        return when {
            sdkInt >= Build.VERSION_CODES.R -> CredentialAuthStrategy.BIOMETRIC_PROMPT_API_30
            sdkInt == Build.VERSION_CODES.Q -> CredentialAuthStrategy.BIOMETRIC_PROMPT_API_29
            else -> CredentialAuthStrategy.KEYGUARD_INTENT_LEGACY
        }
    }

    fun isUnlockSessionFresh(
        unlockedAtMs: Long,
        nowMs: Long,
        ttlMs: Long = DEFAULT_UNLOCK_TTL_MS
    ): Boolean {
        if (unlockedAtMs <= 0L) return false
        val elapsed = nowMs - unlockedAtMs
        return elapsed in 0L..ttlMs
    }

    fun isDeviceSecure(context: Context): Boolean {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return false
        return runCatching { km.isDeviceSecure }.getOrDefault(false)
    }

    fun Context.findActivity(): Activity? {
        var cur: Context? = this
        while (cur is ContextWrapper) {
            if (cur is Activity) return cur
            cur = cur.baseContext
        }
        return null
    }
}

@Stable
class DeviceCredentialRequester internal constructor(
    private val launchBlock: (title: String, subtitle: String, onOutcome: (CredentialAuthOutcome) -> Unit) -> Unit,
    private val inFlightReader: () -> Boolean
) {
    fun request(
        title: String,
        subtitle: String,
        onOutcome: (CredentialAuthOutcome) -> Unit
    ) = launchBlock(title, subtitle, onOutcome)

    fun isPromptInFlight(): Boolean = inFlightReader()
}

private class CredentialPromptHolder {
    var inFlight: Boolean = false
    var cancellationSignal: CancellationSignal? = null
    var pendingCallback: ((CredentialAuthOutcome) -> Unit)? = null

    fun finish(outcome: CredentialAuthOutcome) {
        inFlight = false
        cancellationSignal = null
        val cb = pendingCallback
        pendingCallback = null
        cb?.invoke(outcome)
    }

    fun cancelActive() {
        inFlight = false
        val sig = cancellationSignal
        cancellationSignal = null
        pendingCallback = null
        runCatching { sig?.cancel() }
    }
}

@Composable
fun rememberDeviceCredentialRequester(): DeviceCredentialRequester {
    val context = LocalContext.current
    val holder = remember { CredentialPromptHolder() }

    val legacyLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { activityResult ->
        val outcome = if (activityResult.resultCode == Activity.RESULT_OK) {
            CredentialAuthOutcome(CredentialAuthResult.SUCCESS)
        } else {
            CredentialAuthOutcome(CredentialAuthResult.CANCELLED)
        }
        holder.finish(outcome)
    }

    DisposableEffect(Unit) {
        onDispose { holder.cancelActive() }
    }

    return remember(context, legacyLauncher) {
        DeviceCredentialRequester(
            launchBlock = { title, subtitle, onOutcome ->
                if (holder.inFlight) return@DeviceCredentialRequester
                val strategy = DeviceCredentialGuard.decideStrategy(
                    sdkInt = Build.VERSION.SDK_INT,
                    isDeviceSecure = DeviceCredentialGuard.isDeviceSecure(context)
                )
                if (strategy == CredentialAuthStrategy.NO_DEVICE_CREDENTIAL) {
                    onOutcome(CredentialAuthOutcome(CredentialAuthResult.NO_DEVICE_CREDENTIAL))
                    return@DeviceCredentialRequester
                }

                val activity = context.findActivity()
                if (activity == null || activity.isFinishing || activity.isDestroyed) {
                    onOutcome(CredentialAuthOutcome(CredentialAuthResult.ERROR, "Activity unavailable"))
                    return@DeviceCredentialRequester
                }

                fun launchKeyguardFallback(): Boolean {
                    val km = activity.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager ?: return false
                    @Suppress("DEPRECATION")
                    val intent = runCatching {
                        km.createConfirmDeviceCredentialIntent(title, subtitle)
                    }.getOrNull() ?: return false
                    holder.pendingCallback = onOutcome
                    holder.inFlight = true
                    return runCatching {
                        legacyLauncher.launch(intent)
                        true
                    }.getOrElse {
                        holder.finish(CredentialAuthOutcome(CredentialAuthResult.ERROR, it.message))
                        false
                    }
                }

                if (strategy == CredentialAuthStrategy.KEYGUARD_INTENT_LEGACY) {
                    if (!launchKeyguardFallback()) {
                        onOutcome(CredentialAuthOutcome(CredentialAuthResult.NO_DEVICE_CREDENTIAL))
                    }
                    return@DeviceCredentialRequester
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val signal = CancellationSignal()
                    holder.cancellationSignal = signal
                    holder.pendingCallback = onOutcome
                    holder.inFlight = true
                    val started = runCatching {
                        val builder = BiometricPrompt.Builder(activity)
                            .setTitle(title)
                            .setSubtitle(subtitle)
                        if (strategy == CredentialAuthStrategy.BIOMETRIC_PROMPT_API_30 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            builder.setAllowedAuthenticators(
                                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
                            )
                        } else {
                            @Suppress("DEPRECATION")
                            builder.setDeviceCredentialAllowed(true)
                        }
                        val prompt = builder.build()
                        val executor = ContextCompat.getMainExecutor(activity)
                        prompt.authenticate(
                            signal,
                            executor,
                            object : BiometricPrompt.AuthenticationCallback() {
                                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                                    holder.finish(CredentialAuthOutcome(CredentialAuthResult.SUCCESS))
                                }

                                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                                    val mapped = when (errorCode) {
                                        BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED,
                                        BiometricPrompt.BIOMETRIC_ERROR_CANCELED -> CredentialAuthResult.CANCELLED
                                        BiometricPrompt.BIOMETRIC_ERROR_NO_DEVICE_CREDENTIAL -> CredentialAuthResult.NO_DEVICE_CREDENTIAL
                                        else -> CredentialAuthResult.ERROR
                                    }
                                    holder.finish(
                                        CredentialAuthOutcome(
                                            result = mapped,
                                            message = errString?.toString()?.takeIf { it.isNotBlank() }
                                        )
                                    )
                                }

                                override fun onAuthenticationFailed() {
                                    // Single bad attempt while prompt stays open; keep waiting.
                                }
                            }
                        )
                        true
                    }.getOrDefault(false)

                    if (!started) {
                        holder.inFlight = false
                        holder.cancellationSignal = null
                        holder.pendingCallback = null
                        if (!launchKeyguardFallback()) {
                            onOutcome(CredentialAuthOutcome(CredentialAuthResult.ERROR, "BiometricPrompt unavailable"))
                        }
                    }
                }
            },
            inFlightReader = { holder.inFlight }
        )
    }
}
