package de.flkaiser.cloudsplit.nextcloud

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import de.flkaiser.cloudsplit.api.AppPasswordLogin
import de.flkaiser.cloudsplit.link.NextcloudAccount
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Accounts Cloudsplit logged in to itself (Login Flow v2). The app passwords are encrypted with a key
 * in the Android Keystore, which never leaves the device; the file is excluded from backups because
 * a restored copy couldn't be decrypted anyway.
 */
class AppPasswordLogins(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _logins = MutableStateFlow(load())

    val logins: StateFlow<List<AppPasswordLogin>> = _logins.asStateFlow()

    /** The logged-in accounts, to offer them for joining projects. */
    val accounts: Flow<List<NextcloudAccount>> = logins.map { list -> list.map { it.account } }

    fun get(accountName: String): AppPasswordLogin? = _logins.value.firstOrNull { it.account.name == accountName }

    /** Adds the login, or replaces the one of the same account. */
    @Synchronized
    fun save(login: AppPasswordLogin) {
        store(_logins.value.filterNot { it.account.name == login.account.name } + login)
    }

    @Synchronized
    fun remove(accountName: String) {
        store(_logins.value.filterNot { it.account.name == accountName })
    }

    private fun store(logins: List<AppPasswordLogin>) {
        val stored = logins.map {
            Stored(it.serverUrl, it.loginName, it.userId, encrypt(it.appPassword))
        }
        prefs.edit().putString(KEY_LOGINS, json.encodeToString(ListSerializer(Stored.serializer()), stored)).apply()
        _logins.value = logins
    }

    private fun load(): List<AppPasswordLogin> {
        val text = prefs.getString(KEY_LOGINS, null) ?: return emptyList()
        val stored = runCatching { json.decodeFromString(ListSerializer(Stored.serializer()), text) }
            .getOrDefault(emptyList())
        // A login whose password can't be decrypted (key gone) is useless; the user logs in again.
        return stored.mapNotNull { entry ->
            decrypt(entry.encryptedPassword)?.let { AppPasswordLogin(entry.serverUrl, entry.loginName, it, entry.userId) }
        }
    }

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply {
            init(
                KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
        }.generateKey()
    }

    /** IV followed by the ciphertext, Base64. */
    private fun encrypt(text: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val bytes = cipher.iv + cipher.doFinal(text.encodeToByteArray())
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun decrypt(text: String): String? = runCatching {
        val bytes = Base64.decode(text, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
        }
        cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES).decodeToString()
    }.getOrNull()

    @Serializable
    private class Stored(
        val serverUrl: String,
        val loginName: String,
        val userId: String,
        val encryptedPassword: String,
    )

    private companion object {
        /** Also named in the backup rules (res/xml). */
        const val PREFS_NAME = "nextcloud_logins"
        const val KEY_LOGINS = "logins"
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "nextcloud_logins"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        val json = Json { ignoreUnknownKeys = true }
    }
}
