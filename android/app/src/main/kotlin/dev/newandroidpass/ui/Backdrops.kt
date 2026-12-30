/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.random.Random

/** The faint picture behind a page. It does not move, which saves the battery. */
@Composable
fun Modifier.backdrop(palette: Palette): Modifier {
  val glow = palette.glow
  return when (palette.backdrop) {
    Backdrop.None -> this
    Backdrop.Scanlines ->
      drawBehind {
        val step = 4.dp.toPx()
        var y = 0f
        while (y < size.height) {
          drawRect(glow.copy(alpha = 0.05f), Offset(0f, y), Size(size.width, step / 2))
          y += step
        }
      }
    Backdrop.Stars -> drawBehind { stars(glow) }
    Backdrop.Horizon -> drawBehind { horizon(palette) }
    Backdrop.Scratches -> drawBehind { scratches(glow) }
    Backdrop.Bubbles -> drawBehind { bubbles(glow) }
    Backdrop.Code -> code(glow)
  }
}

private fun DrawScope.stars(color: Color) {
  val random = Random(7) // the same sky every time
  repeat(130) {
    val center = Offset(random.nextFloat() * size.width, random.nextFloat() * size.height)
    val brightness = random.nextFloat()
    drawCircle(color.copy(alpha = 0.10f + 0.45f * brightness * brightness), (0.5f + 1.1f * brightness).dp.toPx(), center)
  }
}

private fun DrawScope.bubbles(color: Color) {
  val random = Random(5)
  repeat(34) {
    // More of them near the bottom, where they come from
    val height = 1f - random.nextFloat() * random.nextFloat()
    val center = Offset(random.nextFloat() * size.width, height * size.height)
    val radius = size.width * (0.008f + 0.05f * random.nextFloat() * random.nextFloat())
    drawCircle(color.copy(alpha = 0.10f), radius, center)
    drawCircle(color.copy(alpha = 0.38f), radius, center, style = Stroke(1.2.dp.toPx()))
    drawCircle(Color.White.copy(alpha = 0.7f), radius * 0.2f, center - Offset(radius * 0.4f, radius * 0.4f))
  }
}

private fun DrawScope.horizon(palette: Palette) {
  val top = size.height * 0.72f
  val middle = size.width / 2
  val radius = size.width * 0.27f
  // The setting sun, cut into stripes
  val sun = Brush.verticalGradient(listOf(palette.error, palette.accent), top - radius, top)
  val stripes = 9
  val circle = Path().apply { addOval(Rect(Offset(middle, top), radius)) }
  clipPath(circle) {
    for (i in 0 until stripes) {
      val y = top - radius + radius * i / stripes
      drawRect(sun, Offset(middle - radius, y), Size(radius * 2, radius / stripes * (1f - i * 0.07f)), alpha = 0.22f)
    }
  }
  val line = palette.glow.copy(alpha = 0.28f)
  val stroke = 1.dp.toPx()
  for (i in 0..9) {
    val y = top + (size.height - top) * (i / 9f) * (i / 9f)
    drawLine(line, Offset(0f, y), Offset(size.width, y), stroke)
  }
  for (i in -12..12)
    drawLine(line, Offset(middle + i * size.width * 0.05f, top), Offset(middle + i * size.width * 0.28f, size.height), stroke)
}

private fun DrawScope.scratches(color: Color) {
  val height = size.height * 0.30f
  val width = 9.dp.toPx()
  for (i in 0 until 3) {
    val start = Offset(size.width * (0.62f + i * 0.13f), size.height * (0.57f + i * 0.025f))
    val end = Offset(start.x - size.width * 0.22f, start.y + height * (1f - 0.12f * i))
    val bend = Offset((start.x + end.x) / 2 + width * 2, (start.y + end.y) / 2)
    val path = Path().apply {
      moveTo(start.x, start.y)
      quadraticTo(bend.x - width, bend.y, end.x, end.y)
      quadraticTo(bend.x + width, bend.y, start.x, start.y)
    }
    drawPath(path, color.copy(alpha = 0.32f))
  }
}

@Composable
private fun Modifier.code(color: Color): Modifier {
  val measurer = rememberTextMeasurer(0)
  return drawWithCache {
    val random = Random(11)
    val characters = "0123456789ABCDEF<>/{}[]$#*+=;:"
    val step = 24.dp.toPx()
    val style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp)
    val columns =
      List((size.width / step).toInt() + 1) { column ->
        val text = List(random.nextInt(10, 34)) { characters.random(random) }.joinToString("\n")
        val layout = measurer.measure(text, style)
        val end = (0.2f + random.nextFloat()) * size.height
        layout to Offset(column * step + 6.dp.toPx(), end - layout.size.height)
      }
    onDrawBehind {
      for ((layout, position) in columns) {
        // The newest character at the bottom is the brightest
        val fade = Brush.verticalGradient(listOf(color.copy(alpha = 0f), color.copy(alpha = 0.26f)), 0f, layout.size.height.toFloat())
        drawText(layout, fade, position)
      }
    }
  }
}
