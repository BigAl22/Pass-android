/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.ui

import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.newandroidpass.AppModel
import dev.newandroidpass.Screen

@Composable
fun PassTheme(model: AppModel, content: @Composable (Palette) -> Unit) {
  val settings = model.settings
  val draft = model.themeDraft?.takeIf { model.screens.last() == Screen.Theme }?.palette
  val palette = remember(draft) { draft?.readable() } ?: paletteFor(settings.theme, settings.accent, settings.customThemes)
  CompositionLocalProvider(LocalPalette provides palette) { content(palette) }
}

private class Page(val screen: Screen, val icon: androidx.compose.ui.graphics.vector.ImageVector, val title: String)

private val pages =
  listOf(
    Page(Screen.Passwords, Icons.Lock, "Passwords"),
    Page(Screen.Generator, Icons.Dice, "Generator"),
    Page(Screen.Keys, Icons.Key, "Keys"),
    Page(Screen.Health, Icons.Health, "Health"),
  )
private val settingsPage = Page(Screen.Settings, Icons.Settings, "Settings")

@Composable
fun AppFrame(model: AppModel, version: String) {
  val palette = LocalPalette.current
  var menuOpen by remember { mutableStateOf(false) }
  val screen = model.screens.last()
  val page = (pages + settingsPage).firstOrNull { it.screen == screen }
  BackHandler(menuOpen || model.screens.size > 1) { if (menuOpen) menuOpen = false else model.back() }

  val settings = Command(Icons.Settings, "Settings", screen == Screen.Settings) {
    if (screen != Screen.Settings) model.switchTo(Screen.Settings)
  }
  val lock = Command(Icons.Lock, "Lock now") {
    model.lock()
    model.report("Locked.")
  }
  val isEditor = screen == Screen.Edit || screen == Screen.Theme
  val footer =
    when {
      isEditor -> emptyList() // leaving would lose what was typed
      screen is Screen.View -> listOf(lock) // has many commands of its own
      else -> listOf(settings, lock)
    }

  Box(Modifier.fillMaxSize().background(palette.background).backdrop(palette)) {
    Column(
      Modifier.fillMaxSize()
        .onSwipe(toRight = true, enabled = model.isSetUp && !isEditor) { menuOpen = true }
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .hiddenFromScreenReaders(model.question != null || menuOpen)
    ) {
      if (!model.isSetUp) {
        TitleBar("Welcome")
        Status(model)
        SetupScreen(model, Modifier.weight(1f))
      } else {
        TitleBar(
          when (screen) {
            is Screen.Category -> screen.path.replace("/", " / ")
            is Screen.View -> dev.newandroidpass.core.Entry(screen.name).title
            Screen.Edit -> if (model.draft.original == null) "New password" else "Edit"
            Screen.Theme -> "Your theme"
            else -> page?.title.orEmpty()
          }
        ) {
          if (page != null) IconButton(Icons.Menu, "Menu") { menuOpen = true }
          else IconButton(Icons.Back, "Back") { model.back() }
        }
        Status(model)
        val modifier = Modifier.weight(1f)
        CompositionLocalProvider(LocalFooter provides footer) {
          when (screen) {
            Screen.Passwords -> PasswordsScreen(model, "", modifier)
            // Each category has its own search text and position in the list
            is Screen.Category -> key(screen.path) { PasswordsScreen(model, screen.path, modifier) }
            is Screen.View -> ViewScreen(model, screen, modifier)
            Screen.Edit -> EditScreen(model, modifier)
            Screen.Generator -> GeneratorScreen(model, modifier)
            Screen.Keys -> KeysScreen(model, modifier)
            Screen.Health -> HealthScreen(model, modifier)
            Screen.Settings -> SettingsScreen(model, version, modifier)
            Screen.Theme -> ThemeScreen(model, modifier)
          }
        }
      }
    }

    AnimatedVisibility(menuOpen, enter = fadeIn(), exit = fadeOut()) {
      Box(
        Modifier.fillMaxSize().background(Color(0x99000000))
          .onSwipe(toRight = false) { menuOpen = false }
          .clickable(null, null) { menuOpen = false }
      )
    }
    AnimatedVisibility(
      menuOpen,
      enter = slideInHorizontally { -it },
      exit = slideOutHorizontally { -it },
    ) {
      val palette = palette.inBars()
      CompositionLocalProvider(LocalPalette provides palette) {
        Column(
          Modifier.width(300.dp)
            .fillMaxHeight()
            .background(palette.chrome)
            .onSwipe(toRight = false) { menuOpen = false }
            .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
          IconButton(Icons.Menu, "Close menu") { menuOpen = false }
          for (item in pages) {
            val badge =
              model.damage?.size?.takeIf { it > 0 && item.screen == Screen.Health }?.toString()
            MenuItem(item.icon, item.title, item.screen == screen, badge) {
              menuOpen = false
              model.switchTo(item.screen)
            }
          }
        }
      }
    }
    Questions(model)
  }
}

