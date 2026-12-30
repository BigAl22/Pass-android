/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Controls in the flat style of Windows 10: sharp edges, thin lines, one accent colour.

@Composable
fun Label(
  text: String,
  modifier: Modifier = Modifier,
  color: Color = LocalPalette.current.text,
  size: Int = 15,
  weight: FontWeight = FontWeight.Normal,
  mono: Boolean = false,
  maxLines: Int = Int.MAX_VALUE,
) {
  BasicText(
    text,
    modifier,
    TextStyle(
      color = color,
      fontSize = size.sp,
      lineHeight = (size * 1.35f).sp,
      fontWeight = weight,
      fontFamily = if (mono) FontFamily.Monospace else LocalPalette.current.lettering.family,
    ),
    maxLines = maxLines,
    overflow = TextOverflow.Ellipsis,
  )
}

/** Names and headings, with the effect of the theme. */
@Composable
fun Title(
  text: String,
  modifier: Modifier = Modifier,
  size: Int = 24,
  color: Color = LocalPalette.current.text,
  weight: FontWeight = FontWeight.Light,
  maxLines: Int = 1,
) {
  val palette = LocalPalette.current
  val base =
    TextStyle(
      fontSize = size.sp,
      lineHeight = (size * 1.3f).sp,
      fontWeight = weight,
      fontFamily = palette.lettering.family,
    )
  val style =
    when (palette.titleEffect) {
      TitleEffect.None -> base.copy(color = color)
      TitleEffect.Glow -> base.copy(color = color, shadow = Shadow(palette.glow.copy(alpha = 0.7f), Offset.Zero, blurRadius = 18f))
      TitleEffect.Shadow ->
        base.copy(color = color, shadow = Shadow(palette.glow.copy(alpha = 0.6f), Offset(2f, 0f), blurRadius = 1f))
      TitleEffect.Projection ->
        base.copy(
          brush =
            Brush.verticalGradient(
              0f to palette.text,
              0.6f to lerp(palette.text, palette.glow, 0.3f),
              0.75f to lerp(palette.text, palette.glow, 0.75f),
              1f to palette.text,
              startY = 0f,
              endY = 9f,
              tileMode = TileMode.Repeated,
            ),
          shadow = Shadow(palette.glow.copy(alpha = 0.8f), Offset.Zero, blurRadius = 16f),
        )
    }
  BasicText(text, modifier, style, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

@Composable
fun Header(text: String, modifier: Modifier = Modifier) =
  Title(
    text,
    modifier.padding(top = 20.dp, bottom = 8.dp).semantics { heading() },
    size = 20,
    color = LocalPalette.current.accentText,
  )

@Composable
fun Icon(icon: ImageVector, tint: Color = LocalPalette.current.text, modifier: Modifier = Modifier) =
  Image(icon, null, modifier.size(20.dp), colorFilter = ColorFilter.tint(tint))

@Composable
fun IconButton(icon: ImageVector, description: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
  Box(
    modifier
      .size(48.dp)
      .clickable(role = Role.Button, onClick = onClick)
      .semantics { contentDescription = description },
    contentAlignment = Alignment.Center,
  ) {
    Icon(icon)
  }
}

@Composable
fun Button(
  text: String,
  modifier: Modifier = Modifier,
  accent: Boolean = false,
  enabled: Boolean = true,
  onClick: () -> Unit,
) {
  val palette = LocalPalette.current
  val interaction = remember { MutableInteractionSource() }
  val pressed by interaction.collectIsPressedAsState()
  val fill = if (accent) palette.accent else palette.control
  Box(
    modifier
      .alpha(if (enabled) 1f else 0.4f)
      .defaultMinSize(minWidth = 96.dp, minHeight = 48.dp)
      .clip(palette.shape)
      .background(fill)
      .border(
        if (pressed) 2.dp else 1.dp,
        if (pressed || palette.outlined) palette.outline else fill,
        palette.shape,
      )
      .clickable(interaction, null, enabled, role = Role.Button, onClick = onClick)
      .padding(horizontal = 16.dp, vertical = 10.dp),
    contentAlignment = Alignment.Center,
  ) {
    Label(
      text,
      color = if (accent) palette.onAccent else palette.text,
      weight = if (accent) FontWeight.Medium else FontWeight.Normal,
    )
  }
}

@Composable
fun TextBox(
  value: String,
  onChange: (String) -> Unit,
  modifier: Modifier = Modifier,
  header: String? = null,
  placeholder: String = "",
  secret: Boolean = false,
  mono: Boolean = false,
  lines: Int = 1,
  keyboard: KeyboardOptions = KeyboardOptions.Default,
  onDone: (() -> Unit)? = null,
  trailing: @Composable () -> Unit = {},
) {
  val palette = LocalPalette.current
  val interaction = remember { MutableInteractionSource() }
  val focused by interaction.collectIsFocusedAsState()
  Column(modifier.fillMaxWidth()) {
    if (header != null) Label(header, Modifier.padding(bottom = 6.dp), palette.dimText, 14)
    Row(
      Modifier.fillMaxWidth()
        .clip(palette.shape)
        .background(if (focused || !palette.dark) palette.background else palette.control)
        .border(if (focused) 2.dp else 1.dp, if (focused) palette.accentText else palette.outline, palette.shape),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      BasicTextField(
        value,
        onChange,
        Modifier.weight(1f)
          .semantics { contentDescription = header ?: placeholder }
          .padding(horizontal = 12.dp, vertical = 13.dp),
        textStyle =
          TextStyle(
            color = palette.text,
            fontSize = 16.sp,
            fontFamily = if (mono) FontFamily.Monospace else palette.lettering.family,
          ),
        singleLine = lines == 1,
        minLines = lines,
        cursorBrush = SolidColor(palette.accentText),
        visualTransformation =
          if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        // Password keyboards do not learn what is typed
        keyboardOptions =
          if (keyboard.keyboardType == KeyboardType.NumberPassword) keyboard
          else if (secret || mono) keyboard.copy(keyboardType = KeyboardType.Password, autoCorrectEnabled = false)
          else keyboard,
        keyboardActions = if (onDone != null) KeyboardActions { onDone() } else KeyboardActions.Default,
        interactionSource = interaction,
        decorationBox = { field ->
          Box {
            if (value.isEmpty()) Label(placeholder, color = palette.dimText, size = 16, maxLines = 1)
            field()
          }
        },
      )
      trailing()
    }
  }
}

@Composable
fun Switch(text: String, checked: Boolean, modifier: Modifier = Modifier, note: String? = null, onChange: (Boolean) -> Unit) {
  val palette = LocalPalette.current
  val position by animateDpAsState(if (checked) 28.dp else 6.dp, label = "switch")
  Row(
    modifier
      .fillMaxWidth()
      .toggleable(checked, role = Role.Switch, onValueChange = onChange)
      .padding(vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f).padding(end = 16.dp)) {
      Label(text)
      if (note != null) Label(note, Modifier.padding(top = 2.dp), palette.dimText, 13)
    }
    Box(
      Modifier.size(44.dp, 20.dp)
        .clip(CircleShape)
        .background(if (checked) palette.accent else Color.Transparent)
        .border(2.dp, if (checked) palette.accent else palette.text, CircleShape)
    ) {
      Box(
        Modifier.offset(x = position)
          .align(Alignment.CenterStart)
          .size(10.dp)
          .background(if (checked) palette.onAccent else palette.text, CircleShape)
      )
    }
  }
}

/** Large headings side by side, of which one is active. */
@Composable
fun Pivot(items: List<String>, selected: Int, onSelect: (Int) -> Unit) {
  val palette = LocalPalette.current
  Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
    items.forEachIndexed { index, item ->
      val active = index == selected
      Column(
        Modifier.selectable(active, role = Role.Tab) { onSelect(index) }.padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Title(item, size = 20, color = if (active) palette.text else palette.dimText)
        Spacer(
          Modifier.padding(top = 4.dp)
            .size(28.dp, 3.dp)
            .background(if (active) palette.accentText else Color.Transparent)
        )
      }
    }
  }
}

