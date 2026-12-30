/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.io.File
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Secrets encrypted with keys that never leave the secure hardware of the phone.
 *
 * The server password can be read by the app at any time. Passphrases need a fingerprint for each
 * use, and become unreadable when somebody adds another fingerprint.
 */
class Secrets(context: Context) {
  private val dir = File(context.filesDir, "secrets").apply { mkdirs() }
  private val keyStore by lazy { KeyStore.getInstance(ANDROID).apply { load(null) } }

  fun has(name: String) = File(dir, name).exists()

  fun put(name: String, value: String) {
    if (value.isEmpty()) return remove(name)
    store(name, cipher(Cipher.ENCRYPT_MODE, key(GENERAL_KEY, false)), value.toByteArray())
  }

  fun get(name: String): String? {
    if (!has(name)) return null
    val (iv, data) = load(name)
    return runCatching {
        String(cipher(Cipher.DECRYPT_MODE, key(GENERAL_KEY, false), iv).doFinal(data))
      }
      .getOrNull()
  }

  fun remove(name: String) {
    File(dir, name).delete()
  }

  fun hasPassphrase(fingerprint: String) = has(passphraseName(fingerprint))

  /** A cipher that has to be unlocked with a fingerprint before it is given to [savePassphrase]. */
  fun cipherToSave(fingerprint: String): Cipher {
    forgetPassphrase(fingerprint) // a new key, because the old one may have been invalidated
    return cipher(Cipher.ENCRYPT_MODE, key(passphraseName(fingerprint), true))
  }

  /** The [passphrase] is already locked with a PIN if [hasPin]. */
  fun savePassphrase(fingerprint: String, cipher: Cipher, passphrase: ByteArray, hasPin: Boolean) {
    if (hasPin) File(dir, pinName(fingerprint)).writeText("0")
    store(passphraseName(fingerprint), cipher, passphrase)
  }

  /** Whether a PIN is needed after the fingerprint. */
  fun hasPin(fingerprint: String) = has(pinName(fingerprint))

  /** How often a wrong PIN was entered. It is kept in a file, so that restarting the app does not help. */
  fun failedPins(fingerprint: String): Int =
    File(dir, pinName(fingerprint)).readText().toIntOrNull() ?: Int.MAX_VALUE

  fun setFailedPins(fingerprint: String, count: Int) = File(dir, pinName(fingerprint)).writeText("$count")

  /** Returns null if the fingerprints of the phone have changed and the passphrase is needed. */
  fun cipherToLoad(fingerprint: String): Cipher? =
    try {
      val (iv, _) = load(passphraseName(fingerprint))
      cipher(Cipher.DECRYPT_MODE, key(passphraseName(fingerprint), true), iv)
    } catch (_: KeyPermanentlyInvalidatedException) {
      forgetPassphrase(fingerprint)
      null
    }

  /** As it was given to [savePassphrase]. */
  fun loadPassphrase(fingerprint: String, cipher: Cipher): ByteArray =
    cipher.doFinal(load(passphraseName(fingerprint)).second)

  fun forgetPassphrase(fingerprint: String) {
    remove(passphraseName(fingerprint))
    remove(pinName(fingerprint))
    keyStore.deleteEntry(passphraseName(fingerprint))
  }

  fun forgetPassphrases() =
    dir.list().orEmpty().filter { it.startsWith(PASSPHRASE) }.forEach { forgetPassphrase(it.removePrefix(PASSPHRASE)) }

  private fun passphraseName(fingerprint: String) = PASSPHRASE + fingerprint

  private fun pinName(fingerprint: String) = "pin-$fingerprint"

  private fun cipher(mode: Int, key: SecretKey, iv: ByteArray? = null): Cipher =
    Cipher.getInstance("AES/GCM/NoPadding").apply {
      if (iv == null) init(mode, key) else init(mode, key, GCMParameterSpec(128, iv))
    }

  private fun store(name: String, cipher: Cipher, value: ByteArray) {
    val data = cipher.doFinal(value)
    val file = File(dir, name)
    val temp = File(dir, "$name.new")
    temp.writeBytes(byteArrayOf(cipher.iv.size.toByte()) + cipher.iv + data)
    check(temp.renameTo(file)) { "Could not save the secret" }
  }

  private fun load(name: String): Pair<ByteArray, ByteArray> {
    val buffer = ByteBuffer.wrap(File(dir, name).readBytes())
    val iv = ByteArray(buffer.get().toInt()).also(buffer::get)
    return iv to ByteArray(buffer.remaining()).also(buffer::get)
  }

  private fun key(alias: String, needsFingerprint: Boolean): SecretKey {
    (keyStore.getKey(alias, null) as? SecretKey)?.let { return it }
    val purposes = KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
    val spec =
      KeyGenParameterSpec.Builder(alias, purposes)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setKeySize(256)
    if (needsFingerprint) {
      spec.setUserAuthenticationRequired(true).setInvalidatedByBiometricEnrollment(true)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
        spec.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
    }
    return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID)
      .apply { init(spec.build()) }
      .generateKey()
  }

  private companion object {
    const val ANDROID = "AndroidKeyStore"
    const val GENERAL_KEY = "secrets"
    const val PASSPHRASE = "passphrase-"
  }
}
