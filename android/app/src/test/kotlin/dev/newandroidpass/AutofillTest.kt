/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass

import android.text.InputType
import dev.newandroidpass.autofill.AutofillTarget
import dev.newandroidpass.autofill.InputField
import dev.newandroidpass.autofill.InputField.Kind
import dev.newandroidpass.core.Entry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutofillTest {
  @Test
  fun `only the same website matches`() {
    val entry = Entry("Shopping/example.org")
    for (host in listOf("example.org", "www.example.org", "login.example.org"))
      assertTrue(host, AutofillTarget.matches(entry, host))
    for (host in listOf("notexample.org", "example.org.evil.com", "example.com", "org"))
      assertFalse(host, AutofillTarget.matches(entry, host))
    assertTrue(AutofillTarget.matches(Entry("example.org/me@mail.com"), "example.org"))
    assertFalse(AutofillTarget.matches(Entry("Shopping"), "shopping"))
  }

  @Test
  fun `linked entries are suggested for the same app only`() {
    val entries = listOf(Entry("a"), Entry("b"))
    val links = mapOf("com.bank:aa" to "b")
    fun suggest(key: String?) = AutofillTarget(null, "", key).suggestions(entries, links::get)
    assertEquals(listOf(Entry("b")), suggest("com.bank:aa"))
    assertEquals(emptyList<Entry>(), suggest("com.bank:ff"))
    assertEquals(emptyList<Entry>(), suggest(null))
  }

  @Test
  fun `fields are recognised`() {
    val text = InputType.TYPE_CLASS_TEXT
    assertEquals(Kind.Password, InputField(html = mapOf("type" to "password")).kind())
    assertEquals(Kind.Password, InputField(inputType = text or InputType.TYPE_TEXT_VARIATION_PASSWORD).kind())
    assertEquals(Kind.Password, InputField(hints = listOf("password")).kind())
    assertEquals(Kind.Username, InputField(hints = listOf("emailAddress")).kind())
    assertEquals(Kind.Username, InputField(html = mapOf("type" to "text", "name" to "user_name")).kind())
    assertEquals(Kind.Other, InputField(inputType = text, name = "field1").kind())
    assertEquals(Kind.Ignored, InputField(html = mapOf("type" to "password", "autocomplete" to "new-password")).kind())
    assertEquals(Kind.Ignored, InputField(html = mapOf("autocomplete" to "one-time-code")).kind())
    assertEquals(Kind.Ignored, InputField(html = mapOf("type" to "search", "name" to "user-search")).kind())
  }
}
