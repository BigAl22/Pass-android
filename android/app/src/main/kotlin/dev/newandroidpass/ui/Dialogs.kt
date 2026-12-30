/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.newandroidpass.AppModel
import dev.newandroidpass.Question
import dev.newandroidpass.core.PinLock

@Composable
fun Questions(model: AppModel) {
  when (val question = model.question) {
    is Question.Passphrase -> PassphraseDialog(question)
    is Question.Confirm ->
      ContentDialog(
        question.title,
        { question.answer.complete(false) },
        {
          Button(question.yes, accent = true) { question.answer.complete(true) }
          Button("Cancel") { question.answer.complete(false) }
        },
      ) {
        Label(question.text)
      }
    is Question.Pin -> PinDialog(question)
    is Question.NewPin -> NewPinDialog(question)
    is Question.BackupCode -> BackupCodeDialog(question)
    is Question.Category -> CategoryDialog(question)
    null -> {}
  }
}

@Composable
private fun PassphraseDialog(question: Question.Passphrase) {
  var text by remember(question) { mutableStateOf("") }
  var useFingerprint by remember { mutableStateOf(question.suggestFingerprint) }
  val focus = remember { FocusRequester() }
  val submit = { question.answer.complete(text.toCharArray() to useFingerprint) }
  ContentDialog(
    "Enter your passphrase",
    { question.answer.complete(null) },
    {
      Button("Unlock", accent = true, enabled = text.isNotEmpty()) { submit() }
      Button("Cancel") { question.answer.complete(null) }
    },
  ) {
    question.notice?.let { Label(it, Modifier.padding(bottom = 12.dp), LocalPalette.current.dimText, 14) }
    TextBox(
      text,
      { text = it },
      Modifier.focusRequester(focus),
      header = "For ${question.key.name}",
      secret = true,
      keyboard = KeyboardOptions(imeAction = ImeAction.Done),
      onDone = { submit() },
    )
    if (question.wasWrong)
      Label("That passphrase is not correct.", Modifier.padding(top = 8.dp), LocalPalette.current.error, 14)
    if (question.offerFingerprint)
      Switch("Use my fingerprint next time", useFingerprint, Modifier.padding(top = 8.dp)) {
        useFingerprint = it
      }
  }
  LaunchedEffect(question) { focus.requestFocus() }
}

private val pinKeyboard = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done)

private fun digits(text: String) = text.filter { it in '0'..'9' }.take(PinLock.MAX_LENGTH)

@Composable
private fun PinDialog(question: Question.Pin) {
  var pin by remember(question) { mutableStateOf("") }
  val focus = remember { FocusRequester() }
  val submit = { if (pin.length >= PinLock.MIN_LENGTH) question.answer.complete(pin.toCharArray()) }
  ContentDialog(
    "Enter your PIN",
    { question.answer.complete(null) },
    {
      Button("Unlock", accent = true, enabled = pin.length >= PinLock.MIN_LENGTH) { submit() }
      Button("Use passphrase") { question.answer.complete(null) }
    },
  ) {
    TextBox(
      pin,
      { pin = digits(it) },
      Modifier.focusRequester(focus),
      header = "PIN for ${question.key.name}",
      secret = true,
      keyboard = pinKeyboard,
      onDone = { submit() },
    )
    question.triesLeft?.let {
      val tries = if (it == 1) "1 try" else "$it tries"
      Label("That PIN is not correct. $tries left.", Modifier.padding(top = 8.dp), LocalPalette.current.error, 14)
    }
  }
  LaunchedEffect(question) { focus.requestFocus() }
}

@Composable
private fun NewPinDialog(question: Question.NewPin) {
  var pin by remember(question) { mutableStateOf("") }
  var repeated by remember(question) { mutableStateOf("") }
  var problem by remember(question) { mutableStateOf<String?>(null) }
  val submit = {
    problem = PinLock.problem(pin) ?: if (pin != repeated) "The PINs are not the same." else null
    if (problem == null) question.answer.complete(pin.toCharArray())
  }
  ContentDialog(
    "Choose a PIN",
    { question.answer.complete(null) },
    {
      Button("Save", accent = true, enabled = pin.isNotEmpty() && repeated.isNotEmpty()) { submit() }
      Button("Not now") { question.answer.complete(null) }
    },
  ) {
    Label(
      "It is asked for after the fingerprint. Do not use the PIN of the phone if somebody else knows it.",
      Modifier.padding(bottom = 12.dp),
      LocalPalette.current.dimText,
      14,
    )
    TextBox(pin, { pin = digits(it) }, header = "New PIN", secret = true, keyboard = pinKeyboard.copy(imeAction = ImeAction.Next))
    TextBox(
      repeated,
      { repeated = digits(it) },
      Modifier.padding(top = 12.dp),
      header = "Repeat the PIN",
      secret = true,
      keyboard = pinKeyboard,
      onDone = { submit() },
    )
    problem?.let { Label(it, Modifier.padding(top = 8.dp), LocalPalette.current.error, 14) }
  }
}

@Composable
private fun BackupCodeDialog(question: Question.BackupCode) {
  var code by remember(question) { mutableStateOf("") }
  ContentDialog(
    "Enter the backup code",
    { question.answer.complete(null) },
    {
      Button("Open", accent = true, enabled = code.isNotBlank()) { question.answer.complete(code) }
      Button("Cancel") { question.answer.complete(null) }
    },
  ) {
    Label(
      "This file is an encrypted backup of your key. The code was shown when the backup was made. It is not the passphrase of the key.",
      Modifier.padding(bottom = 12.dp),
      LocalPalette.current.dimText,
      14,
    )
    TextBox(
      code,
      { code = it },
      header = "Backup code",
      keyboard = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
      onDone = { if (code.isNotBlank()) question.answer.complete(code) },
    )
    if (question.wasWrong)
      Label("That code does not open this backup.", Modifier.padding(top = 8.dp), LocalPalette.current.error, 14)
  }
}

@Composable
private fun CategoryDialog(question: Question.Category) {
  var name by remember { mutableStateOf("") }
  ContentDialog(
    "Choose a category",
    { question.answer.complete(null) },
    {
      Button("Create", accent = true, enabled = name.isNotBlank()) { question.answer.complete(name) }
      Button("Without") { question.answer.complete("") }
      Button("Back") { question.answer.complete(null) }
    },
  ) {
    Label(
      "Entries are kept as category/website or app.",
      Modifier.padding(bottom = 12.dp),
      LocalPalette.current.dimText,
      14,
    )
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
      for (category in question.existing)
        Item(category, icon = null) { question.answer.complete(category) }
    }
    TextBox(name, { name = it }, Modifier.padding(top = 12.dp), "New category", "For example Shopping")
  }
}
