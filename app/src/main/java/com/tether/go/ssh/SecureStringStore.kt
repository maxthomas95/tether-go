package com.tether.go.ssh

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.UserNotAuthenticatedException
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val ANDROID_KEYSTORE = "AndroidKeyStore"
private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
private const val AES_GCM_TAG_BITS = 128
private const val CIPHER_TEXT_VERSION = "v1"
private const val KEY_AUTH_VALIDITY_SECONDS = 300
private const val ACCESS_PROBE_KEY_ALIAS = "tether_go_credential_access_probe_v1"

class SecureStorageException(
  message: String,
  cause: Throwable? = null,
) : RuntimeException(message, cause)

interface StringCipher {
  fun encrypt(plaintext: String): String
  fun decrypt(ciphertext: String): String
}

class EncryptedStringPreferenceStore(
  private val backingStore: StringPreferenceStore,
  private val cipher: StringCipher,
) : StringPreferenceStore {
  override fun getString(key: String): String? {
    val encryptedValue = backingStore.getString(key) ?: return null
    return runCatching { cipher.decrypt(encryptedValue) }
      .getOrElse { error ->
        throw SecureStorageException("Encrypted preference value could not be read", error)
      }
  }

  override fun putString(key: String, value: String) {
    val encryptedValue = runCatching { cipher.encrypt(value) }
      .getOrElse { error ->
        throw SecureStorageException("Encrypted preference value could not be written", error)
      }
    backingStore.putString(key, encryptedValue)
  }

  override fun removeString(key: String) {
    backingStore.removeString(key)
  }
}

class AndroidKeystoreAesGcmStringCipher(
  private val keyAlias: String,
) : StringCipher {
  override fun encrypt(plaintext: String): String {
    val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, authBoundAesKey(keyAlias))
    val iv = cipher.iv
    val encryptedBytes = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
    return listOf(
      CIPHER_TEXT_VERSION,
      iv.encodeUrlBase64(),
      encryptedBytes.encodeUrlBase64(),
    ).joinToString(separator = ":")
  }

  override fun decrypt(ciphertext: String): String {
    val fields = ciphertext.split(':')
    require(fields.size == 3 && fields[0] == CIPHER_TEXT_VERSION) {
      "Unsupported encrypted value format"
    }
    val iv = fields[1].decodeUrlBase64()
    val encryptedBytes = fields[2].decodeUrlBase64()
    val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
    cipher.init(
      Cipher.DECRYPT_MODE,
      authBoundAesKey(keyAlias),
      GCMParameterSpec(AES_GCM_TAG_BITS, iv),
    )
    return String(cipher.doFinal(encryptedBytes), StandardCharsets.UTF_8)
  }
}

/**
 * The Keystore key behind [keyAlias], created on first use. Every credential
 * key shares one policy: usable only for [KEY_AUTH_VALIDITY_SECONDS] after the
 * user unlocks the device or passes the system credential prompt.
 */
private fun authBoundAesKey(keyAlias: String): SecretKey {
  val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
  val existingKey = keyStore.getKey(keyAlias, null) as? SecretKey
  if (existingKey != null) return existingKey

  val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
  keyGenerator.init(
    KeyGenParameterSpec.Builder(
      keyAlias,
      KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
    )
      .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
      .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
      .setKeySize(256)
      .setUserAuthenticationRequired(true)
      .applyUserAuthenticationParameters()
      .build(),
  )
  return keyGenerator.generateKey()
}

/**
 * Asks the Keystore whether a credential key could be used right now, without
 * touching any stored credential. It initializes a cipher with a throwaway key
 * that has the same policy as the real ones; authorization is per device
 * authentication, not per key, so the answer holds for all of them.
 */
class KeystoreCredentialAccessProbe(
  private val isDeviceSecure: () -> Boolean,
) : CredentialAccessProbe {
  override fun check(): CredentialAccess {
    if (!isDeviceSecure()) return CredentialAccess.NoScreenLock
    return try {
      initProbeCipher()
      CredentialAccess.Ready
    } catch (_: UserNotAuthenticatedException) {
      CredentialAccess.Locked
    } catch (_: KeyPermanentlyInvalidatedException) {
      // The screen lock was replaced since the probe key was made.
      recreateProbeKey()
    } catch (_: Exception) {
      // Unknown Keystore state: let the real operation run and report its own error.
      CredentialAccess.Ready
    }
  }

  private fun initProbeCipher() {
    Cipher.getInstance(AES_GCM_TRANSFORMATION)
      .init(Cipher.ENCRYPT_MODE, authBoundAesKey(ACCESS_PROBE_KEY_ALIAS))
  }

  private fun recreateProbeKey(): CredentialAccess = try {
    KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }.deleteEntry(ACCESS_PROBE_KEY_ALIAS)
    initProbeCipher()
    CredentialAccess.Ready
  } catch (_: UserNotAuthenticatedException) {
    CredentialAccess.Locked
  } catch (_: Exception) {
    CredentialAccess.Ready
  }
}

private fun KeyGenParameterSpec.Builder.applyUserAuthenticationParameters(): KeyGenParameterSpec.Builder {
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
    setUserAuthenticationParameters(
      KEY_AUTH_VALIDITY_SECONDS,
      KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL,
    )
  } else {
    @Suppress("DEPRECATION")
    setUserAuthenticationValidityDurationSeconds(KEY_AUTH_VALIDITY_SECONDS)
  }
  return this
}

private fun ByteArray.encodeUrlBase64(): String =
  Base64.getUrlEncoder().withoutPadding().encodeToString(this)

private fun String.decodeUrlBase64(): ByteArray =
  Base64.getUrlDecoder().decode(this)
