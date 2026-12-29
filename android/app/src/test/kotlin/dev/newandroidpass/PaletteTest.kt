/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass

import dev.newandroidpass.ui.accents
import dev.newandroidpass.ui.contrast
import dev.newandroidpass.ui.dark
import dev.newandroidpass.ui.hologram
import dev.newandroidpass.ui.light
import dev.newandroidpass.ui.neon
import org.junit.Assert.assertTrue
import org.junit.Test

class PaletteTest {
  @Test
  fun `all text is readable`() {
    val palettes =
      accents.flatMap { listOf("light ${it.name}" to light(it), "dark ${it.name}" to dark(it)) } +
        listOf("neon" to neon, "hologram" to hologram)
    for ((name, p) in palettes) {
      val pairs =
        listOf(p.background, p.chrome, p.control).flatMap { back ->
          listOf("text" to p.text, "dim" to p.dimText, "error" to p.error, "accent" to p.accentText)
            .map { Triple(it.first, it.second, back) }
        } + Triple("on accent", p.onAccent, p.accent)
      for ((what, front, back) in pairs)
        assertTrue("$name: $what has ${contrast(front, back)}", contrast(front, back) >= 4.5f)
    }
  }
}
