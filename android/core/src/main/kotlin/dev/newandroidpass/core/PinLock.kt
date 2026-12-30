/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.core

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypts a secret with a PIN.
 *
 * A PIN is short, so this is only safe inside of something else that is encrypted, together with a
 * limit on the number of tries.
 */
object PinLock {
  const val MIN_LENGTH = 4
  const val MAX_LENGTH = 12

  private const val ITERATIONS = 200_000
  private const val SALT = 16
  private const val IV = 12

  /** What is wrong with a new PIN, or null if it can be used. */
  fun problem(pin: String): String? =
    when {
      pin.any { it !in '0'..'9' } -> "Use digits only."
      pin.length !in MIN_LENGTH..MAX_LENGTH -> "Use $MIN_LENGTH to $MAX_LENGTH digits."
      // 1111, 1234 and 4321
      pin.zipWithNext { a, b -> b - a }.toSet().let { it.size == 1 && it.first() in -1..1 } ->
        "That PIN is too easy to guess."
      else -> null
    }

  fun lock(secret: ByteArray, pin: CharArray): ByteArray {
    val random = SecureRandom()
    val salt = ByteArray(SALT).also(random::nextBytes)
    val iv = ByteArray(IV).also(random::nextBytes)
    return salt + iv + cipher(Cipher.ENCRYPT_MODE, pin, salt, iv).doFinal(secret)
  }

  /** Returns null if the PIN is wrong. */
  fun open(data: ByteArray, pin: CharArray): ByteArray? {
    if (data.size < SALT + IV) throw GeneralSecurityException("The data is too short")
    val iv = data.copyOfRange(SALT, SALT + IV)
    return try {
      cipher(Cipher.DECRYPT_MODE, pin, data.copyOf(SALT), iv).doFinal(data, SALT + IV, data.size - SALT - IV)
    } catch (_: AEADBadTagException) {
      null
    }
  }

  private fun cipher(mode: Int, pin: CharArray, salt: ByteArray, iv: ByteArray): Cipher {
    val spec = PBEKeySpec(pin, salt, ITERATIONS, 256)
    val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    spec.clearPassword()
    return Cipher.getInstance("AES/GCM/NoPadding").apply {
      init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
    }
  }
}
