/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.core

import java.util.Base64

/**
 * Checks whether a file is a complete OpenPGP message without needing the key.
 *
 * This finds what damages entries in practice: empty files, Git conflict markers and files that
 * were cut off. It cannot detect flipped bits inside the encrypted data, decryption does that.
 */
object EntryInspector {

  sealed interface Result

  /** [recipients] are the 16 digit IDs of the (sub)keys that can open the message. */
  data class Intact(val recipients: List<String>) : Result

  data class Damaged(val reason: String) : Result

  fun inspect(data: ByteArray): Result {
    if (data.isEmpty()) return Damaged("the file is empty")
    if (data.all { it == 0.toByte() }) return Damaged("the file only contains zeros")
    val start = String(data, 0, minOf(data.size, 64), Charsets.ISO_8859_1).trimStart()
    if (start.startsWith("<<<<<<<")) return Damaged("the file contains Git conflict markers")
    return try {
      walk(if (start.startsWith("-----BEGIN")) dearmor(data) else data)
    } catch (e: Broken) {
      Damaged(e.message!!)
    }
  }

  fun isIntact(data: ByteArray) = inspect(data) is Intact

  private class Broken(reason: String) : Exception(reason)

  private fun dearmor(data: ByteArray): ByteArray {
    val lines = String(data, Charsets.ISO_8859_1).trim().lines().map { it.trim() }
    if (lines.any { it.startsWith("<<<<<<<") || it.startsWith(">>>>>>>") })
      throw Broken("the file contains Git conflict markers")
    if (lines.first() != "-----BEGIN PGP MESSAGE-----") throw Broken("not an encrypted message")
    if (lines.last() != "-----END PGP MESSAGE-----") throw Broken("the end of the file is missing")
    val body = lines.drop(1).dropLast(1).dropWhile { it.isNotEmpty() }.filter { it.isNotEmpty() }
    val checksum = body.lastOrNull()?.takeIf { it.length == 5 && it.startsWith("=") }
    return try {
      val bytes =
        Base64.getDecoder().decode((if (checksum != null) body.dropLast(1) else body).joinToString(""))
      if (checksum != null) {
        val expected = Base64.getDecoder().decode(checksum.drop(1))
        val crc = crc24(bytes)
        val actual = byteArrayOf((crc shr 16).toByte(), (crc shr 8).toByte(), crc.toByte())
        if (!expected.contentEquals(actual)) throw Broken("the checksum does not match")
      }
      bytes
    } catch (_: IllegalArgumentException) {
      throw Broken("the text is garbled")
    }
  }

  private fun crc24(bytes: ByteArray): Int {
    var crc = 0xB704CE
    for (b in bytes) {
      crc = crc xor ((b.toInt() and 0xFF) shl 16)
      repeat(8) {
        crc = crc shl 1
        if (crc and 0x1000000 != 0) crc = crc xor 0x1864CFB
      }
    }
    return crc and 0xFFFFFF
  }

  /** Follows the packet lengths (RFC 9580, section 4.2) to the end of the file. */
  private fun walk(data: ByteArray): Result {
    val recipients = mutableListOf<String>()
    var symmetric = false
    var encrypted = false
    var pos = 0

    fun byte(): Int {
      if (pos >= data.size) throw Broken("the end of the file is missing")
      return data[pos++].toInt() and 0xFF
    }
    fun number(count: Int): Long {
      var value = 0L
      repeat(count) { value = (value shl 8) or byte().toLong() }
      return value
    }
    fun skip(length: Long) {
      if (length > data.size - pos) throw Broken("the end of the file is missing")
      pos += length.toInt()
    }

    while (pos < data.size) {
      val header = byte()
      if (header and 0x80 == 0) throw Broken("not an encrypted message")
      val tag: Int
      val bodyStart: Int
      if (header and 0x40 != 0) {
        tag = header and 0x3F
        var first = byte()
        var partialStart = -1
        while (first in 224..254) { // partial lengths
          if (partialStart < 0) partialStart = pos
          skip(1L shl (first and 0x1F))
          first = byte()
        }
        val length =
          when {
            first < 192 -> first.toLong()
            first < 224 -> ((first - 192L) shl 8) + byte() + 192
            else -> number(4)
          }
        bodyStart = if (partialStart >= 0) partialStart else pos
        skip(length)
      } else {
        tag = (header shr 2) and 0x0F
        val length =
          when (header and 0x03) {
            0 -> number(1)
            1 -> number(2)
            2 -> number(4)
            else -> (data.size - pos).toLong() // until the end of the file
          }
        bodyStart = pos
        skip(length)
      }
      when (tag) {
        1 -> recipient(data, bodyStart, pos)?.let(recipients::add)
        3 -> symmetric = true
        9, 18, 20 -> {
          if (pos - bodyStart < 20) throw Broken("the encrypted data is missing")
          encrypted = true
        }
        10, 21 -> {} // marker and padding
        else -> throw Broken("not an encrypted message")
      }
    }
    if (!encrypted) throw Broken("the encrypted data is missing")
    if (recipients.isEmpty() && !symmetric) throw Broken("it is not encrypted for any key")
    return Intact(recipients)
  }

  private fun recipient(data: ByteArray, start: Int, end: Int): String? {
    if (end - start < 10) return null
    val offset =
      when (data[start].toInt()) {
        3 -> start + 1
        6 -> { // length, key version, fingerprint
          val length = data[start + 1].toInt() and 0xFF
          if (length < 21 || start + 2 + length > end) return null
          if (data[start + 2].toInt() == 4) start + 2 + length - 8 else start + 3
        }
        else -> return null
      }
    return (offset until offset + 8).joinToString("") { "%02X".format(data[it]) }
  }
}
