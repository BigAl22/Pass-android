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
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import dev.newandroidpass.core.PasswordStore
import dev.newandroidpass.core.StoreGit
import dev.newandroidpass.core.Totp
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.delay

const val NO_CATEGORY = "Without category"
private const val NO_SUBCATEGORY = "Without subcategory"

/** The home page, or the contents of the category [path]. */
@Composable
fun PasswordsScreen(model: AppModel, path: String, modifier: Modifier) {
  var search by rememberSaveable { mutableStateOf("") }
  val searching = search.isNotBlank()
  val prefix = if (path.isEmpty()) "" else "$path/"
  val inside = model.entries.filter { it.name.startsWith(prefix) }
  val damaged = model.damage.orEmpty().map { it.name }.toSet()
  Column(modifier) {
    TextBox(
      search,
      { search = it },
      Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
      placeholder = if (path.isEmpty()) "Search" else "Search in ${path.substringAfterLast('/')}",
      trailing = {
        if (search.isEmpty()) Icon(Icons.Search, modifier = Modifier.padding(horizontal = 14.dp))
        else IconButton(Icons.Close, "Clear search") { search = "" }
      },
    )
    if (path.isEmpty()) DamageWarning(model.damage.orEmpty()) { model.switchTo(Screen.Health) }
    EntryList(
      if (searching)
        inside.filter { it.name.removePrefix(prefix).contains(search.trim(), ignoreCase = true) }
      else inside,
      damaged,
      Modifier.weight(1f),
      empty =
        when {
          searching -> "Nothing found."
          model.entries.isEmpty() -> "There are no passwords yet. Tap New to add the first one."
          inside.isEmpty() -> "This category is empty."
          else -> null
        },
      categories = if (searching) emptyList() else subcategories(inside, prefix),
      page = path,
      onCategory = model::openCategory,
      onClick = model::view,
    )
  }
  CommandBar(
    buildList {
      if (model.remoteUrl != null) {
        val unsent = model.unsent ?: 0
        add(Command(Icons.Sync, if (unsent > 0) "Sync ($unsent)" else "Sync") { model.sync() })
      }
      add(Command(Icons.Add, "New") { model.startNew(path) })
    }
  )
}

/** Stays until all entries are repaired. */
@Composable
private fun DamageWarning(damage: List<PasswordStore.Damage>, onClick: () -> Unit) {
  if (damage.isEmpty()) return
  val palette = LocalPalette.current
  val repairable = damage.count { it.intactVersion != null }
  Row(
    Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
      .fillMaxWidth()
      .clip(palette.shape)
      .background(palette.error.copy(alpha = 0.12f))
      .border(1.dp, palette.error, palette.shape)
      .clickable(role = Role.Button, onClick = onClick)
      .padding(horizontal = 12.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(Icons.Warning, palette.error)
    Column(Modifier.weight(1f).padding(start = 12.dp)) {
      Label(if (damage.size == 1) "1 password is damaged" else "${damage.size} passwords are damaged")
      Label(
        when (repairable) {
          0 -> "Tap to see what you can do."
          damage.size -> "Tap to repair ${if (repairable == 1) "it" else "them"} now."
          else -> "Tap to repair $repairable of them now."
        },
        color = palette.dimText,
        size = 13,
      )
    }
  }
}

/** A category directly below another one, with everything in it. */
class Subcategory(val path: String, val entries: List<Entry>) {
  val name
    get() = path.substringAfterLast('/')
}

fun subcategories(entries: List<Entry>, prefix: String): List<Subcategory> =
  entries
    .filter { '/' in it.name.removePrefix(prefix) }
    .groupBy { prefix + it.name.removePrefix(prefix).substringBefore('/') }
    .map { (path, members) -> Subcategory(path, members) }
    .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })

@Composable
private fun CategoryChip(category: Subcategory, isDamaged: Boolean, onClick: () -> Unit) {
  val palette = LocalPalette.current
  val shape = CircleShape
  Row(
    Modifier.heightIn(min = 32.dp)
      .clip(shape)
      .background(palette.control)
      .border(
        1.dp,
        when {
          isDamaged -> palette.error
          palette.outlined -> palette.outline
          else -> palette.control
        },
        shape,
      )
      .clickable(role = Role.Button, onClick = onClick)
      .padding(horizontal = 12.dp, vertical = 5.dp),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (isDamaged) Icon(Icons.Warning, palette.error, Modifier.size(16.dp))
    Label(category.name, Modifier.weight(1f, fill = false), size = 13, maxLines = 1)
    Label("${category.entries.size}", color = palette.accentText, size = 12)
  }
}

@Composable
fun EntryList(
  entries: List<Entry>,
  damaged: Set<String>,
  modifier: Modifier,
  empty: String?,
  categories: List<Subcategory> = emptyList(),
  page: String = "",
  onCategory: (String) -> Unit = {},
  onClick: (String) -> Unit,
) {
  // Entries that are directly on this page, without a (sub)category, come last
  val groups =
    entries
      .groupBy { it.category }
      .toList()
      .sortedWith(compareBy<Pair<String, List<Entry>>> { it.first == page }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.first })
  LazyColumn(modifier.fillMaxWidth()) {
    if (categories.isNotEmpty())
      item("categories") {
        FlowRow(
          Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          for (category in categories)
            CategoryChip(category, category.entries.any { it.name in damaged }) { onCategory(category.path) }
        }
      }
    if (entries.isEmpty() && empty != null)
      item { Label(empty, Modifier.padding(16.dp), LocalPalette.current.dimText) }
    for ((category, members) in groups) {
      // Without subcategories, the title of the page is enough
      if (category.isEmpty() || category != page || groups.size > 1)
        item("category $category") {
          val name = if (category.isNotEmpty() && category == page) NO_SUBCATEGORY else category
          Header(name.ifEmpty { NO_CATEGORY }, Modifier.padding(horizontal = 16.dp))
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
fun EditScreen(
  model: AppModel,
  modifier: Modifier,
  onOptions: (() -> Unit)? = { model.open(Screen.Generator) },
  onCancel: () -> Unit = { model.back() },
  onSave: () -> Unit = { model.saveDraft() },
) {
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
        if (onOptions != null) Button("Options…", onClick = onOptions)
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
      Command(Icons.Close, "Cancel", onClick = onCancel),
      Command(Icons.Save, "Save", onClick = onSave),
    )
  )
}