/** A row of values to choose from. */
@Composable
fun <T> Choice(header: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
  val palette = LocalPalette.current
  Column(Modifier.padding(vertical = 10.dp)) {
    Label(header, Modifier.padding(bottom = 6.dp))
    Row(
      Modifier.horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      for ((value, label) in options) {
        val active = value == selected
        Box(
          Modifier.defaultMinSize(minHeight = 44.dp)
            .clip(palette.shape)
            .background(if (active) palette.accent else palette.control)
            .selectable(active, role = Role.RadioButton) { onSelect(value) }
            .padding(horizontal = 14.dp, vertical = 11.dp),
          contentAlignment = Alignment.Center,
        ) {
          Label(label, color = if (active) palette.onAccent else palette.text, maxLines = 1)
        }
      }
    }
  }
}

/** A number with buttons to change it. */
@Composable
fun Stepper(header: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
  Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Label(header, Modifier.weight(1f))
    Button("–", Modifier.width(52.dp).semantics { contentDescription = "Less" }, enabled = value > range.first) {
      onChange(value - 1)
    }
    Title("$value", Modifier.padding(horizontal = 16.dp), 20)
    Button("+", Modifier.width(52.dp).semantics { contentDescription = "More" }, enabled = value < range.last) {
      onChange(value + 1)
    }
  }
}

