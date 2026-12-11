package ai.typhoon.app.security

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import java.security.MessageDigest
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton
import dagger.hilt.android.qualifiers.ApplicationContext

/**
 * Local authentication for Typhoon: biometrics when available, with an
 * optional salted PIN fallback. No secret ever leaves the device.
 */
@Singleton
class AppLock @Inject constructor(
    private val keyStore: SecureKeyStore,
    @ApplicationContext private val context: Context,
) {
    enum class Capability { BIOMETRIC_STRONG, BIOMETRIC_WEAK, DEVICE_CREDENTIAL, NONE }

    fun capability(): Capability {
        val manager = BiometricManager.from(context)
        return when {
            manager.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG,
            ) == BiometricManager.BIOMETRIC_SUCCESS -> Capability.BIOMETRIC_STRONG

            manager.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_WEAK,
            ) == BiometricManager.BIOMETRIC_SUCCESS -> Capability.BIOMETRIC_WEAK

            manager.canAuthenticate(
                BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            ) == BiometricManager.BIOMETRIC_SUCCESS -> Capability.DEVICE_CREDENTIAL

            else -> Capability.NONE
        }
    }

    fun hasPin(): Boolean = keyStore.has(SecureKeyStore.ALIAS_APP_PIN)

    /** Replace the PIN; the old one is destroyed. */
    fun setPin(pin: String): Boolean {
        if (pin.length < 4 || !pin.all { it.isDigit() }) return false
        keyStore.put(SecureKeyStore.ALIAS_APP_PIN, hashPin(pin))
        return true
    }

    fun verifyPin(pin: String): Boolean {
        val stored = keyStore.get(SecureKeyStore.ALIAS_APP_PIN) ?: return false
        val (saltHex, expectedHex) = stored.split(":").ifEmpty { return false }
            .let { if (it.size == 2) it[0] to it[1] else return false }
        val actual = pbkdf2(pin, hexToBytes(saltHex))
        return MessageDigest.isEqual(actual, hexToBytes(expectedHex))
    }

    fun clearPin() = keyStore.remove(SecureKeyStore.ALIAS_APP_PIN)

    /**
     * Show the system biometric prompt. [onResult] receives true only on a
     * successful match; cancelling or erroring reports false.
     */
    fun promptBiometric(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        negativeLabel: String,
        onResult: (Boolean) -> Unit,
    ) {
        val allowed = when (capability()) {
            Capability.BIOMETRIC_STRONG ->
                BiometricManager.Authenticators.BIOMETRIC_STRONG
            Capability.BIOMETRIC_WEAK ->
                BiometricManager.Authenticators.BIOMETRIC_WEAK
            Capability.DEVICE_CREDENTIAL ->
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
            Capability.NONE -> {
                onResult(false)
                return
            }
        }
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onResult(true)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onResult(false)
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(allowed)
            .apply {
                if (allowed != BiometricManager.Authenticators.DEVICE_CREDENTIAL) {
                    setNegativeButtonText(negativeLabel)
                }
            }
            .build()
        prompt.authenticate(info)
    }

    private fun hashPin(pin: String): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = pbkdf2(pin, salt)
        return bytesToHex(salt) + ":" + bytesToHex(hash)
    }

    private fun pbkdf2(pin: String, salt: ByteArray, iterations: Int = 20_000): ByteArray {
        val spec = javax.crypto.spec.PBEKeySpec(pin.toCharArray(), salt, iterations, 256)
        return javax.crypto.SecretKeyFactory
            .getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(spec).encoded
    }

    private fun bytesToHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    private fun hexToBytes(hex: String): ByteArray {
        if (hex.length % 2 != 0) return ByteArray(0)
        return ByteArray(hex.length / 2) { i ->
            hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}
