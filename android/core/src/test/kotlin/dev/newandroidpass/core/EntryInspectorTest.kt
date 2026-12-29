/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class EntryInspectorTest : StoreTestBase() {

  private val crypto by lazy { Crypto(keyring(TestKeys.aliceSecret, TestKeys.bobPublic)) }

  private fun message(size: Int) =
    crypto.encrypt(ByteArray(size) { 'x'.code.toByte() }, listOf(TestKeys.alice.fingerprint, "bob@example.org"))

  @Test
  fun `complete messages of all sizes are intact`() {
    for (size in listOf(0, 1, 100, 191, 192, 300, 511, 512, 5_000, 70_000)) {
      val result = assertIs<EntryInspector.Intact>(EntryInspector.inspect(message(size)), "$size")
      assertEquals(2, result.recipients.size)
    }
  }

  @Test
  fun `cutting off any number of bytes is noticed`() {
    for (size in listOf(10, 5_000)) {
      val message = message(size)
      for (length in message.indices) assertFalse(EntryInspector.isIntact(message.copyOf(length)), "$length")
    }
  }

  @Test
  fun `typical damage is noticed`() {
    val message = message(10)
    val markers =
      "<<<<<<< HEAD\n".toByteArray() + message + "\n=======\n".toByteArray() + message + "\n>>>>>>> origin\n".toByteArray()
    for (data in listOf(ByteArray(0), ByteArray(400), markers, "hunter2\n".toByteArray(), message + message.copyOf(20)))
      assertFalse(EntryInspector.isIntact(data))
  }

  @Test
  fun `keys are not mistaken for entries`() {
    assertFalse(EntryInspector.isIntact(TestKeys.aliceSecret))
  }

  @Test
  fun `text messages are checked, too`() {
    val out = java.io.ByteArrayOutputStream()
    org.bouncycastle.bcpg.ArmoredOutputStream(out).use { it.write(message(500)) }
    val text = out.toString("US-ASCII").replace("\r\n", "\n")
    assertTrue(EntryInspector.isIntact(text.toByteArray()))
    assertTrue(EntryInspector.isIntact(text.replace("\n", "\r\n").toByteArray()))
    assertFalse(EntryInspector.isIntact(text.dropLast(60).toByteArray()))
    val lines = text.lines().toMutableList()
    lines.removeAt(lines.size / 2)
    assertFalse(EntryInspector.isIntact(lines.joinToString("\n").toByteArray()))
  }
}
