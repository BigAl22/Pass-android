/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.newandroidpass.AppModel
import dev.newandroidpass.Screen
import dev.newandroidpass.core.Entry
import dev.newandroidpass.core.StoreGit
import dev.newandroidpass.core.Totp
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.delay

const val NO_CATEGORY = "Without category"

@Composable
fun PasswordsScreen(model: AppModel, modifier: Modifier) {
  var search by rememberSaveable { mutableStateOf("") }
  var category by rememberSaveable { mutableStateOf<String?>(null) }
  val categories = model.entries.groupingBy { it.category }.eachCount()
  val selected = category?.takeIf { it in categories }
  Column(modifier) {
    TextBox(
      search,
      { search = it },
      Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
      placeholder = "Search",
      trailing = {
        if (search.isEmpty()) Icon(Icons.Search, modifier = Modifier.padding(horizontal = 14.dp))
        else IconButton(Icons.Close, "Clear search") { search = "" }
      },
    )
    if (search.isEmpty() && categories.size > 1) CategoryTiles(categories, selected) { category = it }
    EntryList(
      model.entries.filter {
        if (search.isEmpty()) selected == null || it.category == selected
        else it.name.contains(search.trim(), ignoreCase = true)
      },
      model.damage.orEmpty().map { it.name }.toSet(),
      Modifier.weight(1f),
      empty =
        if (model.entries.isEmpty()) "There are no passwords yet. Tap New to add the first one."
        else "Nothing found.",
    ) {
      model.view(it)
    }
  }
  CommandBar(
    buildList {
      if (model.remoteUrl != null) {
        val unsent = model.unsent ?: 0
        add(Command(Icons.Sync, if (unsent > 0) "Sync ($unsent)" else "Sync") { model.sync() })
      }
      add(Command(Icons.Add, "New") { model.startNew(selected.orEmpty()) })
    }
  )
}

/** Categories as tiles, like on a start screen. */
@Composable
private fun CategoryTiles(categories: Map<String, Int>, selected: String?, onSelect: (String?) -> Unit) {
  val palette = LocalPalette.current
  Row(
    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    for ((category, count) in categories.toSortedMap(String.CASE_INSENSITIVE_ORDER)) {
      val active = category == selected
      val projected = palette.look == Look.Hologram
      Column(
        Modifier.size(104.dp, 76.dp)
          .clip(palette.shape)
          .background(
            when {
              active && projected -> palette.accent.copy(alpha = 0.3f)
              active -> palette.accent
              else -> palette.control
            }
          )
          .border(1.dp, if (palette.look == Look.Flat) palette.control else palette.outline, palette.shape)
          .clickable(role = Role.Button) { onSelect(if (active) null else category) }
          .padding(8.dp),
        verticalArrangement = Arrangement.SpaceBetween,
      ) {
        val color = if (active && !projected) palette.onAccent else palette.text
        Title("$count", size = 24, color = if (active) color else palette.accentText)
        Label(category.ifEmpty { NO_CATEGORY }, color = color, size = 13, maxLines = 1)
      }
    }
  }
}

@Composable
fun EntryList(
  entries: List<Entry>,
  damaged: Set<String>,
  modifier: Modifier,
  empty: String,
  onClick: (String) -> Unit,
) {
  val groups = entries.groupBy { it.category }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
  LazyColumn(modifier.fillMaxWidth()) {
    if (entries.isEmpty()) item { Label(empty, Modifier.padding(16.dp), LocalPalette.current.dimText) }
    for ((category, members) in groups) {
      item("category $category") {
        Header(category.ifEmpty { NO_CATEGORY }, Modifier.padding(horizontal = 16.dp))
      }
      items(members, { it.name }) { entry ->
        val isDamaged = entry.name in damaged
        Item(
          entry.title,
          subtitle = if (isDamaged) "Damaged, see Health" else null,
          warning = isDamaged,
        ) {
          onClick(entry.name)
        }
      }
    }
  }
}

fun StoreGit.Version.date(): String =
  DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
    .withZone(ZoneId.systemDefault())
    .format(time)

