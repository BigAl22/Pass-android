/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.core

import java.io.File

/** One step of interop/run.sh, which alternates between this engine and the real pass. */
fun main(args: Array<String>) {
  val (step, storeDir, keysDir, keyFile) = args
  val keyring = Keyring(File(keysDir))
  val store = PasswordStore(File(storeDir), keyring)
  val phrase = "test".toCharArray()
  fun expect(name: String, text: String) {
    val actual = String(store.read(name, phrase).toBytes())
    check(actual == text) { "$name: expected <$text>, got <$actual>" }
    println("ok: the app reads $name")
  }
  when (step) {
    "edit" -> {
      keyring.import(File(keyFile).readBytes())
      expect("Web/one", "first\n")
      expect("Web/many", "second\nusername: me\nurl: https://example.org\n")
      store.save("App/new", EntryContent("made in the app ü", "note: x"), PasswordStore.SaveMode.Insert)
      store.save("Web/one", EntryContent("changed", ""), PasswordStore.SaveMode.Edit)
      store.move("Web/many", "Moved/many")
      store.delete("Web/remove")
    }
    "create" -> {
      val key = keyring.generate("App <app@example.org>", phrase)
      store.create(listOf(key.fingerprint), author)
      store.save("a/b", EntryContent("from the app", ""), PasswordStore.SaveMode.Insert)
      File(keyFile).writeText(keyring.exportSecret(key.fingerprint))
    }
    "reread" -> expect("pass/entry", "from pass\n")
  }
}
