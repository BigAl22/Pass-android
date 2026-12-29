/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KeyringTest : StoreTestBase() {

  @Test
  fun `keys are found by fingerprint, ID and address`() {
    val ring = keyring(TestKeys.aliceSecret, TestKeys.bobPublic)
    val print = TestKeys.alice.fingerprint
    for (id in listOf(print, print.lowercase(), "0x${print.takeLast(16)}", "$print!", "alice@example.org", "<Alice@example.org>", "Alice"))
      assertEquals(print, ring.find(id)?.id(), id)
  }

  @Test
  fun `a similar address is not accepted`() {
    val ring = keyring()
    ring.generate("Mallory <notalice@example.org>", phrase)
    ring.generate("alice@example.org.evil.com", phrase)
    assertNull(ring.find("alice@example.org"))
    assertNull(ring.find("0000000000000000"))
  }

  @Test
  fun `importing the public part keeps the secret key`() {
    val ring = keyring(TestKeys.bobSecret)
    ring.import(TestKeys.bobPublic)
    assertTrue(ring.list().single().isSecret)
  }

  @Test
  fun `other files are refused`() {
    assertFailsWith<PassException> { keyring().import("hello".toByteArray()) }
    assertFailsWith<PassException> { keyring().import(ByteArray(0)) }
  }
}
