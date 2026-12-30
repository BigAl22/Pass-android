/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// To add a theme, write down its values here and add it to [builtInThemes]. Nothing else is needed.
// Names and designs of other brands must not be used, see PUBLISHING.md.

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
private val neon =
  Palette(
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
    glow = Color(0xFFFF4655),
    corners = Corners.Cut,
    titleEffect = TitleEffect.Shadow,
    boxes = Boxes.Stripe,
    outlined = true,
    accentTitles = true,
  )

/** Cold greys with glowing, projected text and orange signals. */
private val hologram =
  Palette(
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
    glow = Color(0xFF4FC3F7),
    titleEffect = TitleEffect.Projection,
    boxes = Boxes.Brackets,
    outlined = true,
    hollowTiles = true,
  )

/** Dark leather and silver, blood red with amber, and the marks of claws. */
private val silverWolf =
  Palette(
    background = Color(0xFF0F0D0C),
    chrome = Color(0xFF1C1816),
    control = Color(0xFF282220),
    text = Color(0xFFE4E1DC),
    dimText = Color(0xFFB3ABA2),
    accent = Color(0xFF8E1B1B),
    accentText = Color(0xFFE8B04B),
    outline = Color(0xFF85796B),
    divider = Color(0xFF4A3F37),
    error = Color(0xFFFF8A75),
    glow = Color(0xFFB3202A),
    lettering = Lettering.Book,
    boxes = Boxes.Frame,
    backdrop = Backdrop.Scratches,
    outlined = true,
  )

/** The green screen of a wrist computer that has seen better days. */
private val geiger =
  Palette(
    background = Color(0xFF06120A),
    chrome = Color(0xFF0C1F12),
    control = Color(0xFF12301B),
    text = Color(0xFF7BFFA0),
    dimText = Color(0xFF54C878),
    accent = Color(0xFF3BE070),
    accentText = Color(0xFFFFD84D),
    outline = Color(0xFF2F9A52),
    divider = Color(0xFF1D5A31),
    error = Color(0xFFFFA05C),
    glow = Color(0xFF2CFF72),
    corners = Corners.Round,
    lettering = Lettering.Typewriter,
    titleEffect = TitleEffect.Glow,
    boxes = Boxes.Frame,
    backdrop = Backdrop.Scanlines,
    outlined = true,
  )

/** A black terminal with falling code. */
private val rootAccess =
  Palette(
    background = Color.Black,
    chrome = Color(0xFF0B0F0C),
    control = Color(0xFF131A15),
    text = Color(0xFFE6F2E9),
    dimText = Color(0xFF8FA896),
    accent = Color(0xFF00FF66),
    accentText = Color(0xFF00FF66),
    outline = Color(0xFF3E5C48),
    divider = Color(0xFF22352A),
    error = Color(0xFFFF6B8B),
    glow = Color(0xFF00FF66),
    lettering = Lettering.Typewriter,
    boxes = Boxes.Brackets,
    backdrop = Backdrop.Code,
    outlined = true,
    accentTitles = true,
    hollowTiles = true,
  )

/** Pink and cyan over an endless grid. */
private val nightDrive =
  Palette(
    background = Color(0xFF150A2B),
    chrome = Color(0xFF22113F),
    control = Color(0xFF301A57),
    text = Color(0xFFF6EDFF),
    dimText = Color(0xFFC3A9EA),
    accent = Color(0xFFFF4FA3),
    accentText = Color(0xFF4DE8FF),
    outline = Color(0xFF9A56D6),
    divider = Color(0xFF5A2E8C),
    error = Color(0xFFFFB057),
    glow = Color(0xFFFF4FD8),
    corners = Corners.Round,
    titleEffect = TitleEffect.Glow,
    boxes = Boxes.Stripe,
    backdrop = Backdrop.Horizon,
    outlined = true,
    accentTitles = true,
  )

/** Midnight blue with gold. */
private val stargazer =
  Palette(
    background = Color(0xFF070B1D),
    chrome = Color(0xFF111833),
    control = Color(0xFF1B2445),
    text = Color(0xFFEAEFFF),
    dimText = Color(0xFFA7B3D9),
    accent = Color(0xFFF2C14E),
    accentText = Color(0xFFF2C14E),
    outline = Color(0xFF54649C),
    divider = Color(0xFF2B376A),
    error = Color(0xFFFF9C8F),
    glow = Color(0xFFBFD0FF),
    corners = Corners.Round,
    backdrop = Backdrop.Stars,
    hollowTiles = true,
  )

/** Ink on old paper, for reading in daylight. */
private val parchment =
  Palette(
    background = Color(0xFFF6EDD9),
    chrome = Color(0xFFEBDFC4),
    control = Color(0xFFE4D6B7),
    text = Color(0xFF2E2318),
    dimText = Color(0xFF66533D),
    accent = Color(0xFF7A3B1D),
    accentText = Color(0xFF7A3B1D),
    outline = Color(0xFF9C8460),
    divider = Color(0xFFCDBB95),
    error = Color(0xFFA0131B),
    lettering = Lettering.Book,
    boxes = Boxes.Frame,
    outlined = true,
  )

/** A small blue penguin at the water: navy bars over sky blue, with a yellow beak. */
private val puddlePenguin =
  Palette(
    background = Color(0xFFEAF6FD),
    chrome = Color(0xFFCFE8F8),
    control = Color(0xFFD9EEFA),
    text = Color(0xFF12284C),
    dimText = Color(0xFF3F5C82),
    accent = Color(0xFFFFDE83),
    accentText = Color(0xFF1B3A7A),
    outline = Color(0xFF2B4F8C),
    divider = Color(0xFF7FA9D6),
    error = Color(0xFFB3123A),
    glow = Color(0xFF4FA3E0),
    bars = Color(0xFF16305F),
    corners = Corners.Round,
    boxes = Boxes.Frame,
    backdrop = Backdrop.Bubbles,
    outlined = true,
    accentTitles = true,
  )

/** Themes with an accent that can be chosen. */
val plainThemes = listOf("System", "Light", "Dark")

val builtInThemes: Map<String, Palette> =
  linkedMapOf(
    "Neon" to neon,
    "Hologram" to hologram,
    "Silver Wolf" to silverWolf,
    "Geiger" to geiger,
    "Root Access" to rootAccess,
    "Night Drive" to nightDrive,
    "Stargazer" to stargazer,
    "Parchment" to parchment,
    "Puddle Penguin" to puddlePenguin,
  )

/**
 * The ids and names of all themes in the order of the settings: the plain ones, then all others by
 * name, those of the user too. Numbers are compared by value, so 2 comes before 10.
 */
fun themeList(custom: List<CustomTheme>): List<Pair<String, String>> {
  val number = Regex("[0-9]+")
  return plainThemes.map { it to it } +
    (builtInThemes.keys.map { it to it } + custom.map { it.id to it.name })
      .sortedBy { (_, name) -> name.lowercase().replace(number) { it.value.padStart(30, '0') } }
}

@Composable
fun paletteFor(theme: String, accent: Int, custom: List<CustomTheme>): Palette {
  val color = accents[accent.coerceIn(accents.indices)]
  return builtInThemes[theme]
    ?: custom.firstOrNull { it.id == theme }?.palette?.readable()
    ?: if (theme == "Dark" || (theme != "Light" && isSystemInDarkTheme())) dark(color) else light(color)
}
