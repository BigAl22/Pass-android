/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.core

/**
 * The decrypted text of an entry. As usual with pass, the first line is the password; everything
 * after it is free text in which `name: value` lines and an `otpauth://` line are recognised.
 */
data class EntryContent(val password: String, val extra: String) {

  data class Field(val name: String, val value: String)

  private val lines
    get() = extra.lines()

  val username: String?
    get() = lines.firstNotNullOfOrNull { usernameLine.matchEntire(it)?.groupValues?.get(2)?.trim() }

  /** Named values other than the username. */
  val fields: List<Field>
    get() =
      lines
        .filter { !it.startsWith("otpauth://") && !usernameLine.matches(it) }
        .mapNotNull { line ->
          fieldLine.matchEntire(line)?.let { Field(it.groupValues[1].trim(), it.groupValues[2].trim()) }
        }

  /** Lines without a name. */
  val notes: String
    get() =
      lines
        .filter { !it.startsWith("otpauth://") && !fieldLine.matches(it) && !usernameLine.matches(it) }
        .joinToString("\n")
        .trim()

  val otp: Totp?
    get() = lines.firstOrNull { it.startsWith("otpauth://") }?.let(Totp::parse)

  /** Text without the username line, for editing both separately. */
  val extraWithoutUsername: String
    get() {
      val index = lines.indexOfFirst { usernameLine.matches(it) }
      return lines.filterIndexed { i, _ -> i != index }.joinToString("\n")
    }

  fun toBytes(): ByteArray =
    buildString {
        append(password).append('\n')
        if (extra.isNotBlank()) append(extra.trimEnd()).append('\n')
      }
      .toByteArray()

  companion object {
    private val usernameLine =
      Regex("(login|username|user|account|email|name|id)\\s*:\\s*(\\S.*)", RegexOption.IGNORE_CASE)
    private val fieldLine = Regex("([^:/]{1,40}):\\s+(\\S.*)")

    fun parse(bytes: ByteArray): EntryContent {
      val text = String(bytes, Charsets.UTF_8).replace("\r\n", "\n")
      return EntryContent(text.substringBefore('\n'), text.substringAfter('\n', "").trimEnd('\n'))
    }

    fun of(password: String, username: String, extra: String): EntryContent =
      EntryContent(
        password,
        listOfNotNull(username.trim().ifEmpty { null }?.let { "username: $it" }, extra.ifBlank { null })
          .joinToString("\n"),
      )
  }
}
