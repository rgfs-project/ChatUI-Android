package com.rgfs.chatui.online

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Where secrets are kept encrypted; the key that encrypts them never leaves the phone's keystore. */
interface Secrets {
    /** Which secrets are saved, by name (never their values). */
    val saved: StateFlow<Set<String>>
    fun get(name: String): String?
    fun put(name: String, value: String)
    fun remove(name: String)

    companion object {
        const val CLAUDE_API_KEY = "claude_api_key"
    }
}

/**
 * Secrets encrypted with AES-GCM under a key in the Android Keystore, stored in private
 * preferences that backups leave out. Only this app, on this phone, can read them back.
 */
class KeystoreSecrets(context: Context) : Secrets {
    private val prefs = context.getSharedPreferences("secrets", Context.MODE_PRIVATE)
    private val _saved = MutableStateFlow(prefs.all.keys.toSet())
    override val saved: StateFlow<Set<String>> = _saved.asStateFlow()

    override fun get(name: String): String? {
        val stored = prefs.getString(name, null) ?: return null
        return runCatching {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV_BYTES))
            String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES), Charsets.UTF_8)
        }.getOrNull()
    }

    override fun put(name: String, value: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val sealed = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        prefs.edit().putString(name, Base64.encodeToString(sealed, Base64.NO_WRAP)).apply()
        _saved.value = _saved.value + name
    }

    override fun remove(name: String) {
        prefs.edit().remove(name).apply()
        _saved.value = _saved.value - name
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    companion object {
        private const val KEYSTORE = "AndroidKeyStore"
        private const val ALIAS = "chatui_secrets"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_BYTES = 12
    }
}

/** For tests and previews: kept in memory only. */
class InMemorySecrets : Secrets {
    private val values = mutableMapOf<String, String>()
    private val _saved = MutableStateFlow<Set<String>>(emptySet())
    override val saved: StateFlow<Set<String>> = _saved.asStateFlow()
    override fun get(name: String) = values[name]
    override fun put(name: String, value: String) { values[name] = value; _saved.value = values.keys.toSet() }
    override fun remove(name: String) { values.remove(name); _saved.value = values.keys.toSet() }
}
