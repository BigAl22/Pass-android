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
import kotlin.test.assertTrue
import org.eclipse.jgit.api.Git

class SyncTest : StoreTestBase() {

  private fun server(name: String = "server"): String {
    val dir = File(folder.root, name)
    Git.init().setBare(true).setInitialBranch("master").setDirectory(dir).call().close()
    return dir.toURI().toString()
  }

  /** Two devices that share the entries a, b and c. */
  private fun devices(): Pair<PasswordStore, PasswordStore> {
    val url = server()
    val phone = newStore("phone")
    for (name in listOf("a", "b", "c")) phone.put(name, "$name-0")
    phone.git.remoteUrl = url
    assertTrue(phone.git.sync(GitAuth.None).sent)
    val dir = File(folder.root, "laptop")
    StoreGit.clone(url, dir, GitAuth.None, author)
    return phone to PasswordStore(dir, keyring(TestKeys.aliceSecret))
  }

  private fun PasswordStore.sync() = git.sync(GitAuth.None)

  private fun PasswordStore.assertClean() {
    Git.open(root).use { assertTrue(it.status().call().isClean) }
    assertTrue(checkHealth().isEmpty())
  }

  @Test
  fun `changes to different entries are combined`() {
    val (phone, laptop) = devices()
    laptop.put("a", "a-laptop")
    laptop.delete("c")
    laptop.sync()
    phone.put("b", "b-phone")
    phone.put("new/d", "d")
    val report = phone.sync()
    assertTrue(report.received && report.sent && report.keptBoth.isEmpty())
    laptop.sync()
    for (store in listOf(phone, laptop)) {
      assertEquals(listOf("a", "b", "new/d"), store.entries().map { it.name })
      assertEquals("a-laptop", store.password("a"))
      assertEquals("b-phone", store.password("b"))
      store.assertClean()
    }
    assertEquals(SyncReport(received = false, sent = false), phone.sync())
    assertEquals(0, phone.git.unsentChanges())
  }

  @Test
  fun `both versions are kept when the same entry was changed`() {
    val (phone, laptop) = devices()
    laptop.put("a", "a-laptop")
    laptop.sync()
    phone.put("a", "a-phone")
    val report = phone.sync()
    val copy = report.keptBoth.getValue("a")
    laptop.sync()
    for (store in listOf(phone, laptop)) {
      assertEquals("a-laptop", store.password("a"))
      assertEquals("a-phone", store.password(copy))
      store.assertClean()
    }
  }

  @Test
  fun `a change wins over a deletion`() {
    val (phone, laptop) = devices()
    laptop.delete("a")
    laptop.put("b", "b-laptop")
    laptop.sync()
    phone.put("a", "a-phone")
    phone.delete("b")
    phone.sync()
    assertEquals("a-phone", phone.password("a"))
    assertEquals("b-laptop", phone.password("b"))
    phone.assertClean()
  }

  @Test
  fun `damage from the server does not replace intact entries`() {
    val (phone, laptop) = devices()
    // The other device does not check anything, like the old app
    laptop.raw("a").writeBytes(ByteArray(0))
    laptop.raw("b").writeText("<<<<<<< HEAD\nx\n=======\ny\n>>>>>>> origin/master\n")
    laptop.git.commit("Oops", listOf("a.gpg", "b.gpg"))
    Git.open(laptop.root).use { it.push().call() }

    val report = phone.sync()
    assertEquals(listOf("a", "b"), report.refusedDamaged)
    assertEquals("a-0", phone.password("a"))
    assertEquals("b-0", phone.password("b"))
    laptop.sync() // and the other device is repaired
    assertEquals("a-0", laptop.password("a"))
    laptop.assertClean()
  }

  @Test
  fun `damaged entries are not sent`() {
    val (phone, laptop) = devices()
    phone.raw("a").writeBytes(ByteArray(0))
    assertFailsWith<PassException> { phone.sync() }
    laptop.sync()
    assertEquals("a-0", laptop.password("a"))
  }

  @Test
  fun `different keys on both sides are not guessed`() {
    val (phone, laptop) = devices()
    File(laptop.root, ".gpg-id").appendText("# laptop\n")
    laptop.sync()
    File(phone.root, ".gpg-id").appendText("# phone\n")
    assertFailsWith<PassException> { phone.sync() }
    assertEquals("a-0", phone.password("a"))
    assertTrue("# phone" in File(phone.root, ".gpg-id").readText())
  }

  @Test
  fun `an unreachable server changes nothing`() {
    val (phone, _) = devices()
    phone.put("a", "a-phone")
    phone.git.remoteUrl = File(folder.root, "missing").toURI().toString()
    assertFailsWith<PassException> { phone.sync() }
    assertEquals("a-phone", phone.password("a"))
  }

  @Test
  fun `line ending rules never touch encrypted files`() {
    val url = server()
    val phone = newStore("phone")
    File(phone.root, ".gitattributes").writeText("* text eol=crlf\n")
    repeat(40) { phone.put("e$it", "$it") }
    phone.git.remoteUrl = url
    phone.sync()
    val dir = File(folder.root, "clone")
    StoreGit.clone(url, dir, GitAuth.None, author)
    val clone = PasswordStore(dir, keyring(TestKeys.aliceSecret))
    repeat(40) { assertContentEquals(phone.raw("e$it").readBytes(), clone.raw("e$it").readBytes()) }
    repeat(40) { phone.put("e$it", "$it new") }
    phone.sync()
    clone.sync()
    repeat(40) { assertContentEquals(phone.raw("e$it").readBytes(), clone.raw("e$it").readBytes()) }
    clone.assertClean()
  }

  @Test
  fun `only password stores are cloned`() {
    val url = server("empty")
    val dir = File(folder.root, "clone")
    assertFailsWith<PassException> { StoreGit.clone(url, dir, GitAuth.None, author) }
    assertFalse(dir.exists())
    assertTrue(folder.root.list()!!.none { it.startsWith(TEMP_PREFIX) })
  }
}
