/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

enum class Look { Flat, Neon, Hologram }

@Immutable
data class Palette(
  val dark: Boolean,
  val background: Color,
  /** Menu, command bar and dialogs. */
  val chrome: Color,
  /** Text boxes, buttons and list items. */
  val control: Color,
  val text: Color,
  val dimText: Color,
  /** Selected and active parts. */
  val accent: Color,
  /** Accent that is readable as text on [background]. */
  val accentText: Color,
  val outline: Color,
  val divider: Color,
  val error: Color,
  val look: Look = Look.Flat,
) {
  val onAccent
    get() = if (contrast(Color.White, accent) >= 4.5f) Color.White else Color.Black

  val shape: Shape
    get() = if (look == Look.Neon) CutCornerShape(bottomEnd = 10.dp) else RectangleShape
}

fun contrast(a: Color, b: Color): Float {
  val (low, high) = listOf(a.luminance(), b.luminance()).sorted()
  return (high + 0.05f) / (low + 0.05f)
}

class Accent(val name: String, val color: Color, val onDark: Color)

val accents =
  listOf(
    Accent("Blue", Color(0xFF0063B1), Color(0xFF66B3F5)),
    Accent("Teal", Color(0xFF00737A), Color(0xFF4CC2C9)),
    Accent("Green", Color(0xFF107C10), Color(0xFF6CCB5F)),
    Accent("Violet", Color(0xFF744DA9), Color(0xFFBFA3E6)),
    Accent("Magenta", Color(0xFFB4009E), Color(0xFFEE8ADF)),
    Accent("Red", Color(0xFFC50F1F), Color(0xFFFF9187)),
    Accent("Orange", Color(0xFFAD4500), Color(0xFFFFA366)),
    Accent("Graphite", Color(0xFF515C6B), Color(0xFFB3BECC)),
  )

fun light(accent: Accent) =
  Palette(
    dark = false,
    background = Color.White,
    chrome = Color(0xFFF2F2F2),
    control = Color(0xFFEBEBEB),
    text = Color.Black,
    dimText = Color(0xFF5A5A5A),
    accent = accent.color,
    accentText = accent.color,
    outline = Color(0xFF7A7A7A),
    divider = Color(0xFFDCDCDC),
    error = Color(0xFFB30014),
  )

fun dark(accent: Accent) =
  Palette(
    dark = true,
    background = Color.Black,
    chrome = Color(0xFF1F1F1F),
    control = Color(0xFF2B2B2B),
    text = Color.White,
    dimText = Color(0xFFB0B0B0),
    accent = accent.color,
    accentText = accent.onDark,
    outline = Color(0xFF8A8A8A),
    divider = Color(0xFF333333),
    error = Color(0xFFFF99A4),
  )

/** Black and red with bright yellow, cut corners. */
val neon =
  Palette(
    dark = true,
    background = Color(0xFF050304),
    chrome = Color(0xFF190A0D),
    control = Color(0xFF230D11),
    text = Color(0xFFF7ECEC),
    dimText = Color(0xFFFF8F95),
    accent = Color(0xFFFCEE0A),
    accentText = Color(0xFFFCEE0A),
    outline = Color(0xFFC2303F),
    divider = Color(0xFFA32433),
    error = Color(0xFFFF9A52),
    look = Look.Neon,
  )

/** Cold greys with glowing, projected text and orange signals. */
val hologram =
  Palette(
    dark = true,
    background = Color(0xFF10161A),
    chrome = Color(0xFF1B2429),
    control = Color(0xFF242F35),
    text = Color(0xFFDFE6E8),
    dimText = Color(0xFFBCCACE),
    accent = Color(0xFF9FD3E6),
    accentText = Color(0xFF9FD3E6),
    outline = Color(0xFF82949B),
    divider = Color(0xFF3B4A51),
    error = Color(0xFFF2A154),
    look = Look.Hologram,
  )

val themeNames = listOf("System", "Light", "Dark", "Neon", "Hologram")

@Composable
fun paletteFor(theme: String, accent: Int): Palette {
  val color = accents[accent.coerceIn(accents.indices)]
  return when (theme) {
    "Light" -> light(color)
    "Dark" -> dark(color)
    "Neon" -> neon
    "Hologram" -> hologram
    else -> if (isSystemInDarkTheme()) dark(color) else light(color)
  }
}

val LocalPalette = staticCompositionLocalOf { light(accents[0]) }
