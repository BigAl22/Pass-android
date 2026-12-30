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

  @Test
  fun `files that are easily mistaken for a key are named`() {
    fun error(text: String) =
      assertFailsWith<PassException> { keyring().import(text.toByteArray()) }.message!!
    assertTrue("SSH key" in error(SshKeyPair.generate("x").privateKey))
    assertTrue("SSH key" in error(SshKeyPair.generate("x").publicKey))
    assertTrue("SSH key" in error("-----BEGIN RSA PRIVATE KEY-----\nabc\n-----END RSA PRIVATE KEY-----"))
    assertTrue("backup" in error("-----BEGIN PGP MESSAGE-----\n\nabc\n-----END PGP MESSAGE-----"))
  }

  @Test
  fun `an encrypted backup is opened with its code`() {
    val ring = keyring()
    val backup = javaClass.getResourceAsStream("/expired/backup.sec.asc")!!.readBytes()
    assertTrue(ring.isBackup(backup))
    assertNull(ring.openBackup(backup, "1234-5678-9012-3456-7890-1234-5678-9012-0000"))
    assertNull(ring.openBackup(backup, ""))
    for (code in listOf("1234-5678-9012-3456-7890-1234-5678-9012-3456", "123456789012345678901234567890123456 "))
      assertTrue(ring.import(ring.openBackup(backup, code)!!).single().isSecret)
    val key = ring.exportSecret(ring.list().single().fingerprint)
    assertTrue(!ring.isBackup(key.toByteArray()))
  }

  @Test
  fun `an expired key still opens entries`() {
    fun resource(name: String) = javaClass.getResourceAsStream("/expired/$name")!!.readBytes()
    val ring = keyring()
    val key = ring.import(resource("secret.asc")).single()
    assertTrue(key.isSecret)
    assertTrue(!key.canEncrypt)
    val text = Crypto(ring).decrypt(resource("entry.gpg"), "throwaway".toCharArray())
    assertEquals("made up", String(text).trim())
  }
}
