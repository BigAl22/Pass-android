/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.core

import java.security.SecureRandom

/** Creates passwords from a cryptographically secure source, all choices being equally likely. */
object PasswordGenerator {

  private val random = SecureRandom()

  const val DEFAULT_LENGTH = 25 // as in pass
  const val MAX_LENGTH = 256

  enum class CharacterSet(val characters: String) {
    Lowercase(('a'..'z').joinToString("")),
    Uppercase(('A'..'Z').joinToString("")),
    Digits(('0'..'9').joinToString("")),
    Symbols("!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~"), // [:punct:]
  }

  private const val AMBIGUOUS = "0O1lI|"

  /** Random characters, with at least one of each of the selected [sets]. */
  fun characters(length: Int, sets: Set<CharacterSet>, avoidAmbiguous: Boolean = false): String {
    if (sets.isEmpty()) throw PassException("Select at least one kind of character.")
    if (length < sets.size) throw PassException("The password has to be longer for this selection.")
    val pools = sets.map { set ->
      if (avoidAmbiguous) set.characters.filter { it !in AMBIGUOUS } else set.characters
    }
    val all = pools.joinToString("")
    // Starting over keeps all valid passwords equally likely, unlike replacing single characters
    while (true) {
      val password = String(CharArray(length.coerceAtMost(MAX_LENGTH)) { all[random.nextInt(all.length)] })
      if (pools.all { pool -> password.any { it in pool } }) return password
    }
  }

  private val words: List<String> by lazy {
    val stream = PasswordGenerator::class.java.getResourceAsStream("/wordlist.txt")!!
    stream.bufferedReader().useLines { lines ->
      lines.filter { it.isNotBlank() }.map { it.trim().split(Regex("\\s+")).last() }.toList()
    }
  }

  val wordCount
    get() = words.size

  /** Random words from the EFF long list, about 12.9 bits each. */
  fun words(count: Int, separator: String = "-", capitalise: Boolean = false, digit: Boolean = false): String {
    if (count < 1) throw PassException("Use at least one word.")
    val chosen =
      MutableList(count) {
        val word = words[random.nextInt(words.size)]
        if (capitalise) word.replaceFirstChar(Char::uppercase) else word
      }
    if (digit) {
      val index = random.nextInt(count)
      chosen[index] += random.nextInt(10)
    }
    return chosen.joinToString(separator)
  }
}
