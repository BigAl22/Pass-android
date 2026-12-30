/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PinLockTest {
  @Test
  fun `only the right PIN opens the secret`() {
    val secret = "correct hörse".toByteArray()
    val data = PinLock.lock(secret, "2580".toCharArray())
    assertArrayEquals(secret, PinLock.open(data, "2580".toCharArray()))
    for (wrong in listOf("2581", "0852", "25800", "")) assertNull(wrong, PinLock.open(data, wrong.toCharArray()))
    assertFalse("The same every time", data.contentEquals(PinLock.lock(secret, "2580".toCharArray())))
  }

  @Test
  fun `easy PINs are refused`() {
    for (bad in listOf("", "123", "1111", "1234", "987654", "12a4", "1234567890123")) assertNotNull(bad, PinLock.problem(bad))
    for (good in listOf("2580", "1357", "1123", "834920")) assertEquals(good, null, PinLock.problem(good))
  }
}
