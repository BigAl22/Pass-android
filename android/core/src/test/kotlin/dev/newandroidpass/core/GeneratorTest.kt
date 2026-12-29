/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.core

import dev.newandroidpass.core.PasswordGenerator.CharacterSet
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GeneratorTest {

  @Test
  fun `passwords contain what was selected`() {
    repeat(200) {
      val password = PasswordGenerator.characters(4, CharacterSet.entries.toSet())
      assertEquals(4, password.length)
      for (set in CharacterSet.entries) assertTrue(password.any { it in set.characters })
      assertTrue(PasswordGenerator.characters(12, setOf(CharacterSet.Digits)).all { it.isDigit() })
      assertTrue(PasswordGenerator.characters(30, CharacterSet.entries.toSet(), true).none { it in "0O1lI|" })
    }
    assertFailsWith<PassException> { PasswordGenerator.characters(3, CharacterSet.entries.toSet()) }
    assertFailsWith<PassException> { PasswordGenerator.characters(3, emptySet()) }
  }

  @Test
  fun `characters are evenly distributed`() {
    val counts = IntArray(10)
    repeat(1_000) { PasswordGenerator.characters(100, setOf(CharacterSet.Digits)).forEach { counts[it - '0']++ } }
    // Five standard deviations around 10,000
    assertTrue(counts.all { it in 9_525..10_475 }, counts.toList().toString())
  }

  @Test
  fun `words come from the whole list`() {
    assertEquals(7776, PasswordGenerator.wordCount)
    val seen = mutableSetOf<String>()
    repeat(200) { seen += PasswordGenerator.words(100, " ").split(" ") }
    assertTrue(seen.size > 6_500, "${seen.size}")
    assertTrue(Regex("([A-Z][a-z-]*\\d?\\.?){4}").matches(PasswordGenerator.words(4, ".", true, true)))
  }

  @Test
  fun `one-time codes match RFC 6238`() {
    fun code(secret: String, algorithm: String, time: Long) =
      Totp.parse("otpauth://totp/x?secret=$secret&algorithm=$algorithm&digits=8")!!.code(time)
    val sha1 = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"
    assertEquals("94287082", code(sha1, "SHA1", 59))
    assertEquals("07081804", code(sha1, "SHA1", 1111111109))
    assertEquals("65353130", code(sha1, "SHA1", 20000000000))
    assertEquals("46119246", code("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZA", "SHA256", 59))
    assertNull(Totp.parse("otpauth://totp/x?secret=1"))
    assertNull(Totp.parse("otpauth://hotp/x?secret=$sha1"))
  }

  @Test
  fun `entry text is understood`() {
    val text = "pw\nLogin: me\nurl: https://example.org\nPIN: 12\nfree text\notpauth://totp/x?secret=GEZDGNBV\n"
    val entry = EntryContent.parse(text.toByteArray())
    assertEquals("pw", entry.password)
    assertEquals("me", entry.username)
    assertEquals(listOf("url" to "https://example.org", "PIN" to "12"), entry.fields.map { it.name to it.value })
    assertEquals("free text", entry.notes)
    assertEquals(6, entry.otp!!.code(0).length)
    assertEquals(text, String(entry.toBytes()))
  }
}
