package ai.typhoon.app.security

import android.content.Context
import android.content.SharedPreferences
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.GeneralSecurityException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Stores small secrets (API keys, tokens) at rest.
 *
 * Design:
 *  - Tink AES256-GCM keyset encrypts each value.
 *  - The keyset itself is encrypted by a master key that lives in the
 *    Android Keystore (hardware-backed where available).
 *  - The encrypted keyset is persisted in a private SharedPreferences file.
 *
 * Nothing here is ever written to logs, files, or cloud backup
 * (see res/xml/backup_rules.xml — the whole domain is excluded).
 */
@Singleton
class SecureKeyStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val prefs: SharedPreferences by lazy {
        context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
    }

    private val aead: Aead by lazy { buildAead() }

    private fun buildAead(): Aead {
        // Idempotent: safe if the configuration was already registered.
        AeadConfig.register()
        val manager = AndroidKeysetManager.Builder()
            .withSharedPref(context, KEYSET_NAME, PREFS_FILE)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
        return manager.keysetHandle.getPrimitive(Aead::class.java)
    }

    /** Encrypt and persist [value] under [alias]. */
    fun put(alias: String, value: String) {
        try {
            val cipher = aead.encrypt(value.toByteArray(Charsets.UTF_8), alias.toByteArray())
            prefs.edit().putString(alias, android.util.Base64.encodeToString(cipher, android.util.Base64.NO_WRAP)).apply()
        } catch (e: GeneralSecurityException) {
            throw SecurityException("Unable to store secret '$alias'", e)
        }
    }

    /** Decrypt the value for [alias], or null when absent/unreadable. */
    fun get(alias: String): String? {
        val encoded = prefs.getString(alias, null) ?: return null
        return try {
            val cipher = android.util.Base64.decode(encoded, android.util.Base64.NO_WRAP)
            String(aead.decrypt(cipher, alias.toByteArray()), Charsets.UTF_8)
        } catch (e: GeneralSecurityException) {
            null
        }
    }

    fun has(alias: String): Boolean = prefs.contains(alias)

    fun remove(alias: String) {
        prefs.edit().remove(alias).apply()
    }

    /** Wipe every stored secret (used by "erase all data"). */
    fun clear() {
        prefs.edit().clear().apply()
    }

    /** Mask a secret for display, e.g. "sk-…p9Qf". */
    fun masked(alias: String): String? = get(alias)?.let { secret ->
        if (secret.length <= 8) "••••" else "${secret.take(4)}…${secret.takeLast(4)}"
    }

    companion object {
        private const val PREFS_FILE = "typhoon_secure_prefs"
        private const val KEYSET_NAME = "typhoon_keyset"
        private const val MASTER_KEY_URI = "android-keystore://typhoon_master_key"

        const val ALIAS_GEMINI = "gemini_api_key"
        const val ALIAS_WEATHER = "openweather_api_key"
        const val ALIAS_NEWS = "news_api_key"
        const val ALIAS_APP_PIN = "app_lock_pin_hash"
    }
}