/** Lists and sliders that are moved sideways themselves come first. */
@Composable
private fun Modifier.onSwipe(toRight: Boolean, enabled: Boolean = true, action: () -> Unit): Modifier {
  val current by rememberUpdatedState(action)
  if (!enabled) return this
  return pointerInput(toRight) {
    var distance = 0f
    detectHorizontalDragGestures(
      onDragStart = { distance = 0f },
      onDragEnd = { if ((if (toRight) distance else -distance) > 56.dp.toPx()) current() },
    ) { change, amount ->
      change.consume()
      distance += amount
    }
  }
}

/** For the page behind a dialog. */
fun Modifier.hiddenFromScreenReaders(hidden: Boolean) =
  if (hidden) clearAndSetSemantics {} else this

@Composable
fun TitleBar(title: String, navigation: @Composable () -> Unit = { Spacer(Modifier.width(16.dp)) }) {
  val page = LocalPalette.current
  val palette = page.inBars()
  CompositionLocalProvider(LocalPalette provides palette) {
    Row(
      Modifier.fillMaxWidth().height(56.dp).drawBehind {
        // Also behind the status bar of Android, which is above
        if (page.hasOwnBars) drawRect(palette.background, Offset(0f, -200.dp.toPx()), Size(size.width, size.height + 200.dp.toPx()))
        if (palette.outlined)
          drawRect(palette.divider, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
        if (palette.accentTitles)
          drawRect(palette.accent, Offset(0f, size.height - 3.dp.toPx()), Size(72.dp.toPx(), 3.dp.toPx()))
      },
      verticalAlignment = Alignment.CenterVertically,
    ) {
      navigation()
      Title(
        title,
        Modifier.weight(1f).padding(horizontal = 8.dp),
        color = if (palette.accentTitles) palette.accentText else palette.text,
        weight = if (palette.accentTitles) FontWeight.Medium else FontWeight.Light,
      )
    }
  }
}

/** Turned off in tests, which wait until nothing moves any more. */
val LocalMovingProgress = staticCompositionLocalOf { true }

/** Progress and messages. */
@Composable
fun Status(model: AppModel) {
  val palette = LocalPalette.current
  val busy = model.busy
  if (busy != null) {
    val position = if (LocalMovingProgress.current && animationsEnabled()) progress() else 0.5f
    Column(Modifier.fillMaxWidth()) {
      Spacer(
        Modifier.fillMaxWidth().height(4.dp).drawBehind {
          // Five dots running from left to right
          for (i in 0 until 5) {
            val x = ((position + i * 0.03f) % 1f) * size.width
            drawRect(palette.accentText, Offset(x, 0f), Size(size.height, size.height))
          }
        }
      )
      Label("$busy…", Modifier.padding(horizontal = 16.dp, vertical = 6.dp), palette.dimText, 13)
    }
  }
  model.message?.let { InfoBar(it.text, it.isError) { model.message = null } }
}

@Composable
private fun progress(): Float {
  val transition = rememberInfiniteTransition(label = "progress")
  val position by
    transition.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "dots")
  return position
}

/** Respects "Remove animations" in the settings of Android. */
@Composable
private fun animationsEnabled(): Boolean {
  val resolver = LocalContext.current.contentResolver
  return remember { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f }
}
