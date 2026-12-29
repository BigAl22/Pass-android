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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.newandroidpass.AppModel
import dev.newandroidpass.Screen

@Composable
fun PassTheme(model: AppModel, content: @Composable (Palette) -> Unit) {
  val palette = paletteFor(model.settings.theme, model.settings.accent)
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

  Box(Modifier.fillMaxSize().background(palette.background)) {
    Column(
      Modifier.fillMaxSize()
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
            is Screen.View -> dev.newandroidpass.core.Entry(screen.name).title
            Screen.Edit -> if (model.draft.original == null) "New password" else "Edit"
            else -> page?.title.orEmpty()
          }
        ) {
          if (page != null) IconButton(Icons.Menu, "Menu") { menuOpen = true }
          else IconButton(Icons.Back, "Back") { model.back() }
        }
        Status(model)
        val modifier = Modifier.weight(1f)
        when (screen) {
          Screen.Passwords -> PasswordsScreen(model, modifier)
          is Screen.View -> ViewScreen(model, screen, modifier)
          Screen.Edit -> EditScreen(model, modifier)
          Screen.Generator -> GeneratorScreen(model, modifier)
          Screen.Keys -> KeysScreen(model, modifier)
          Screen.Health -> HealthScreen(model, modifier)
          Screen.Settings -> SettingsScreen(model, version, modifier)
        }
      }
    }

    AnimatedVisibility(menuOpen, enter = fadeIn(), exit = fadeOut()) {
      Box(
        Modifier.fillMaxSize().background(Color(0x99000000)).clickable(null, null) { menuOpen = false }
      )
    }
    AnimatedVisibility(
      menuOpen,
      enter = slideInHorizontally { -it },
      exit = slideOutHorizontally { -it },
    ) {
      Column(
        Modifier.width(300.dp)
          .fillMaxHeight()
          .background(palette.chrome)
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
        Spacer(Modifier.weight(1f))
        MenuItem(Icons.Lock, "Lock now", false) {
          menuOpen = false
          model.lock()
          model.report("Locked.")
        }
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(palette.divider))
        MenuItem(settingsPage.icon, settingsPage.title, screen == Screen.Settings) {
          menuOpen = false
          model.switchTo(Screen.Settings)
        }
      }
    }
    Questions(model)
  }
}

/** For the page behind a dialog. */
fun Modifier.hiddenFromScreenReaders(hidden: Boolean) =
  if (hidden) clearAndSetSemantics {} else this

@Composable
fun TitleBar(title: String, navigation: @Composable () -> Unit = { Spacer(Modifier.width(16.dp)) }) {
  val palette = LocalPalette.current
  Row(
    Modifier.fillMaxWidth().height(56.dp).drawBehind {
      if (palette.look != Look.Flat)
        drawRect(palette.divider, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
      if (palette.look == Look.Neon)
        drawRect(palette.accent, Offset(0f, size.height - 3.dp.toPx()), Size(72.dp.toPx(), 3.dp.toPx()))
    },
    verticalAlignment = Alignment.CenterVertically,
  ) {
    navigation()
    Title(
      title,
      Modifier.weight(1f).padding(horizontal = 8.dp),
      color = if (palette.look == Look.Neon) palette.accent else palette.text,
      weight = if (palette.look == Look.Neon) FontWeight.Medium else FontWeight.Light,
    )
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
