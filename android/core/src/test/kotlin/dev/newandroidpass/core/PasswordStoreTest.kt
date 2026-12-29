/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PasswordStoreTest : StoreTestBase() {

  @Test
  fun `entries survive the round trip`() {
    val store = newStore()
    val content = EntryContent.of("pä55 wörd", "me@example.org", "url: https://example.org\nnote")
    store.save("Web/example.org", content, PasswordStore.SaveMode.Insert)
    assertEquals(content, store.read("Web/example.org", phrase))
    assertEquals(listOf(Entry("Web/example.org")), store.entries())
    assertEquals(listOf("Web"), store.categories())
    assertEquals("Add given password for Web/example.org to store.", store.git.log(1).single().message)
  }

  @Test
  fun `wrong passphrases are recognised`() {
    val store = newStore()
    store.put("a", "1")
    assertFailsWith<WrongPassphraseException> { store.read("a", "wrong".toCharArray()) }
    assertTrue(store.crypto.needsPassphrase(store.readEncrypted("a")))
    assertTrue(store.crypto.isPassphraseCorrect(TestKeys.alice.fingerprint, phrase))
    assertFalse(store.crypto.isPassphraseCorrect(TestKeys.alice.fingerprint, "x".toCharArray()))
  }

  @Test
  fun `a failed save leaves the previous version untouched`() {
    val store = newStore()
    store.put("a", "old")
    val before = store.raw("a").readBytes()
    val commits = store.git.log(100).size
    // Bob is a recipient now, but his key is not known here
    File(store.root, ".gpg-id").appendText("bob@example.org\n")
    assertFailsWith<SaveCheckFailedException> { store.put("a", "new") }
    assertFailsWith<SaveCheckFailedException> { store.put("a", "") }
    assertContentEquals(before, store.raw("a").readBytes())
    assertEquals(commits, store.git.log(100).size)
    assertEquals("old", store.password("a"))
    assertTrue(store.root.walk().none { it.name.startsWith(TEMP_PREFIX) })
  }

  @Test
  fun `new entries do not overwrite existing ones`() {
    val store = newStore()
    store.put("a", "1")
    assertFailsWith<EntryExistsException> {
      store.save("a", EntryContent("2", ""), PasswordStore.SaveMode.Insert)
    }
    store.put("b", "2")
    assertFailsWith<EntryExistsException> { store.move("a", "b") }
    assertEquals("2", store.password("b"))
  }

  @Test
  fun `moving to a folder with other keys encrypts again`() {
    val keyring = keyring(TestKeys.aliceSecret, TestKeys.bobPublic)
    val store = PasswordStore(File(folder.root, "s"), keyring)
    store.create(listOf("alice@example.org"), author)
    File(store.root, "Shared").mkdir()
    File(store.root, "Shared/.gpg-id").writeText("alice@example.org\nbob@example.org # Bob\n")
    store.put("Mine/a", "1")
    assertTrue(store.moveNeedsReencryption("Mine/a", "Shared/a"))
    assertFailsWith<PassException> { store.move("Mine/a", "Shared/a", null) }
    assertEquals("1", store.password("Mine/a"))
    store.move("Mine/a", "Shared/a", phrase)
    assertFalse(File(store.root, "Mine").exists())
    val bob = PasswordStore(store.root, keyring(TestKeys.bobSecret))
    assertEquals("1", bob.password("Shared/a"))
  }

  @Test
  fun `renaming that only changes the case keeps the entry`() {
    val store = newStore()
    store.put("web/a", "1")
    store.move("web/a", "web/A")
    assertEquals(listOf("web/A"), store.entries().map { it.name })
    assertEquals("1", store.password("web/A"))
  }

  @Test
  fun `deleting removes the entry and empty folders but not the history`() {
    val store = newStore()
    store.put("x/y/a", "1")
    store.delete("x/y/a")
    assertFalse(File(store.root, "x").exists())
    assertEquals(2, store.git.history("x/y/a").size)
  }

  @Test
  fun `damaged entries are found and restored`() {
    val store = newStore()
    store.put("ok", "1")
    store.put("bad", "first")
    store.put("bad", "second")
    // What old versions of the other app did: an empty file that was committed
    store.raw("bad").writeBytes(ByteArray(0))
    store.git.commit("Edit", listOf("bad.gpg"))
    store.raw("lost").writeBytes(ByteArray(0))
    assertFailsWith<DamagedEntryException> { store.read("bad", phrase) }

    val damage = store.checkHealth().associateBy { it.name }
    assertEquals(setOf("bad", "lost"), damage.keys)
    assertNull(damage.getValue("lost").intactVersion)
    store.restore("bad", damage.getValue("bad").intactVersion!!)
    assertEquals("second", store.password("bad"))
    assertEquals(listOf("lost"), store.checkHealth().map { it.name })
  }

  @Test
  fun `nothing is saved during somebody else's merge`() {
    val store = newStore()
    store.put("a", "1")
    File(store.root, ".git/MERGE_HEAD").writeText(store.git.log(1).single().id + "\n")
    assertFailsWith<PassException> { store.put("a", "2") }
    assertEquals("1", store.password("a"))
  }

  @Test
  fun `names cannot leave the store`() {
    for (name in listOf("", "../a", "a/../../b", "/a", "a/", "a//b", ".git/config", "a/.b", "a\\b", "a\nb", " a"))
      assertFailsWith<PassException>(name) { PasswordStore.checkName(name) }
    for (name in listOf("a", "Web/user@example.org", "Ä/ö ü", "a.b")) PasswordStore.checkName(name)
  }
}
