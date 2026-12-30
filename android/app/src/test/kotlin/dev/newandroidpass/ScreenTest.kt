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
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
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
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** For tests that use the whole app and save pictures of its screens in build/screens. All passwords are made up. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi", application = android.app.Application::class)
abstract class ScreenTest {

  @get:Rule val compose = createComposeRule()

  protected val phrase = "correct horse"
  protected lateinit var model: AppModel

  protected fun start(theme: String, filled: Boolean = true) {
    val context: Context = RuntimeEnvironment.getApplication()
    IdlingPolicies.setMasterPolicyTimeout(8, TimeUnit.SECONDS)
    model = AppModel(context)
    model.settings.theme = theme
    if (filled) {
      val key = model.keyring.generate("Sam <sam@example.org>", phrase.toCharArray())
      model.store.create(listOf(key.fingerprint), Author("Sam", "sam@example.org"))
      for (name in listOf("Shopping/example.org", "Shopping/books.example", "Mail/mail.example", "Work/intranet", "Work/vpn", "Work/Servers/db", "router"))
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

  protected fun settle() {
    compose.waitUntil(20_000) { model.busy == null || model.question != null }
    compose.waitForIdle()
  }

  /** Waits for the task to end, while the main thread keeps working. */
  protected fun finish() =
    compose.waitUntil(20_000) {
      compose.waitForIdle()
      model.busy == null
    }

  protected fun waitFor(text: String) =
    compose.waitUntil(20_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

  protected fun click(text: String) = compose.onNodeWithText(text).performClick()

  protected fun picture(name: String) {
    compose.waitForIdle()
    val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
    val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  protected fun unlockAndView() {
    waitFor("books.example")
    click("books.example")
    waitFor("Enter your passphrase")
    compose.onNodeWithContentDescription("For Sam <sam@example.org>").performTextInput(phrase)
  }
}
