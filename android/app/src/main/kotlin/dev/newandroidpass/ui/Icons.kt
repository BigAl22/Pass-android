/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Thin line icons, drawn for this app. */
object Icons {
  val Menu = icon("M4,7H20 M4,12H20 M4,17H20")
  val Back = icon("M20,12H4 M11,5L4,12L11,19")
  val Search = icon("M15,10A5.5,5.5 0 1 1 4,10A5.5,5.5 0 1 1 15,10 M13.5,14L20,20.5")
  val Add = icon("M12,4V20 M4,12H20")
  val Sync = icon("M20,5V10H15 M4,19V14H9 M19.5,10A8,8 0 0 0 5.5,8 M4.5,14A8,8 0 0 0 18.5,16")
  val Lock = icon("M5,11H19V20H5Z M8,11V8A4,4 0 0 1 16,8V11")
  val Key = icon("M3,12A4,4 0 1 1 11,12A4,4 0 1 1 3,12 M11,12H21V16 M17,12V15")
  val Dice = icon("M4,4H20V20H4Z M8,8V8.1 M16,8V8.1 M12,12V12.1 M8,16V16.1 M16,16V16.1")
  val Health = icon("M12,3L20,6V12C20,16.5 16.5,19.5 12,21C7.5,19.5 4,16.5 4,12V6Z M8.5,12L11,14.5L15.5,9.5")
  val Settings =
    icon("M4,7H13 M17,7H20 M15,5V9 M4,12H7 M11,12H20 M9,10V14 M4,17H14 M18,17H20 M16,15V19")
  val Copy = icon("M8,8H19V21H8Z M5,16V3H16")
  val Edit = icon("M4,20L5,15.5L16.5,4L20,7.5L8.5,19Z M14,6.5L17.5,10")
  val Delete = icon("M4,6H20 M9,6V3.5H15V6 M6,6L7,21H17L18,6 M10,10V17 M14,10V17")
  val History = icon("M4,12A8,8 0 1 0 6.5,6.2 M6.5,2.5V6.5H10.5 M12,7.5V12L15,14")
  val Eye = icon("M2.5,12C6,6 18,6 21.5,12C18,18 6,18 2.5,12Z M14.5,12A2.5,2.5 0 1 1 9.5,12A2.5,2.5 0 1 1 14.5,12")
  val Save = icon("M4,4H16L20,8V20H4Z M8,4V9H15V4 M7,20V13H17V20")
  val Close = icon("M5,5L19,19 M19,5L5,19")
  val Check = icon("M4,12.5L9.5,18L20,6.5")
  val Import = icon("M12,3V15 M7,10L12,15L17,10 M4,20H20")
  val Export = icon("M12,15V3 M7,8L12,3L17,8 M4,20H20")
  val Warning = icon("M12,3.5L21.5,20.5H2.5Z M12,10V15 M12,17.5V17.6")
  val More = icon("M5,12V12.1 M12,12V12.1 M19,12V12.1")

  private fun icon(path: String) =
    ImageVector.Builder(
        defaultWidth = 20.dp,
        defaultHeight = 20.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
      )
      .addPath(
        pathData = addPathNodes(path),
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.4f,
        strokeLineCap = StrokeCap.Square,
      )
      .build()
}
