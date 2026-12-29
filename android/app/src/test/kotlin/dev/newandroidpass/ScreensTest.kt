/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.IdlingPolicies
import dev.newandroidpass.core.Author
import dev.newandroidpass.core.EntryContent
import dev.newandroidpass.core.PasswordStore.SaveMode
import dev.newandroidpass.ui.AppFrame
import dev.newandroidpass.ui.LocalMovingProgress
import dev.newandroidpass.ui.PassTheme
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Uses the whole app, and saves pictures of its screens in build/screens. All passwords are made up. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi", application = android.app.Application::class)
class ScreensTest {

  @get:Rule val compose = createComposeRule()

  private val phrase = "correct horse"
  private lateinit var model: AppModel

  private fun start(theme: String, filled: Boolean = true) {
    val context: Context = RuntimeEnvironment.getApplication()
    IdlingPolicies.setMasterPolicyTimeout(8, TimeUnit.SECONDS)
    model = AppModel(context)
    model.settings.theme = theme
    if (filled) {
      val key = model.keyring.generate("Sam <sam@example.org>", phrase.toCharArray())
      model.store.create(listOf(key.fingerprint), Author("Sam", "sam@example.org"))
      for (name in listOf("Shopping/example.org", "Shopping/books.example", "Mail/mail.example", "Work/intranet", "Work/vpn", "router"))
        model.store.save(
          name,
          EntryContent.of("Tr0ub4dor&3", "sam@example.org", "url: https://example.org\notpauth://totp/x?secret=GEZDGNBVGY3TQOJQ\nA note"),
          SaveMode.Insert,
        )
      model = AppModel(context)
    }
    compose.setContent {
      CompositionLocalProvider(LocalMovingProgress provides false) {
        PassTheme(model) { AppFrame(model, "test") }
      }
    }
    settle()
  }

  private fun settle() {
    compose.waitUntil(20_000) { model.busy == null || model.question != null }
    compose.waitForIdle()
  }

  private fun waitFor(text: String) =
    compose.waitUntil(20_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

  private fun click(text: String) = compose.onNodeWithText(text).performClick()

  private fun picture(name: String) {
    compose.waitForIdle()
    val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
    val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  private fun unlockAndView() {
    waitFor("books.example")
    click("books.example")
    waitFor("Enter your passphrase")
    compose.onNodeWithContentDescription("For Sam <sam@example.org>").performTextInput(phrase)
  }

  private fun tour(theme: String) {
    start(theme)
    waitFor("books.example")
    picture("$theme-1-list")
    unlockAndView()
    picture("$theme-2-unlock")
    click("Unlock")
    waitFor("sam@example.org")
    picture("$theme-3-entry")
    click("Edit")
    picture("$theme-4-edit")
    model.switchTo(Screen.Generator)
    picture("$theme-5-generator")
    model.switchTo(Screen.Settings)
    picture("$theme-6-settings")
    compose.onNodeWithContentDescription("Menu").performClick()
    picture("$theme-7-menu")
  }

  @Test fun light() = tour("Light")

  @Test fun dark() = tour("Dark")

  @Test fun neon() = tour("Neon")

  @Test fun hologram() = tour("Hologram")

  @Test
  fun `a new user can create a store and save a password`() {
    start("Light", filled = false)
    picture("setup")
    compose.onNodeWithContentDescription("Name or email address for the key").performScrollTo().performTextInput("Sam")
    compose.onNodeWithContentDescription("Passphrase").performScrollTo().performTextInput(phrase)
    compose.onNodeWithContentDescription("Repeat the passphrase").performScrollTo().performTextInput(phrase)
    compose.onNodeWithText("Create my store").performScrollTo().performClick()
    waitFor("Your store is ready")
    picture("keys")

    model.switchTo(Screen.Passwords)
    settle()
    click("New")
    compose.onNodeWithContentDescription("Website or app").performTextInput("example.org")
    compose.onNodeWithContentDescription("Password").performTextInput("secret")
    click("Save")
    waitFor("Choose a category")
    compose.onNodeWithContentDescription("New category").performTextInput("Shopping")
    picture("category")
    click("Create")
    waitFor("Saved and checked")
    assertEquals("secret", model.store.read("Shopping/example.org", phrase.toCharArray()).password)
  }

  @Test
  fun `a damaged entry can be repaired`() {
    start("Dark")
    File(model.store.root, "Work/vpn.gpg").writeBytes(ByteArray(0))
    model.switchTo(Screen.Health)
    waitFor("1 of 6 entries are damaged")
    picture("health")
    compose.onNode(hasText("Restore from", substring = true)).performClick()
    waitFor("Restore Work/vpn?")
    click("Restore")
    waitFor("All 6 entries are intact")
    assertEquals("Tr0ub4dor&3", model.store.read("Work/vpn", phrase.toCharArray()).password)
  }

  @Test
  fun `locking forgets everything that was decrypted`() {
    start("Light")
    unlockAndView()
    click("Unlock")
    waitFor("sam@example.org")
    model.lock()
    compose.waitForIdle()
    assertTrue(model.screens.none { it is Screen.View })
    click("vpn")
    waitFor("Enter your passphrase")
  }
}
