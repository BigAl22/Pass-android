/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.ui

import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

enum class Corners(val label: String) { Square("Square"), Round("Round"), Cut("Cut") }

enum class Lettering(val label: String, val family: FontFamily) {
  Clean("Clean", FontFamily.SansSerif),
  Book("Book", FontFamily.Serif),
  Typewriter("Typewriter", FontFamily.Monospace),
}

enum class TitleEffect(val label: String) {
  None("None"),
  Glow("Glow"),
  Shadow("Shadow"),
  Projection("Projection"),
}

enum class Boxes(val label: String) { None("None"), Frame("Frame"), Stripe("Stripe"), Brackets("Brackets") }

enum class Backdrop(val label: String) {
  None("None"),
  Scanlines("Scan lines"),
  Stars("Stars"),
  Code("Code"),
  Horizon("Horizon"),
  Scratches("Scratches"),
  Bubbles("Bubbles"),
}

/**
 * The variables of a theme. Every screen takes its looks from here through [LocalPalette] and from
 * nowhere else, so that a theme is nothing but a list of values.
 */
@Immutable
data class Palette(
  val background: Color,
  /** Dialogs, and boxes around settings. */
  val chrome: Color,
  /** Text boxes, buttons and list items. */
  val control: Color,
  val text: Color,
  val dimText: Color,
  /** Selected and active parts. */
  val accent: Color,
  /** Accent that is readable as text. */
  val accentText: Color,
  val outline: Color,
  val divider: Color,
  val error: Color,
  /** Light around titles, and the lines of the backdrop. */
  val glow: Color = accentText,
  /** Title bar, command bar and menu. Like [chrome], the title bar has no colour of its own. */
  val bars: Color = chrome,
  val corners: Corners = Corners.Square,
  val lettering: Lettering = Lettering.Clean,
  val titleEffect: TitleEffect = TitleEffect.None,
  val boxes: Boxes = Boxes.None,
  val backdrop: Backdrop = Backdrop.None,
  /** Lines around buttons and between the parts of a page. */
  val outlined: Boolean = false,
  /** Titles of pages in the accent colour. */
  val accentTitles: Boolean = false,
  /** Squares in lists have edges, but are not filled. */
  val hollowTiles: Boolean = false,
) {
  val dark
    get() = background.luminance() < 0.18f

  val onAccent
    get() = on(accent)

  val shape: Shape
    get() =
      when (corners) {
        Corners.Square -> RectangleShape
        Corners.Round -> RoundedCornerShape(10.dp)
        Corners.Cut -> CutCornerShape(bottomEnd = 10.dp)
      }

  val hasOwnBars
    get() = bars != chrome

  /** For the contents of the bars, which can be dark in a light theme. */
  fun inBars(): Palette {
    if (!hasOwnBars) return this
    val front = on(bars)
    return copy(
        background = bars,
        chrome = bars,
        control = lerp(bars, front, 0.15f),
        text = front,
        dimText = lerp(front, bars, 0.25f),
        accentText = accent,
        outline = lerp(bars, front, 0.5f),
        divider = lerp(bars, front, 0.25f),
      )
      .readable()
  }

  /** Changes colours that could not be read, so that no theme can make the app unusable. */
  fun readable(): Palette {
    val surfaces =
      (0..10).firstNotNullOf { step ->
        listOf(background, lerp(chrome, background, step / 10f), lerp(control, background, step / 10f))
          .let { if (step == 10) List(3) { background } else it }
          .takeIf { backs -> listOf(Color.White, Color.Black).any { isReadable(it, backs) } }
      }
    val extreme = listOf(Color.White, Color.Black).first { isReadable(it, surfaces) }
    fun fix(color: Color): Color =
      (0 until 20).map { if (it == 0) color else lerp(color, extreme, it / 20f) }
        .firstOrNull { isReadable(it, surfaces) } ?: extreme
    return copy(
      chrome = surfaces[1],
      bars = if (hasOwnBars) bars else surfaces[1],
      control = surfaces[2],
      text = fix(text),
      dimText = fix(dimText),
      accentText = fix(accentText),
      error = fix(error),
      // Only a projection writes with it
      glow = if (titleEffect == TitleEffect.Projection) fix(glow) else glow,
    )
  }

  companion object {
    /** All colours that go with these two. */
    fun matching(background: Color, accent: Color, style: Palette): Palette {
      val front = on(background)
      return style
        .copy(
          background = background,
          chrome = lerp(background, front, 0.10f),
          bars = lerp(background, front, 0.10f),
          control = lerp(background, front, 0.17f),
          text = lerp(front, background, 0.05f),
          dimText = lerp(front, background, 0.30f),
          accent = accent,
          accentText = accent,
          outline = lerp(background, front, 0.5f),
          divider = lerp(background, front, 0.25f),
          error = if (front == Color.White) Color(0xFFFF9A9A) else Color(0xFFB30014),
          glow = accent,
        )
        .readable()
    }
  }
}

