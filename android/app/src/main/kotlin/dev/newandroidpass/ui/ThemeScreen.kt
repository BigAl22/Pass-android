/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import dev.newandroidpass.AppModel

/** Small pictures of all themes to choose from. */
@Composable
fun ThemePicker(model: AppModel) {
  val settings = model.settings
  val custom = settings.customThemes
  Label("Theme", Modifier.padding(top = 10.dp, bottom = 8.dp))
  FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    for ((id, name) in themeList(custom)) {
      ThemeCard(name, paletteFor(id, settings.accent, custom), id == settings.theme) { settings.theme = id }
    }
  }
}

@Composable
private fun ThemeCard(name: String, theme: Palette, active: Boolean, onSelect: () -> Unit) {
  val current = LocalPalette.current
  Column(
    Modifier.width(104.dp).selectable(active, role = Role.RadioButton, onClick = onSelect),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    CompositionLocalProvider(LocalPalette provides theme) {
      Column(
        Modifier.fillMaxWidth()
          .height(66.dp)
          .border(if (active) 3.dp else 1.dp, if (active) current.accentText else current.outline, theme.shape)
          .clip(theme.shape)
          .background(theme.background)
          .backdrop(theme)
          .padding(10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
      ) {
        Title("Aa", size = 18, color = if (theme.accentTitles) theme.accentText else theme.text)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          for (color in listOf(theme.accent, theme.accentText, theme.control, theme.error))
            Spacer(Modifier.size(16.dp, 8.dp).background(color))
        }
      }
    }
    Label(name, Modifier.padding(top = 4.dp), if (active) current.accentText else current.text, 13, maxLines = 1)
  }
}

/** The editor. The whole app already shows the theme while it is edited. */
@Composable
fun ThemeScreen(model: AppModel, modifier: Modifier) {
  val theme = model.themeDraft ?: return
  val palette = theme.palette
  fun change(edit: Palette.() -> Palette) = model.editTheme { it.copy(palette = it.palette.edit()) }
  var opened by remember { mutableStateOf<ColorVariable?>(null) }

  Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
    Label(
      "You see each change at once in the whole app.",
      Modifier.padding(vertical = 8.dp),
      LocalPalette.current.dimText,
      14,
    )
    TextBox(theme.name, { name -> model.editTheme { it.copy(name = name.take(30)) } }, header = "Name of the theme")

    Panel("Colours", Modifier.padding(top = 4.dp)) {
      Label(
        "Choose a background and an accent, then let the other colours follow. Or change each one by yourself.",
        Modifier.padding(vertical = 4.dp),
        LocalPalette.current.dimText,
        14,
      )
      Button("Match the other colours", Modifier.padding(vertical = 6.dp)) {
        change { Palette.matching(background, accent, this) }
      }
      for (variable in ColorVariable.entries) {
        val color = variable.get(palette)
        ColorRow(variable, color, variable == opened) { opened = if (opened == variable) null else variable }
        if (variable == opened) ColorPicker(color) { change { variable.set(this, it) } }
      }
      val shown = LocalPalette.current
      val adjusted = ColorVariable.entries.filter { it.get(shown) != it.get(palette) }
      if (adjusted.isNotEmpty())
        Label(
          "Shown a little differently, because it could not be read: ${adjusted.joinToString { it.label }}",
          Modifier.padding(vertical = 8.dp),
          shown.error,
          14,
        )
    }

    Panel("Style") {
      Choice("Corners", Corners.entries.map { it to it.label }, palette.corners) { change { copy(corners = it) } }
      Choice("Letters", Lettering.entries.map { it to it.label }, palette.lettering) { change { copy(lettering = it) } }
      Choice("Effect of titles", TitleEffect.entries.map { it to it.label }, palette.titleEffect) {
        change { copy(titleEffect = it) }
      }
      Choice("Boxes around settings", Boxes.entries.map { it to it.label }, palette.boxes) { change { copy(boxes = it) } }
      Choice("Backdrop", Backdrop.entries.map { it to it.label }, palette.backdrop) { change { copy(backdrop = it) } }
      Switch("Outlines around buttons", palette.outlined) { change { copy(outlined = it) } }
      Switch("Page titles in colour", palette.accentTitles) { change { copy(accentTitles = it) } }
      Switch("Hollow squares in lists", palette.hollowTiles) { change { copy(hollowTiles = it) } }
    }
  }
  CommandBar(
    listOfNotNull(
      Command(Icons.Delete, "Delete") { model.deleteTheme(theme) }.takeIf { model.isSaved(theme) },
      Command(Icons.Save, "Save") { model.saveTheme() },
    )
  )
}