/** A list item with a coloured square, like the lists of apps in Windows 10. */
@Composable
fun Item(
  title: String,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  icon: ImageVector? = null,
  warning: Boolean = false,
  trailing: @Composable () -> Unit = {},
  onClick: (() -> Unit)? = null,
) {
  val palette = LocalPalette.current
  Row(
    modifier
      .fillMaxWidth()
      .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
      .padding(horizontal = 16.dp, vertical = 7.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    val square = if (warning) palette.error else palette.accent
    Box(
      Modifier.size(42.dp)
        .clip(palette.shape)
        .then(
          // A projection has edges but no solid areas
          if (palette.hollowTiles)
            Modifier.background(square.copy(alpha = 0.12f)).border(1.dp, square.copy(alpha = 0.7f), palette.shape)
          else Modifier.background(square)
        ),
      contentAlignment = Alignment.Center,
    ) {
      val tint =
        when {
          palette.hollowTiles -> if (warning) palette.error else palette.accentText
          else -> on(square)
        }
      if (icon != null) Icon(icon, tint)
      else Label(title.trim().take(1).uppercase(), color = tint, size = 19)
    }
    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
      Title(title, size = 16, weight = FontWeight.Normal)
      if (subtitle != null) Label(subtitle, color = palette.dimText, size = 13)
    }
    trailing()
  }
}

