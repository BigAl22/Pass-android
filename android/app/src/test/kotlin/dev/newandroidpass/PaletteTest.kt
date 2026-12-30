/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.compose.ui.graphics.Color
import dev.newandroidpass.ui.Backdrop
import dev.newandroidpass.ui.Boxes
import dev.newandroidpass.ui.ColorVariable
import dev.newandroidpass.ui.Corners
import dev.newandroidpass.ui.CustomTheme
import dev.newandroidpass.ui.Lettering
import dev.newandroidpass.ui.Palette
import dev.newandroidpass.ui.TitleEffect
import dev.newandroidpass.ui.accents
import dev.newandroidpass.ui.builtInThemes
import dev.newandroidpass.ui.colorFromHex
import dev.newandroidpass.ui.contrast
import dev.newandroidpass.ui.dark
import dev.newandroidpass.ui.light
import dev.newandroidpass.ui.themeList
import java.io.File
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class PaletteTest {
  private val palettes =
    accents.flatMap { listOf("light ${it.name}" to light(it), "dark ${it.name}" to dark(it)) } + builtInThemes.toList()

  private fun assertReadable(name: String, p: Palette) {
    val pairs =
      listOf(p.background, p.chrome, p.control).flatMap { back ->
        listOf("text" to p.text, "dim" to p.dimText, "error" to p.error, "accent" to p.accentText)
          .map { Triple(it.first, it.second, back) }
      } + Triple("on accent", p.onAccent, p.accent)
    for ((what, front, back) in pairs)
      assertTrue("$name: $what has ${contrast(front, back)}", contrast(front, back) >= 4.5f)
  }

  @Test
  fun `all text is readable`() {
    for ((name, palette) in palettes) {
      assertReadable(name, palette)
      assertReadable("$name, bars", palette.inBars())
      assertEquals(name, palette, palette.readable())
    }
  }

  @Test
  fun `no choice of colours can make the app unreadable`() {
    val random = Random(1)
    fun color() = Color(0xFF000000 or random.nextLong(0x1000000))
    repeat(3000) {
      val wild = ColorVariable.entries.fold(dark(accents[0])) { p, variable -> variable.set(p, color()) }
      assertReadable("$wild", wild.copy(titleEffect = TitleEffect.Projection).readable())
      assertReadable("$wild, bars", wild.readable().inBars())
      assertReadable("matching", Palette.matching(color(), color(), wild))
    }
    val white = ColorVariable.entries.fold(dark(accents[0])) { p, variable -> variable.set(p, Color.White) }
    assertReadable("all white", white.readable())
  }

  @Test
  fun `themes are saved completely`() {
    val changed =
      dark(accents[3]).copy(
        corners = Corners.Cut,
        lettering = Lettering.Typewriter,
        titleEffect = TitleEffect.Glow,
        boxes = Boxes.Brackets,
        backdrop = Backdrop.Horizon,
        outlined = true,
        accentTitles = true,
        hollowTiles = true,
      )
    val themes = (palettes + ("changed" to changed)).map { (name, palette) -> CustomTheme("custom:$name", name, palette) }
    assertEquals(themes, CustomTheme.read(CustomTheme.write(themes)))
  }

  @Test
  fun `themes are sorted by name after the plain ones`() {
    val custom = listOf("my theme 10", "My theme 2", "Ocean", "7 seas").map { CustomTheme("custom:$it", it, dark(accents[0])) }
    val sorted =
      listOf("System", "Light", "Dark", "7 seas", "Geiger", "Hologram", "My theme 2", "my theme 10", "Neon", "Night Drive",
        "Ocean", "Parchment", "Puddle Penguin", "Root Access", "Silver Wolf", "Stargazer")
    assertEquals(sorted, themeList(custom).map { it.second })
    assertEquals("custom:Ocean", themeList(custom).first { it.second == "Ocean" }.first)
  }

  @Test
  fun `themes saved before bars had a colour look the same`() {
    val theme = CustomTheme("custom:1", "Old", dark(accents[0]).copy(chrome = Color.Blue, bars = Color.Blue))
    val old = CustomTheme.write(listOf(theme)).replace(Regex("\"Bars\":\"[^\"]*\",?"), "")
    assertTrue("Bars" !in old)
    assertEquals(theme, CustomTheme.read(old).single())
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun `the app has its name and a white lock`() {
    val context = RuntimeEnvironment.getApplication()
    val name = context.applicationInfo.loadLabel(context.packageManager).toString()
    assertEquals("Passrc — Client for pass", name)
    assertTrue("Too long for the store", name.length <= 30)
    val launcher = context.packageManager.getActivityInfo(ComponentName(context, MainActivity::class.java), 0)
    assertEquals("Passrc", launcher.loadLabel(context.packageManager).toString())
    val size = 432
    fun draw(icon: Drawable): Bitmap =
      Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also {
        icon.setBounds(0, 0, size, size)
        icon.draw(Canvas(it))
      }
    val icon = draw(context.getDrawable(R.mipmap.ic_launcher)!!)
    val background = 0xFF0D1117.toInt()
    // The body, the keyhole in it, and next to the lock. Android only shows the inner two thirds
    assertEquals(listOf(-1, background, background), listOf(0.5f to 0.80f, 0.5f to 0.62f, 0.12f to 0.5f).map { (x, y) -> icon.getPixel((x * size).toInt(), (y * size).toInt()) })
    File("build/screens").mkdirs()
    for ((name, picture) in listOf("Icon" to icon, "Icon-keyboard" to draw(context.getDrawable(R.drawable.ic_suggestion)!!)))
      File("build/screens/$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  @Test
  fun `damaged themes do no harm`() {
    for (text in listOf("", "[", "{}", "[1, null, {}]", """[{"id":"Dark"}]""")) assertEquals(text, emptyList<CustomTheme>(), CustomTheme.read(text))
    val theme = CustomTheme.read("""[{"id":"custom:1","Background":"#12","Accent":"#00ff00","Corners":"Wavy"}]""").single()
    assertEquals("My theme", theme.name)
    assertEquals(dark(accents[0]).copy(accent = Color.Green), theme.palette)
    assertEquals(null, colorFromHex("#-12345"))
  }
}
