/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.core

import java.net.URI
import java.net.URLDecoder
import java.nio.ByteBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** One-time codes as described in RFC 6238. */
class Totp
private constructor(
  private val secret: ByteArray,
  private val algorithm: String,
  private val digits: Int,
  val period: Int,
) {

  fun code(epochSeconds: Long): String {
    val mac = Mac.getInstance(algorithm).apply { init(SecretKeySpec(secret, algorithm)) }
    val hash = mac.doFinal(ByteBuffer.allocate(8).putLong(epochSeconds / period).array())
    val offset = hash.last().toInt() and 0x0F
    val number = ByteBuffer.wrap(hash, offset, 4).int and 0x7FFFFFFF
    var modulus = 1L
    repeat(digits) { modulus *= 10 }
    return (number % modulus).toString().padStart(digits, '0')
  }

  fun secondsLeft(epochSeconds: Long): Int = (period - epochSeconds % period).toInt()

  companion object {
    /** Returns null if [uri] is not a valid `otpauth://totp/` address. */
    fun parse(uri: String): Totp? = runCatching {
        val parsed = URI(uri.trim().replace(" ", "%20"))
        require(parsed.scheme == "otpauth" && parsed.host == "totp")
        val query =
          parsed.rawQuery.split('&').associate {
            it.substringBefore('=').lowercase() to
              URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
          }
        val algorithm = (query["algorithm"] ?: "SHA1").uppercase().replace("-", "")
        require(algorithm in setOf("SHA1", "SHA256", "SHA512"))
        val digits = query["digits"]?.toInt() ?: 6
        val period = query["period"]?.toInt() ?: 30
        require(digits in 6..9 && period > 0)
        Totp(base32(query.getValue("secret")), "Hmac$algorithm", digits, period)
      }
      .getOrNull()

    private fun base32(text: String): ByteArray {
      val clean = text.uppercase().filter { it != ' ' && it != '-' }.trimEnd('=')
      require(clean.isNotEmpty())
      var buffer = 0
      var bits = 0
      val result = java.io.ByteArrayOutputStream()
      for (c in clean) {
        val value = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".indexOf(c)
        require(value >= 0)
        buffer = (buffer shl 5 or value) and 0xFFFF
        bits += 5
        if (bits >= 8) {
          bits -= 8
          result.write(buffer shr bits and 0xFF)
        }
      }
      return result.toByteArray()
    }
  }
}