/** A box around related settings, styled by the theme. */
@Composable
fun Panel(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
  val palette = LocalPalette.current
  Column(modifier.fillMaxWidth().padding(bottom = 16.dp)) {
    Header(title)
    Column(
      Modifier.fillMaxWidth()
        .then(
          when (palette.boxes) {
            Boxes.None -> Modifier
            Boxes.Frame ->
              Modifier.clip(palette.shape)
                .background(palette.chrome.copy(alpha = 0.85f))
                .border(1.dp, palette.outline, palette.shape)
                .padding(horizontal = 16.dp, vertical = 8.dp)
            Boxes.Stripe ->
              Modifier.clip(palette.shape)
                .background(palette.chrome)
                .border(1.dp, palette.outline, palette.shape)
                .drawBehind { drawRect(palette.accent, size = Size(4.dp.toPx(), size.height)) }
                .padding(start = 18.dp, end = 14.dp, top = 6.dp, bottom = 10.dp)
            Boxes.Brackets ->
              Modifier.background(palette.chrome.copy(alpha = 0.6f))
                .drawBehind { brackets(palette) }
                .padding(horizontal = 16.dp, vertical = 8.dp)
          }
        ),
      content = content,
    )
  }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.brackets(palette: Palette) {
  val length = 14.dp.toPx()
  val stroke = 1.5.dp.toPx()
  for (x in listOf(0f, size.width)) for (y in listOf(0f, size.height)) {
    val dx = if (x == 0f) length else -length
    val dy = if (y == 0f) length else -length
    drawLine(palette.accent, Offset(x, y), Offset(x + dx, y), stroke)
    drawLine(palette.accent, Offset(x, y), Offset(x, y + dy), stroke)
  }
  drawRect(palette.error, Offset(0f, length * 1.6f), Size(3.dp.toPx(), length))
}

class Command(val icon: ImageVector, val label: String, val active: Boolean = false, val onClick: () -> Unit)

/** What is always on the left of the command bar. */
val LocalFooter = staticCompositionLocalOf { emptyList<Command>() }

/** The bar at the bottom, with everything that can be done on a page on the right. */
@Composable
fun CommandBar(commands: List<Command>) {
  val palette = LocalPalette.current.inBars()
  CompositionLocalProvider(LocalPalette provides palette) {
    Row(
      Modifier.fillMaxWidth()
        .background(palette.chrome)
        .drawBehind {
          if (palette.outlined) drawRect(palette.divider, size = Size(size.width, 1.dp.toPx()))
        }
    ) {
      for (command in LocalFooter.current) CommandButton(command)
      Spacer(Modifier.weight(1f))
      for (command in commands) CommandButton(command)
    }
  }
}

@Composable
private fun CommandButton(command: Command) {
  val palette = LocalPalette.current
  Column(
    Modifier.widthIn(min = 66.dp)
      .height(60.dp)
      .drawBehind {
        if (command.active) drawRect(palette.accentText, size = Size(size.width, 3.dp.toPx()))
      }
      .clickable(role = Role.Button, onClick = command.onClick)
      .padding(horizontal = 6.dp),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Icon(command.icon, if (palette.outlined || command.active) palette.accentText else palette.text)
    Label(command.label, Modifier.padding(top = 4.dp), size = 12, maxLines = 1)
  }
}

/** Messages below the title bar. */
@Composable
fun InfoBar(text: String, isError: Boolean, onClose: () -> Unit) {
  val palette = LocalPalette.current
  val color = if (isError) palette.error else palette.accentText
  Row(
    Modifier.fillMaxWidth().background(palette.chrome).drawBehind {
      drawRect(color, size = Size(4.dp.toPx(), size.height))
    },
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(if (isError) Icons.Warning else Icons.Check, color, Modifier.padding(start = 16.dp))
    Label(text, Modifier.weight(1f).padding(12.dp), size = 14)
    IconButton(Icons.Close, "Close message", onClick = onClose)
  }
}

/** Shown inside of the window above the page, so it needs a parent that fills the window. */
@Composable
fun ContentDialog(title: String, onDismiss: () -> Unit, buttons: @Composable () -> Unit, content: @Composable ColumnScope.() -> Unit) {
  val palette = LocalPalette.current
  BackHandler(onBack = onDismiss)
  Box(
    Modifier.fillMaxSize()
      .background(Color(0x99000000))
      .pointerInput(Unit) { detectTapGestures {} } // the page behind cannot be used
      .windowInsetsPadding(WindowInsets.safeDrawing)
      .padding(16.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      Modifier.widthIn(max = 460.dp)
        .fillMaxWidth()
        .clip(palette.shape)
        .background(palette.chrome)
        .border(1.dp, palette.accentText, palette.shape)
        .padding(20.dp)
    ) {
      Title(title, Modifier.padding(bottom = 12.dp), 20, weight = FontWeight.Normal, maxLines = 4)
      Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), content = content)
      Row(
        Modifier.fillMaxWidth().padding(top = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
      ) {
        buttons()
      }
    }
  }
}

/** An entry of the menu, marked by a bar on the left when it is active. */
@Composable
fun MenuItem(icon: ImageVector, text: String, active: Boolean, badge: String? = null, onClick: () -> Unit) {
  val palette = LocalPalette.current
  Row(
    Modifier.fillMaxWidth().height(48.dp).selectable(active, role = Role.Tab, onClick = onClick),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Spacer(
      Modifier.width(4.dp)
        .fillMaxHeight(0.5f)
        .background(if (active) palette.accentText else Color.Transparent)
    )
    Icon(icon, if (active) palette.accentText else palette.text, Modifier.padding(start = 10.dp))
    Label(text, Modifier.weight(1f).padding(start = 18.dp))
    if (badge != null)
      Box(Modifier.padding(end = 16.dp).background(palette.error).padding(horizontal = 7.dp, vertical = 1.dp)) {
        Label(badge, color = on(palette.error), size = 13)
      }
  }
}
