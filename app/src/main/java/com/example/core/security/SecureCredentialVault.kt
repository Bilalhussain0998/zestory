package com.example.core.security

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class StoredSessionSecrets(
  val sessionId: String,
  val accessToken: String? = null,
  val refreshToken: String? = null,
  val lastUpdatedMillis: Long = System.currentTimeMillis(),
)

/**
 * Abstract credential/session vault interface.
 * Implementations must never expose plaintext secrets in logs, DataStore, backups, or exports.
 */
interface SecureCredentialVault {
  fun storeSessionTokens(secrets: StoredSessionSecrets): Boolean
  fun readSessionTokens(sessionId: String): StoredSessionSecrets?
  fun clearSessionTokens(sessionId: String)
  fun clearAllSecrets()
  fun isHardwareBackedOrKeystoreEncrypted(): Boolean
  fun computeSafeTokenFingerprint(token: String): String
}

/**
 * Android Keystore AES-256-GCM backed vault stored inside `zestory_secure_auth_vault`
 * (excluded from Android Auto Backup & device-to-device data extraction rules).
 */
class AndroidKeystoreCredentialVault(
  context: Context,
) : SecureCredentialVault {
  private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  override fun isHardwareBackedOrKeystoreEncrypted(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.M

  override fun storeSessionTokens(secrets: StoredSessionSecrets): Boolean {
    return runCatching {
      val serialized = listOf(
        secrets.sessionId,
        secrets.accessToken.orEmpty(),
        secrets.refreshToken.orEmpty(),
        secrets.lastUpdatedMillis.toString(),
      ).joinToString(DELIMITER)

      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
      val iv = cipher.iv
      val ciphertext = cipher.doFinal(serialized.toByteArray(StandardCharsets.UTF_8))
      val encoded = "${Base64.encodeToString(iv, Base64.NO_WRAP)}:${Base64.encodeToString(ciphertext, Base64.NO_WRAP)}"
      prefs.edit().putString(keyForSession(secrets.sessionId), encoded).commit()
    }.getOrDefault(false)
  }

  override fun readSessionTokens(sessionId: String): StoredSessionSecrets? {
    val encoded = prefs.getString(keyForSession(sessionId), null) ?: return null
    return runCatching {
      val parts = encoded.split(":", limit = 2)
      if (parts.size != 2) return null
      val iv = Base64.decode(parts[0], Base64.NO_WRAP)
      val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)
      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
      val plain = String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
      val fields = plain.split(DELIMITER)
      if (fields.size < 4) return null
      StoredSessionSecrets(
        sessionId = fields[0],
        accessToken = fields[1].takeIf { it.isNotEmpty() },
        refreshToken = fields[2].takeIf { it.isNotEmpty() },
        lastUpdatedMillis = fields[3].toLongOrNull() ?: 0L,
      )
    }.getOrNull()
  }

  override fun clearSessionTokens(sessionId: String) {
    prefs.edit().remove(keyForSession(sessionId)).apply()
  }

  override fun clearAllSecrets() {
    prefs.edit().clear().apply()
    runCatching {
      val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
      if (ks.containsAlias(KEY_ALIAS)) {
        ks.deleteEntry(KEY_ALIAS)
      }
    }
  }

  override fun computeSafeTokenFingerprint(token: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(token.toByteArray(StandardCharsets.UTF_8))
    return digest.take(6).joinToString("") { "%02x".format(it) }
  }

  private fun getOrCreateSecretKey(): SecretKey {
    val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
    val existing = ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
    if (existing != null) return existing.secretKey

    val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
    val spec = KeyGenParameterSpec.Builder(
      KEY_ALIAS,
      KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
    )
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
      .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
      .setKeySize(256)
      .setRandomizedEncryptionRequired(true)
      .build()
    keyGen.init(spec)
    return keyGen.generateKey()
  }

  private fun keyForSession(sessionId: String): String = "session_blob_${sessionId.trim()}"

  private companion object {
    const val PREFS_NAME = "zestory_secure_auth_vault"
    const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    const val KEY_ALIAS = "zestory_auth_vault_aes_key_v1"
    const val TRANSFORMATION = "AES/GCM/NoPadding"
    const val GCM_TAG_BITS = 128
    const val DELIMITER = "\u001F"
  }
}

/**
 * Pure JVM test double storing tokens in memory (never written to disk).
 */
class InMemoryCredentialVault : SecureCredentialVault {
  private val entries = mutableMapOf<String, StoredSessionSecrets>()

  override fun storeSessionTokens(secrets: StoredSessionSecrets): Boolean {
    entries[secrets.sessionId] = secrets
    return true
  }

  override fun readSessionTokens(sessionId: String): StoredSessionSecrets? = entries[sessionId]

  override fun clearSessionTokens(sessionId: String) {
    entries.remove(sessionId)
  }

  override fun clearAllSecrets() {
    entries.clear()
  }

  override fun isHardwareBackedOrKeystoreEncrypted(): Boolean = true

  override fun computeSafeTokenFingerprint(token: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(token.toByteArray(StandardCharsets.UTF_8))
    return digest.take(6).joinToString("") { "%02x".format(it) }
  }
}
