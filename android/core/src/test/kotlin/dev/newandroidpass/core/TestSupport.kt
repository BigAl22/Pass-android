/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.core

import java.io.File
import org.junit.Rule
import org.junit.rules.TemporaryFolder

internal const val PASSPHRASE = "correct horse"
internal val author = Author("Tester", "tester@example.org")

/** Keys are slow to create, so all tests share them. */
internal object TestKeys {
  private val dir = createTempDir()
  private val ring = Keyring(dir)
  val alice = ring.generate("Alice <alice@example.org>", PASSPHRASE.toCharArray())
  val bob = ring.generate("Bob <bob@example.org>", PASSPHRASE.toCharArray())
  val aliceSecret = ring.exportSecret(alice.fingerprint).toByteArray()
  val bobSecret = ring.exportSecret(bob.fingerprint).toByteArray()
  val bobPublic = ring.exportPublic(bob.fingerprint).toByteArray()

  private fun createTempDir() =
    java.nio.file.Files.createTempDirectory("keys").toFile().apply { deleteOnExit() }
}

abstract class StoreTestBase {
  @get:Rule val folder = TemporaryFolder()

  internal val phrase
    get() = PASSPHRASE.toCharArray()

  internal fun keyring(vararg keys: ByteArray) =
    Keyring(File(folder.root, "keys-${System.nanoTime()}")).apply { keys.forEach { import(it) } }

  internal fun newStore(name: String = "store", ids: List<String> = listOf(TestKeys.alice.fingerprint)) =
    PasswordStore(File(folder.root, name), keyring(TestKeys.aliceSecret)).apply { create(ids, author) }

  internal fun PasswordStore.put(name: String, password: String) =
    save(name, EntryContent(password, ""), if (exists(name)) PasswordStore.SaveMode.Edit else PasswordStore.SaveMode.Insert)

  internal fun PasswordStore.password(name: String) = read(name, phrase).password

  internal fun PasswordStore.raw(name: String) = File(root, "$name.gpg")
}