@Composable
private fun ColorRow(variable: ColorVariable, color: Color, opened: Boolean, onClick: () -> Unit) {
  val palette = LocalPalette.current
  Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Spacer(Modifier.size(36.dp).clip(palette.shape).background(color).border(1.dp, palette.outline, palette.shape))
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
      Label(variable.label, color = if (opened) palette.accentText else palette.text)
      Label(variable.use, color = palette.dimText, size = 13)
    }
    Label(color.toHex(), color = palette.dimText, size = 13, mono = true)
  }
}

private data class Hsv(val hue: Float, val saturation: Float, val brightness: Float) {
  fun toColor() = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue * 360f, saturation, brightness)))
}

private fun Color.toHsv(): Hsv {
  val values = FloatArray(3)
  android.graphics.Color.colorToHSV(toArgb(), values)
  return Hsv(values[0] / 360f, values[1], values[2])
}

@Composable
private fun ColorPicker(color: Color, onChange: (Color) -> Unit) {
  // Grey has no hue and black has no saturation, so the position of the sliders is remembered
  var last by remember { mutableStateOf(color.toHsv()) }
  val position = if (last.toColor() == color) last else color.toHsv()
  var typed by remember { mutableStateOf("") }
  fun move(to: Hsv) {
    last = to
    typed = ""
    onChange(to.toColor())
  }
  Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    ColorSlider("Colour", position.hue, (0..6).map { Hsv(it / 6f, 1f, 1f).toColor() }) { move(position.copy(hue = it)) }
    ColorSlider("Strength", position.saturation, listOf(0f, 1f).map { position.copy(saturation = it, brightness = 1f).toColor() }) {
      move(position.copy(saturation = it))
    }
    ColorSlider("Brightness", position.brightness, listOf(0f, 1f).map { position.copy(brightness = it).toColor() }) {
      move(position.copy(brightness = it))
    }
    TextBox(
      typed.ifEmpty { color.toHex() },
      { text ->
        typed = text.take(7)
        colorFromHex(typed)?.let(onChange)
      },
      header = "Colour code",
      mono = true,
    )
  }
}

@Composable
private fun ColorSlider(label: String, value: Float, colors: List<Color>, onChange: (Float) -> Unit) {
  val palette = LocalPalette.current
  val move by rememberUpdatedState(onChange)
  Row(verticalAlignment = Alignment.CenterVertically) {
    Label(label, Modifier.width(84.dp), palette.dimText, 13)
    Box(
      Modifier.weight(1f)
        .height(40.dp)
        .pointerInput(Unit) { detectTapGestures { move((it.x / size.width).coerceIn(0f, 1f)) } }
        .pointerInput(Unit) {
          detectHorizontalDragGestures { change, _ ->
            change.consume()
            move((change.position.x / size.width).coerceIn(0f, 1f))
          }
        }
        .semantics {
          contentDescription = label
          progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
          setProgress { move(it.coerceIn(0f, 1f)); true }
        }
        .drawBehind {
          val bar = 16.dp.toPx()
          val top = (size.height - bar) / 2
          drawRoundRect(Brush.horizontalGradient(colors), Offset(0f, top), Size(size.width, bar), CornerRadius(bar / 2))
          val center = Offset(value * size.width, size.height / 2)
          drawCircle(palette.background, 13.dp.toPx(), center)
          drawCircle(palette.text, 11.dp.toPx(), center)
        }
    )
  }
}
