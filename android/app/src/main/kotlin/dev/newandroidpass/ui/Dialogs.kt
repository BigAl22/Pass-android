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
import androidx.compose.ui.unit.dp
import dev.newandroidpass.AppModel
import dev.newandroidpass.Question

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
    is Question.Category -> CategoryDialog(question)
    null -> {}
  }
}

@Composable
private fun PassphraseDialog(question: Question.Passphrase) {
  var text by remember(question) { mutableStateOf("") }
  var useFingerprint by remember { mutableStateOf(false) }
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
