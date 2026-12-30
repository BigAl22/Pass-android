/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass

import android.text.InputType
import dev.newandroidpass.autofill.AutofillTarget
import dev.newandroidpass.autofill.InputField
import dev.newandroidpass.autofill.InputField.Kind
import dev.newandroidpass.autofill.passwordsToFill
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
  fun `entries fit the app of the same company`() {
    fun fits(entry: String, app: String, label: String) = AutofillTarget.matchesApp(Entry(entry), app, label)
    val paypal = "com.paypal.android.p2pmobile"
    for (entry in listOf("Bank/PayPal.com", "PayPal", "www.paypal.com", "paypal.com/me@mail.com", paypal))
      assertTrue(entry, fits(entry, paypal, "PayPal"))
    assertTrue(fits("eBay", "com.ebay.mobile", "eBay"))
    assertTrue(fits("tiktok.com", "com.zhiliaoapp.musically", "TikTok"))
    for (entry in listOf("pal.com", "paypal.org.evil.net", "Bank/Chase.com", "PayPal/router", "com", "a.b"))
      assertFalse(entry, fits(entry, paypal, "PayPal"))
    // The start of a name is not enough
    assertFalse(fits("pay.com", "com.paypal.android", "Wallet"))
  }

  @Test
  fun `the first use in an app has to be confirmed`() {
    val app = AutofillTarget.AppIdentity("com.paypal.android", "PayPal", isFromStore = false)
    val target = AutofillTarget(null, "", "com.paypal.android:aa", app = app)
    val entries = listOf(Entry("Bank/PayPal.com"), Entry("Other"), Entry("PayPal"))
    assertTrue("not installed from Google Play" in target.warning("PayPal", { null })!!)
    for (fromStore in listOf(true, false)) {
      val identity = AutofillTarget.AppIdentity("com.paypal.android", "PayPal", fromStore)
      val warning = AutofillTarget(null, "", null, app = identity).warning("PayPal", { null })!!
      assertTrue(warning, "100% sure that you can trust this app" in warning)
    }
    // The one that was used before comes first and is not asked about again
    val linked = { _: String -> "PayPal" }
    assertEquals(listOf("PayPal", "Bank/PayPal.com"), target.suggestions(entries, linked).map { it.name })
    assertEquals(null, target.warning("PayPal", linked))
    assertTrue(target.warning("Bank/PayPal.com", linked) != null)
  }

  @Test
  fun `websites are only warned about when needed`() {
    fun warning(website: String, scheme: String?, entry: String, linked: String? = null) =
      AutofillTarget(website, "", "web:$website", scheme = scheme).warning(entry) { if (it == "web:$website") linked else null }
    // Nothing to say about the right page, also if the browser does not tell whether it is encrypted
    for (scheme in listOf("https", "HTTPS", null))
      assertEquals(null, warning("www.paypal.com", scheme, "Bank/PayPal.com"))

    val unencrypted = warning("paypal.com", "http", "Bank/PayPal.com")!!
    assertTrue(unencrypted, "not encrypted" in unencrypted && "does not match" !in unencrypted)

    for (fake in listOf("paypal-login.com", "paypal.com.evil.net", "paypal.xyz")) {
      val mismatch = warning(fake, "https", "Bank/PayPal.com")!!
      assertTrue(mismatch, fake in mismatch && "does not match" in mismatch && "not encrypted" !in mismatch)
    }
    // Once confirmed, it is remembered for this website and this entry only
    assertEquals(null, warning("login.live.com", "https", "Microsoft", linked = "Microsoft"))
    assertTrue(warning("login.live.com", "https", "Other", linked = "Microsoft") != null)
    // An unencrypted page stays dangerous
    assertTrue("not encrypted" in warning("login.live.com", "http", "Microsoft", linked = "Microsoft")!!)
    val both = warning("evil.net", "http", "PayPal")!!
    assertTrue(both, "not encrypted" in both && "does not match" in both)
  }

  @Test
  fun `old and new passwords are kept apart`() {
    fun check(current: String, new: String, fields: String, signUp: Boolean) =
      passwordsToFill(current.toList(), new.toList()).let {
        assertEquals(fields, it.fields.joinToString(""))
        assertEquals(signUp, it.isSignUp)
      }
    check("a", "", "a", false) // login
    check("ab", "", "ab", true) // new account, not marked as such
    check("", "ab", "ab", true)
    check("a", "bc", "a", false) // changing the password
    check("abc", "", "a", false)
    check("", "", "", false)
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
    assertEquals(Kind.NewPassword, InputField(html = mapOf("type" to "password", "autocomplete" to "new-password")).kind())
    assertEquals(Kind.NewPassword, InputField(hints = listOf("newPassword")).kind())
    assertEquals(Kind.NewPassword, InputField(html = mapOf("type" to "password", "name" to "password_confirm")).kind())
    assertEquals(Kind.Ignored, InputField(html = mapOf("autocomplete" to "one-time-code")).kind())
    assertEquals(Kind.Ignored, InputField(html = mapOf("type" to "search", "name" to "user-search")).kind())
  }
}
