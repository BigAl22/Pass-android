/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass

import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import org.junit.Test

/** Every theme on every page. */
class ThemeToursTest : ScreenTest() {
  private fun tour(theme: String) {
    start(theme)
    waitFor("Shopping")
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

  @Test fun silverWolf() = tour("Silver Wolf")

  @Test fun geiger() = tour("Geiger")

  @Test fun rootAccess() = tour("Root Access")

  @Test fun nightDrive() = tour("Night Drive")

  @Test fun stargazer() = tour("Stargazer")

  @Test fun parchment() = tour("Parchment")

  @Test fun puddlePenguin() = tour("Puddle Penguin")
}