@Composable
fun ViewScreen(model: AppModel, screen: Screen.View, modifier: Modifier) {
  val content = screen.content
  val palette = LocalPalette.current
  var visible by remember(screen) { mutableStateOf(false) }
  var showHistory by remember(screen) { mutableStateOf(false) }
  Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
    Label(Entry(screen.name).category.ifEmpty { NO_CATEGORY }, color = palette.accentText)
    content.username?.let { Value("User name", it) { model.copy(it, "User name") } }
    Value(
      "Password",
      if (visible) content.password else "●".repeat(10),
      mono = visible,
      leading = { IconButton(Icons.Eye, if (visible) "Hide" else "Show") { visible = !visible } },
    ) {
      model.copy(content.password, "Password")
    }
    content.otp?.let { otp -> OneTimeCode(otp) { model.copy(it, "Code") } }
    for (field in content.fields) Value(field.name, field.value) { model.copy(field.value, field.name) }
    if (content.notes.isNotEmpty()) Value("Notes", content.notes, onCopy = null)
    if (showHistory) {
      Header("History")
      val versions by
        produceState<List<StoreGit.Version>?>(null, screen.name) { value = model.history(screen.name) }
      versions?.forEachIndexed { index, version ->
        Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f)) {
            Label(version.date())
            Label(version.message, color = palette.dimText, size = 13)
          }
          if (index > 0) Button("Restore") { model.restore(screen.name, version) }
        }
      }
    }
  }
  CommandBar(
    listOf(
      Command(Icons.Copy, "Copy") { model.copy(content.password, "Password") },
      Command(Icons.Edit, "Edit") { model.startEdit(screen.name, content) },
      Command(Icons.History, "History") { showHistory = !showHistory },
      Command(Icons.Delete, "Delete") { model.delete(screen.name) },
    )
  )
}

@Composable
private fun Value(
  name: String,
  value: String,
  mono: Boolean = false,
  leading: @Composable () -> Unit = {},
  onCopy: (() -> Unit)?,
) {
  Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
      Label(name, color = LocalPalette.current.dimText, size = 13)
      SelectionContainer { Label(value, Modifier.padding(top = 2.dp), size = 17, mono = mono) }
    }
    leading()
    if (onCopy != null) IconButton(Icons.Copy, "Copy $name", onClick = onCopy)
  }
}

@Composable
private fun OneTimeCode(otp: Totp, onCopy: (String) -> Unit) {
  var now by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
  LaunchedEffect(otp) {
    while (true) {
      delay(1000 - System.currentTimeMillis() % 1000)
      now = System.currentTimeMillis() / 1000
    }
  }
  val code = otp.code(now)
  Value("One-time code, valid for ${otp.secondsLeft(now)} seconds", code, mono = true) { onCopy(code) }
}

@Composable
fun EditScreen(model: AppModel, modifier: Modifier) {
  val draft = model.draft
  var visible by remember { mutableStateOf(draft.original == null) }
  Column(
    modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    TextBox(draft.title, { model.draft = draft.copy(title = it) }, header = "Website or app", placeholder = "example.org")
    Column {
      TextBox(
        draft.category,
        { model.draft = draft.copy(category = it) },
        header = "Category",
        placeholder = "For example Shopping",
      )
      val suggestions =
        model.entries.map { it.category }.distinct().filter {
          it.isNotEmpty() && it != draft.category && it.startsWith(draft.category, ignoreCase = true)
        }
      Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        for (category in suggestions) Button(category) { model.draft = draft.copy(category = category) }
      }
    }
    TextBox(draft.username, { model.draft = draft.copy(username = it) }, header = "User name")
    Column {
      TextBox(
        draft.password,
        { model.draft = draft.copy(password = it, generated = false) },
        header = "Password",
        secret = !visible,
        mono = visible,
        trailing = { IconButton(Icons.Eye, if (visible) "Hide" else "Show") { visible = !visible } },
      )
      Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Button("Generate") {
          runCatching { model.settings.generate() }
            .onSuccess { model.draft = draft.copy(password = it, generated = true); visible = true }
            .onFailure { model.report(it.message.orEmpty(), true) }
        }
        Button("Options…") { model.open(Screen.Generator) }
      }
    }
    TextBox(
      draft.extra,
      { model.draft = draft.copy(extra = it) },
      header = "More",
      placeholder = "url: https://…\nnotes, otpauth://…",
      lines = 4,
    )
  }
  CommandBar(
    listOf(
      Command(Icons.Close, "Cancel") { model.back() },
      Command(Icons.Save, "Save") { model.saveDraft() },
    )
  )
}