/** The colours by name, for the editor and for saving. */
enum class ColorVariable(
  val label: String,
  val use: String,
  val get: (Palette) -> Color,
  val set: Palette.(Color) -> Palette,
) {
  Background("Background", "Behind everything", { it.background }, { copy(background = it) }),
  Accent("Accent", "Main buttons and selected parts", { it.accent }, { copy(accent = it) }),
  AccentText("Headings", "Headings and active icons", { it.accentText }, { copy(accentText = it) }),
  Text("Text", "Names and most text", { it.text }, { copy(text = it) }),
  DimText("Faint text", "Explanations", { it.dimText }, { copy(dimText = it) }),
  Bars("Bars", "Title, bottom bar and menu", { it.bars }, { copy(bars = it) }),
  Chrome("Dialogs", "Dialogs and boxes", { it.chrome }, { copy(chrome = it) }),
  Control("Controls", "Buttons and text boxes", { it.control }, { copy(control = it) }),
  Outline("Outlines", "Around boxes and buttons", { it.outline }, { copy(outline = it) }),
  Divider("Dividers", "Lines between parts", { it.divider }, { copy(divider = it) }),
  Error("Warnings", "Errors and damage", { it.error }, { copy(error = it) }),
  Glow("Glow", "Title effects and the backdrop", { it.glow }, { copy(glow = it) }),
}

private const val READABLE = 4.5f // the value of the accessibility guidelines

private fun isReadable(color: Color, backs: List<Color>) = backs.all { contrast(color, it) >= READABLE }

/** White or black, whichever can be read on [back]. */
fun on(back: Color): Color = if (contrast(Color.White, back) >= READABLE) Color.White else Color.Black

fun contrast(a: Color, b: Color): Float {
  val (low, high) = listOf(a.luminance(), b.luminance()).sorted()
  return (high + 0.05f) / (low + 0.05f)
}

fun Color.toHex() = "#%06X".format(toArgb() and 0xFFFFFF)

/** Reads `#RRGGBB`, also without `#`. */
fun colorFromHex(text: String): Color? =
  text.trim().removePrefix("#")
    .takeIf { it.length == 6 && it.all { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' } }
    ?.let { Color(0xFF000000 or it.toLong(16)) }

/** A theme made by the user. */
@Immutable
data class CustomTheme(val id: String, val name: String, val palette: Palette) {
  fun toJson(): JSONObject =
    JSONObject().put("id", id).put("name", name).apply {
      for (variable in ColorVariable.entries) put(variable.name, variable.get(palette).toHex())
      put("Corners", palette.corners.name)
      put("Lettering", palette.lettering.name)
      put("TitleEffect", palette.titleEffect.name)
      put("Boxes", palette.boxes.name)
      put("Backdrop", palette.backdrop.name)
      put("Outlined", palette.outlined)
      put("AccentTitles", palette.accentTitles)
      put("HollowTiles", palette.hollowTiles)
    }

  companion object {
    const val PREFIX = "custom:"

    fun write(themes: List<CustomTheme>): String = JSONArray(themes.map { it.toJson() }).toString()

    /** Values that are missing or unknown are taken from the dark theme. */
    fun read(text: String): List<CustomTheme> {
      val array = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
      return (0 until array.length()).mapNotNull { array.optJSONObject(it) }.mapNotNull(::fromJson)
    }

    private fun fromJson(json: JSONObject): CustomTheme? {
      val id = json.optString("id").takeIf { it.startsWith(PREFIX) } ?: return null
      val base = dark(accents[0])
      val colors =
        ColorVariable.entries.fold(base) { palette, variable ->
          // Older themes have no colour for the bars, which were like dialogs
          val value = json.optString(variable.name).ifEmpty { if (variable == ColorVariable.Bars) json.optString("Chrome") else "" }
          colorFromHex(value)?.let { variable.set(palette, it) } ?: palette
        }
      fun <T : Enum<T>> List<T>.named(key: String) = firstOrNull { it.name == json.optString(key) } ?: first()
      return CustomTheme(
        id,
        json.optString("name").ifBlank { "My theme" },
        colors.copy(
          corners = Corners.entries.named("Corners"),
          lettering = Lettering.entries.named("Lettering"),
          titleEffect = TitleEffect.entries.named("TitleEffect"),
          boxes = Boxes.entries.named("Boxes"),
          backdrop = Backdrop.entries.named("Backdrop"),
          outlined = json.optBoolean("Outlined"),
          accentTitles = json.optBoolean("AccentTitles"),
          hollowTiles = json.optBoolean("HollowTiles"),
        ),
      )
    }
  }
}

val LocalPalette = staticCompositionLocalOf { light(accents[0]) }
