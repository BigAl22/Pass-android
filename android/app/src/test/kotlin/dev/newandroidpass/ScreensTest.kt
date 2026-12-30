/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.RuntimeEnvironment

class ScreensTest : ScreenTest() {

  @Test
  fun `a theme can be made, saved, changed and deleted`() {
    start("Stargazer")
    model.switchTo(Screen.Settings)
    click("Make your own")
    waitFor("Your theme")
    compose.onNodeWithContentDescription("Name of the theme").performTextReplacement("Ocean")
    compose.onNodeWithText("Behind everything").performScrollTo().performClick()
    compose.onNodeWithContentDescription("Colour code").performScrollTo().performTextReplacement("#06283D")
    compose.onNodeWithContentDescription("Brightness").performSemanticsAction(SemanticsActions.SetProgress) { it(0.2f) }
    compose.onNodeWithText("Behind everything").performScrollTo().performClick()
    compose.onNodeWithText("Main buttons and selected parts").performScrollTo().performClick()
    compose.onNodeWithContentDescription("Colour code").performScrollTo().performTextReplacement("#47E0B5")
    picture("Editor-1-colours")
    compose.onNodeWithText("Match the other colours").performScrollTo().performClick()
    compose.onNodeWithText("Page titles in colour").performScrollTo()
    click("Cut")
    picture("Editor-2-style")
    assertEquals("Stargazer", model.settings.theme)
    click("Save")
    waitFor("The theme Ocean is saved")
    compose.onNodeWithText("Edit").performScrollTo()
    picture("Editor-3-saved")

    // Also there after a restart
    val saved = Settings(RuntimeEnvironment.getApplication()).customThemes.single()
    assertEquals("Ocean", saved.name)
    assertEquals(model.settings.theme, saved.id)
    assertEquals(androidx.compose.ui.graphics.Color(0xFF47E0B5), saved.palette.accent)
    assertEquals(dev.newandroidpass.ui.Corners.Cut, saved.palette.corners)

    // Changes are not lost by a wrong tap
    click("Edit")
    waitFor("Your theme")
    compose.onNodeWithContentDescription("Name of the theme").performTextReplacement("Lagoon")
    compose.onNodeWithContentDescription("Back").performClick()
    waitFor("Discard your changes?")
    click("Cancel")
    finish()
    assertEquals("Lagoon", model.themeDraft!!.name)
    click("Save")
    waitFor("The theme Lagoon is saved")
    assertEquals(listOf("Lagoon"), model.settings.customThemes.map { it.name })

    // Without changes there is no question
    compose.onNodeWithText("Edit").performScrollTo().performClick()
    compose.onNodeWithContentDescription("Back").performClick()
    compose.waitForIdle()
    assertEquals(Screen.Settings, model.screens.last())

    compose.onNodeWithText("Edit").performScrollTo().performClick()
    click("Delete")
    waitFor("Delete the theme Lagoon?")
    compose.onAllNodesWithText("Delete")[0].performClick()
    finish()
    assertEquals(0, model.settings.customThemes.size)
    assertEquals("System", model.settings.theme)
  }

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
    start("Neon")
    val warning = "1 password is damaged"
    waitFor("vpn")
    compose.onNodeWithText(warning).assertDoesNotExist()
    model.onVisible()
    File(model.store.root, "Work/vpn.gpg").writeBytes(ByteArray(0))
    // Returning to the app is enough to be warned
    model.onHidden()
    model.onVisible()
    waitFor(warning)
    waitFor("Tap to repair it now.")
    picture("damage-warning")
    click(warning)
    waitFor("1 of 7 entries are damaged")
    picture("health")
    compose.onNode(hasText("Restore from", substring = true)).performClick()
    waitFor("Restore Work/vpn?")
    click("Restore")
    waitFor("All 7 entries are intact")
    finish()
    model.switchTo(Screen.Passwords)
    waitFor("vpn")
    compose.onNodeWithText(warning).assertDoesNotExist()
    assertEquals("Tr0ub4dor&3", model.store.read("Work/vpn", phrase.toCharArray()).password)
  }

  @Test
  fun `a server at home needs the permission for the local network`() {
    start("Light", filled = false)
    var asked = 0
    model.authenticator =
      object : Authenticator {
        override val hasFingerprint = false

        override suspend fun unlock(cipher: javax.crypto.Cipher, title: String) = null

        override suspend fun allowLocalNetwork(): Boolean {
          asked++
          return false
        }
      }
    model.connectStore("ssh://sam@192.168.50.110/~/.password-store", "made up")
    waitFor("This server is in your local network")
    assertEquals(1, asked)
    click("Open settings")
    waitFor("then try again")
    val opened = org.robolectric.Shadows.shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
    assertEquals(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, opened.action)
    assertEquals("package:${RuntimeEnvironment.getApplication().packageName}", opened.dataString)
    assertTrue(!model.isSetUp)
  }

  @Test
  fun `a backup of a key asks for its code`() {
    start("Neon", filled = false)
    model.importKey(File("../core/src/test/resources/expired/backup.sec.asc").readBytes())
    waitFor("Enter the backup code")
    compose.onNodeWithContentDescription("Backup code").performTextInput("1234")
    click("Open")
    waitFor("That code does not open this backup")
    picture("backup-code")
    compose.onNodeWithContentDescription("Backup code").performTextInput("1234-5678-9012-3456-7890-1234-5678-9012-3456")
    click("Open")
    waitFor("it has expired")
    assertTrue(model.keys.single().isSecret)
  }

  @Test
  fun `categories open on their own page`() {
    start("Neon")
    waitFor("Shopping")
    // The home page has everything, below headers, and what has no category comes last
    fun top(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().maxOf { it.boundsInRoot.top }
    val order = listOf("Mail", "mail.example", "Shopping", "books.example", "Work", "vpn", "Work/Servers", "db", "Without category", "router")
    assertEquals(order, order.sortedBy(::top))
    // The first one is the chip
    compose.onAllNodesWithText("Work")[0].performClick()
    waitFor("vpn")
    picture("category-page")
    val inWork = listOf("Work/Servers", "db", "Without subcategory", "intranet", "vpn")
    assertEquals(inWork, inWork.sortedBy(::top))
    compose.onNodeWithText("router").assertDoesNotExist()
    click("Servers")
    waitFor("db")
    waitFor("Work / Servers")
    compose.onNodeWithText("vpn").assertDoesNotExist()
    compose.onNodeWithText("Without subcategory").assertDoesNotExist()
    click("New")
    assertEquals("Work/Servers", model.draft.category)
    click("Cancel")
    waitFor("db")
    compose.onNodeWithContentDescription("Back").performClick()
    waitFor("vpn")
    // Searching covers everything below the page
    compose.onNodeWithContentDescription("Search in Work").performTextInput("d")
    waitFor("db")
    compose.onNodeWithText("vpn").assertDoesNotExist()
    compose.onNodeWithContentDescription("Back").performClick()
    waitFor("router")
    compose.onNodeWithContentDescription("Search").performTextInput("db")
    waitFor("Work/Servers")
  }

  @Test
  fun `a password for another app is saved, but replaces nothing without asking`() {
    start("Light")
    var saved: String? = null
    model.draft = Draft(title = "vpn", category = "Work", username = "sam", password = "new one", generated = true)
    model.saveDraft { name, _ -> saved = name }
    waitFor("Replace Work/vpn?")
    click("Cancel")
    finish()
    assertEquals(null, saved)
    assertEquals("Tr0ub4dor&3", model.store.read("Work/vpn", phrase.toCharArray()).password)

    model.draft = model.draft.copy(title = "shop.example")
    model.saveDraft { name, _ -> saved = name }
    finish()
    assertEquals("Work/shop.example", saved)
    assertEquals("new one", model.store.read("Work/shop.example", phrase.toCharArray()).password)

    model.draft = Draft(title = "vpn", category = "Work", password = "replaced")
    model.saveDraft { name, _ -> saved = name }
    waitFor("Replace Work/vpn?")
    click("Replace")
    finish()
    assertEquals("replaced", model.store.read("Work/vpn", phrase.toCharArray()).password)
    // The main window stays where it was
    assertEquals(Screen.Passwords, model.screens.last())
  }

  @Test
  fun `damage is found when the app starts`() {
    start("Light")
    File(model.store.root, "Work/vpn.gpg").writeBytes(ByteArray(3))
    model = AppModel(RuntimeEnvironment.getApplication())
    compose.waitUntil(20_000) {
      compose.waitForIdle()
      model.damage != null
    }
    assertEquals(listOf("Work/vpn"), model.damage!!.map { it.name })
  }

  /** Every finger is accepted, as if somebody else had one on this phone. */
  private fun anyFinger() =
    object : Authenticator {
      override val hasFingerprint = true

      override suspend fun unlock(cipher: javax.crypto.Cipher, title: String) = cipher

      override suspend fun allowLocalNetwork() = true
    }

  private fun type(field: String, text: String) = compose.onNodeWithContentDescription(field).performTextInput(text)

  private fun openEntry() {
    model.lock()
    model.view("Shopping/books.example")
  }

  private fun isOpen() = compose.waitUntil(20_000) { compose.waitForIdle(); model.screens.last() is Screen.View }

  @Test
  fun `a PIN is needed after the fingerprint`() {
    FakeKeyStore.install()
    try {
      start("Dark")
      model.authenticator = anyFinger()
      waitFor("books.example")
      val pin = "PIN for Sam <sam@example.org>"
      val key = model.keys.single().fingerprint
      val passphrase = "For Sam <sam@example.org>"

      // Saved by an older version, without a PIN
      model.settings.pinAfterFingerprint = false
      openEntry()
      waitFor("Enter your passphrase")
      type(passphrase, phrase)
      click("Use my fingerprint next time")
      click("Unlock")
      isOpen()
      openEntry()
      isOpen()

      // The finger alone must not be enough to choose the PIN
      model.settings.pinAfterFingerprint = true
      openEntry()
      waitFor("New: a PIN after the fingerprint")
      picture("Pin-1-first")
      type(passphrase, phrase)
      click("Unlock")
      waitFor("Choose a PIN")
      type("New PIN", "1234")
      type("Repeat the PIN", "1234")
      click("Save")
      waitFor("too easy")
      picture("Pin-2-choose")
      compose.onNodeWithContentDescription("New PIN").performTextReplacement("2580")
      click("Save")
      waitFor("not the same")
      compose.onNodeWithContentDescription("Repeat the PIN").performTextReplacement("2580")
      click("Save")
      isOpen()
      assertTrue(model.secrets.hasPin(key))

      // Wrong, then right, which also resets the number of tries
      openEntry()
      waitFor("Enter your PIN")
      type(pin, "9999")
      click("Unlock")
      waitFor("4 tries left")
      picture("Pin-3-wrong")
      type(pin, "2580")
      click("Unlock")
      isOpen()
      assertEquals(0, model.secrets.failedPins(key))

      // Five wrong ones, also across restarts of the question, need the passphrase
      openEntry()
      for (left in 4 downTo 0) {
        waitFor("Enter your PIN")
        type(pin, "9999")
        click("Unlock")
        if (left > 0) waitFor(if (left == 1) "1 try left" else "$left tries left")
        if (left == 3) {
          click("Use passphrase")
          waitFor("Enter your passphrase")
          click("Cancel")
          finish()
          openEntry()
          waitFor("3 tries left")
        }
      }
      waitFor("wrong 5 times")
      assertEquals(false, model.secrets.hasPassphrase(key))
      type(passphrase, phrase)
      click("Unlock")
      waitFor("Choose a PIN")
      type("New PIN", "2580")
      type("Repeat the PIN", "2580")
      click("Save")
      isOpen()

      // Turning it off needs the passphrase again, and then the finger is enough
      model.setPinAfterFingerprint(false)
      assertEquals(false, model.secrets.hasPassphrase(key))
      openEntry()
      waitFor("Enter your passphrase")
      type(passphrase, phrase)
      click("Use my fingerprint next time")
      click("Unlock")
      isOpen()
      openEntry()
      isOpen()
    } finally {
      FakeKeyStore.uninstall()
    }
  }

  @Test
  fun `a password can be used before the app has loaded`() {
    start("Dark")
    waitFor("books.example")
    // As autofill does when the app was not running
    val fresh = AppModel(RuntimeEnvironment.getApplication())
    assertEquals(0, fresh.keys.size)
    var password: String? = null
    fresh.use("Shopping/books.example") { password = it.password }
    compose.waitUntil(20_000) { compose.waitForIdle(); fresh.question != null || fresh.message != null }
    assertEquals(null, fresh.message?.text)
    (fresh.question as Question.Passphrase).answer.complete(phrase.toCharArray() to false)
    compose.waitUntil(20_000) { compose.waitForIdle(); password != null }
    assertEquals("Tr0ub4dor&3", password)
  }

  @Test
  fun `the menu opens with a swipe, and the bar locks and opens the settings`() {
    start("Puddle Penguin")
    waitFor("books.example")
    fun isOpen() = compose.onAllNodesWithContentDescription("Close menu").fetchSemanticsNodes().isNotEmpty()
    fun swipe(gesture: TouchInjectionScope.() -> Unit) {
      compose.onRoot().performTouchInput(gesture)
      compose.waitForIdle()
    }
    swipe { swipeUp() }
    swipe { swipeLeft() }
    assertEquals(false, isOpen())
    swipe { swipeRight(startX = width * 0.3f, endX = width * 0.8f) }
    assertTrue(isOpen())
    swipe { swipeLeft() }
    assertEquals(false, isOpen())

    // Settings and the lock are on the left, the commands of the page on the right
    fun left(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.left
    assertTrue(left("Settings") < left("Lock now") && left("Lock now") < left("New"))
    click("Settings")
    compose.waitForIdle()
    assertEquals(Screen.Settings, model.screens.last())
    model.switchTo(Screen.Passwords)

    unlockAndView()
    click("Unlock")
    waitFor("sam@example.org")
    click("Lock now")
    compose.waitForIdle()
    assertEquals(Screen.Passwords, model.screens.last())

    // Nothing that was typed may be lost by a swipe
    model.createTheme(dev.newandroidpass.ui.dark(dev.newandroidpass.ui.accents[0]))
    compose.waitForIdle()
    swipe { swipeRight(startX = width * 0.3f, endX = width * 0.8f) }
    assertEquals(false, isOpen())
    assertEquals(0, compose.onAllNodesWithText("Lock now").fetchSemanticsNodes().size)
  }

  @Test
  fun `locking forgets everything that was decrypted`() {
    start("Light")
    waitFor("Shopping")
    compose.onAllNodesWithText("Shopping")[0].performClick()
    unlockAndView()
    click("Unlock")
    waitFor("sam@example.org")
    model.lock()
    compose.waitForIdle()
    assertTrue(model.screens.none { it is Screen.View })
    assertEquals(Screen.Category("Shopping"), model.screens.last())
    click("books.example")
    waitFor("Enter your passphrase")
  }
}
