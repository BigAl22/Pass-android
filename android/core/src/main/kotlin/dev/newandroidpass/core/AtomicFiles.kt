/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.core

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.UUID

internal const val TEMP_PREFIX = ".pass-tmp-"

/**
 * Replaces the content of this file, or leaves it as it was: an interrupted write (app killed,
 * battery empty, disk full) never leaves a truncated file behind.
 */
internal fun File.writeAtomically(bytes: ByteArray) {
  val target = canonicalFile // write through links instead of replacing them
  target.parentFile.mkdirs()
  val temp = File(target.parentFile, TEMP_PREFIX + UUID.randomUUID())
  try {
    FileOutputStream(temp).use {
      it.write(bytes)
      it.fd.sync()
    }
    // Read back what has really arrived before giving up the previous version
    if (!temp.readBytes().contentEquals(bytes)) throw IOException("Incomplete write to $target")
    try {
      Files.move(temp.toPath(), target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    } catch (_: AtomicMoveNotSupportedException) {
      Files.move(temp.toPath(), target.toPath(), REPLACE_EXISTING)
    }
  } finally {
    temp.delete() // does nothing after a successful move
  }
}
