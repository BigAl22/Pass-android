/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE
import android.view.autofill.AutofillManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.newandroidpass.AppModel
import dev.newandroidpass.Screen
import dev.newandroidpass.Settings
import dev.newandroidpass.core.KeyInfo
import dev.newandroidpass.core.PasswordGenerator
import dev.newandroidpass.core.PasswordGenerator.CharacterSet

private fun Settings.characterSets() =
  CharacterSet.entries.filter { it.name in generatorSets.split(',') }.toSet()

fun Settings.generate(): String =
  if (generatorUsesWords)
    PasswordGenerator.words(generatorWords, generatorSeparator, generatorCapitalise, generatorDigit)
  else PasswordGenerator.characters(generatorLength, characterSets(), generatorAvoidAmbiguous)

@Composable
private fun Scrolling(modifier: Modifier, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) =
  Column(
    modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
    content = content,
  )

// Setup

@Composable
fun SetupScreen(model: AppModel, modifier: Modifier) {
  var page by remember { mutableIntStateOf(0) }
  var url by remember { mutableStateOf("") }
  var password by remember { mutableStateOf("") }
  val settings = model.settings
  Scrolling(modifier) {
    Label(
      "Your passwords are encrypted with your own key and kept in a folder that also works with the pass command on a computer.",
      Modifier.padding(vertical = 8.dp),
    )
    Pivot(listOf("Start new", "Connect"), page) { page = it }
    if (page == 0) {
      Label(
        "Nothing else is needed. You can add a server later.",
        Modifier.padding(vertical = 8.dp),
        LocalPalette.current.dimText,
      )
      NewKeyForm("Create my store", model::createStore)
    } else {
      Label(
        "Download a store that you already use with pass from your Git server, and import your secret key.",
        Modifier.padding(vertical = 8.dp),
        LocalPalette.current.dimText,
      )
      ServerForm(model, url, { url = it }, password, { password = it })
      Label(
        if (model.keys.isEmpty()) "No GPG key imported yet. It opens your passwords and is not the same as an SSH key."
        else "Keys: " + model.keys.joinToString { it.name },
        Modifier.padding(top = 16.dp, bottom = 6.dp),
      )
      ImportButton(model)
      Button("Connect", Modifier.padding(vertical = 16.dp), accent = true, enabled = url.isNotBlank()) {
        model.connectStore(url, password)
      }
    }
    ThemePicker(model)
    Spacer(Modifier.size(24.dp))
  }
}

@Composable
private fun NewKeyForm(action: String, onCreate: (String, String, String) -> Unit) {
  var name by remember { mutableStateOf("") }
  var passphrase by remember { mutableStateOf("") }
  var repeated by remember { mutableStateOf("") }
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    TextBox(name, { name = it }, header = "Name or email address for the key")
    TextBox(passphrase, { passphrase = it }, header = "Passphrase", secret = true)
    TextBox(repeated, { repeated = it }, header = "Repeat the passphrase", secret = true)
    Button(action, accent = true, enabled = name.isNotBlank() && passphrase.isNotEmpty()) {
      onCreate(name, passphrase, repeated)
    }
  }
}

@Composable
private fun ServerForm(
  model: AppModel,
  url: String,
  onUrl: (String) -> Unit,
  password: String,
  onPassword: (String) -> Unit,
) {
  val settings = model.settings
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    TextBox(url, onUrl, header = "Address", placeholder = "ssh://me@server/~/.password-store")
    if (url.trim().startsWith("http"))
      TextBox(settings.httpsUser, { settings.httpsUser = it }, header = "User name")
    else Switch("Sign in with an SSH key", settings.signInWithKey) { settings.signInWithKey = it }
    if (settings.signInWithKey && !url.trim().startsWith("http")) SshKeyPanel(model)
    else TextBox(password, onPassword, header = "Password or access token", secret = true)
  }
}

@Composable
private fun SshKeyPanel(model: AppModel) {
  val context = LocalContext.current
  val publicKey = model.busy.let { model.sshPublicKey } // read again after each task
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    if (publicKey != null) {
      Label("Add this line to ~/.ssh/authorized_keys on the server:", color = LocalPalette.current.dimText, size = 14)
      SelectionContainer { Label(publicKey, size = 12, mono = true) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
      if (publicKey != null) Button("Share", accent = true) { context.shareText(publicKey) }
      Button(if (publicKey == null) "Create an SSH key" else "Replace") { model.createSshKey() }
    }
  }
}

private fun Context.shareText(text: String) {
  val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
  startActivity(Intent.createChooser(send, null))
}

// Generator

@Composable
fun GeneratorScreen(model: AppModel, modifier: Modifier) {
  val settings = model.settings
  val palette = LocalPalette.current
  var count by remember { mutableIntStateOf(0) }
  val options =
    with(settings) {
      listOf(
        generatorLength, generatorSets, generatorAvoidAmbiguous, generatorUsesWords, generatorWords,
        generatorSeparator, generatorCapitalise, generatorDigit,
      )
    }
  val result = remember(count, options) { runCatching { settings.generate() } }
  val password = result.getOrNull()
  // Opened from an entry that is being edited
  val forDraft = model.screens.contains(Screen.Edit)
  Scrolling(modifier) {
    Pivot(listOf("Characters", "Words"), if (settings.generatorUsesWords) 1 else 0) {
      settings.generatorUsesWords = it == 1
    }
    Column(
      Modifier.fillMaxWidth()
        .padding(vertical = 8.dp)
        .clip(palette.shape)
        .background(palette.control)
        .border(1.dp, if (palette.outlined) palette.outline else palette.control, palette.shape)
        .padding(16.dp)
    ) {
      SelectionContainer {
        Label(
          password ?: result.exceptionOrNull()?.message.orEmpty(),
          color = if (password == null) palette.error else palette.text,
          size = 20,
          mono = true,
        )
      }
    }
    if (settings.generatorUsesWords) {
      Stepper("Words", settings.generatorWords, 3..12) { settings.generatorWords = it }
      Choice(
        "Between the words",
        listOf("-" to "Hyphen", " " to "Space", "." to "Dot", "_" to "Underscore", "" to "Nothing"),
        settings.generatorSeparator,
      ) {
        settings.generatorSeparator = it
      }
      Switch("Capital letters", settings.generatorCapitalise) { settings.generatorCapitalise = it }
      Switch("Add a digit", settings.generatorDigit) { settings.generatorDigit = it }
    } else {
      Stepper("Length", settings.generatorLength, 4..64) { settings.generatorLength = it }
      for (set in CharacterSet.entries) {
        val sets = settings.characterSets()
        Switch(set.name, set in sets) { on ->
          settings.generatorSets = (if (on) sets + set else sets - set).joinToString(",") { it.name }
        }
      }
      Switch("Avoid similar characters", settings.generatorAvoidAmbiguous, note = "0 O 1 l I |") {
        settings.generatorAvoidAmbiguous = it
      }
    }
  }
  CommandBar(
    buildList {
      add(Command(Icons.Dice, "Another") { count++ })
      if (password != null) {
        if (forDraft)
          add(
            Command(Icons.Check, "Use") {
              model.draft = model.draft.copy(password = password, generated = true)
              model.back()
            }
          )
        else add(Command(Icons.Copy, "Copy") { model.copy(password, "Password") })
      }
    }
  )
}

// Keys

@Composable
private fun ImportButton(model: AppModel) {
  val pick = importLauncher(model)
  Button("Import my GPG key") { pick() }
}

@Composable
private fun importLauncher(model: AppModel): () -> Unit {
  val context = LocalContext.current
  val launcher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
      if (uri != null)
        runCatching { context.contentResolver.openInputStream(uri)!!.use { it.readBytes() } }
          .onSuccess(model::importKey)
          .onFailure { model.report("The file could not be read.", true) }
    }
  return { launcher.launch(arrayOf("*/*")) }
}

@Composable
fun KeysScreen(model: AppModel, modifier: Modifier) {
  val context = LocalContext.current
  val palette = LocalPalette.current
  var selected by remember { mutableStateOf<String?>(null) }
  var creating by remember { mutableStateOf(false) }
  var export by remember { mutableStateOf<Pair<KeyInfo, Boolean>?>(null) }
  val pick = importLauncher(model)
  val save =
    rememberLauncherForActivityResult(
      ActivityResultContracts.CreateDocument("application/pgp-keys")
    ) { uri: Uri? ->
      val (key, secret) = export ?: return@rememberLauncherForActivityResult
      if (uri != null)
        runCatching {
            context.contentResolver.openOutputStream(uri)!!.use { it.write(model.exportKey(key, secret)) }
          }
          .onSuccess { model.report("The key was saved.") }
          .onFailure { model.report("The key could not be saved.", true) }
    }

  fun export(key: KeyInfo, secret: Boolean) {
    export = key to secret
    save.launch("${if (secret) "secret" else "public"}-key-${key.fingerprint.takeLast(8)}.asc")
  }

  Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
    if (model.keys.isEmpty()) Label("There are no keys yet.", Modifier.padding(16.dp), palette.dimText)
    for (key in model.keys) {
      Item(
        key.name,
        subtitle =
          (if (key.isSecret) "Your key" else "Only for encrypting") +
            (if (key.canEncrypt) "" else ", expired"),
        icon = Icons.Key,
        warning = !key.canEncrypt,
      ) {
        selected = if (selected == key.fingerprint) null else key.fingerprint
      }
      if (selected == key.fingerprint)
        Column(
          Modifier.padding(start = 72.dp, end = 16.dp, bottom = 12.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          SelectionContainer {
            Label(key.fingerprint.chunked(4).joinToString(" "), color = palette.dimText, size = 13, mono = true)
          }
          if (key.isSecret) {
            Label("The file with the secret key stays protected by your passphrase.", color = palette.dimText, size = 13)
            Button("Export the secret key", accent = true) { export(key, true) }
            if (model.busy.let { model.secrets.hasPassphrase(key.fingerprint) })
              Button("Stop using the fingerprint") {
                model.forgetFingerprint(key)
                selected = null
              }
          }
          Button("Export the public key") { export(key, false) }
          Button("Delete") { model.deleteKey(key) }
        }
    }
    if (creating)
      Column(Modifier.padding(16.dp)) {
        Header("New key")
        NewKeyForm("Create") { name, passphrase, repeated ->
          model.createKey(name, passphrase, repeated)
          creating = false
        }
      }
  }
  CommandBar(
    listOf(
      Command(Icons.Import, "Import") { pick() },
      Command(Icons.Add, "Create") { creating = !creating },
    )
  )
}

// Health

@Composable
fun HealthScreen(model: AppModel, modifier: Modifier) {
  val palette = LocalPalette.current
  Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
    val damage = model.damage
    if (damage != null) {
      Item(
        if (damage.isEmpty()) "All ${model.entries.size} entries are intact"
        else "${damage.size} of ${model.entries.size} entries are damaged",
        subtitle =
          if (damage.isEmpty()) "Every file is a complete encrypted message."
          else "Damaged entries are never sent to your server.",
        icon = if (damage.isEmpty()) Icons.Health else Icons.Warning,
        warning = damage.isNotEmpty(),
      )
      for (item in damage) {
        val intact = item.intactVersion
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
          Title(item.name, size = 17, maxLines = 2)
          Label(item.reason.replaceFirstChar(Char::uppercase) + ".", color = palette.error, size = 14)
          if (intact != null)
            Button("Restore from ${intact.date()}", Modifier.padding(top = 6.dp), accent = true) {
              model.restore(item.name, intact)
            }
          else
            Label(
              "The history contains no intact version. Look for a backup, or replace the password.",
              color = palette.dimText,
              size = 14,
            )
        }
      }
    }
    Column(Modifier.padding(horizontal = 16.dp)) {
      if (model.log.isNotEmpty()) Header("Latest changes")
      for (version in model.log) {
        Label(version.message.lines().first(), Modifier.padding(top = 8.dp), maxLines = 2)
        Label("${version.date()}, ${version.author}", color = palette.dimText, size = 13)
      }
    }
  }
  CommandBar(listOf(Command(Icons.Health, "Check again") { model.checkHealth() }))
}

// Settings

@Composable
fun SettingsScreen(model: AppModel, version: String, modifier: Modifier) {
  val settings = model.settings
  val context = LocalContext.current
  Scrolling(modifier) {
    Panel("Appearance") {
      ThemePicker(model)
      if (settings.theme in plainThemes) {
        Label("Accent colour", Modifier.padding(top = 8.dp, bottom = 6.dp))
        Row(
          Modifier.horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          accents.forEachIndexed { index, accent ->
            Spacer(
              Modifier.size(48.dp)
                .background(accent.color)
                .border(
                  if (index == settings.accent) 3.dp else 0.dp,
                  if (index == settings.accent) LocalPalette.current.text else accent.color,
                )
                .selectable(index == settings.accent, role = Role.RadioButton) { settings.accent = index }
                .semantics { contentDescription = accent.name }
            )
          }
        }
      }
      val palette = LocalPalette.current
      val active = settings.customThemes.firstOrNull { it.id == settings.theme }
      Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button("Make your own", accent = true) { model.createTheme(palette) }
        if (active != null) Button("Edit") { model.openTheme(active) }
      }
    }
    Panel("Security") {
      Choice(
        "Lock after leaving the app for",
        listOf(0 to "At once", 60 to "1 min", 300 to "5 min", 900 to "15 min"),
        settings.lockSeconds,
      ) {
        settings.lockSeconds = it
      }
      Choice(
        "Clear copied passwords after",
        listOf(20 to "20 s", 45 to "45 s", 120 to "2 min", 0 to "Never"),
        settings.clipboardSeconds,
      ) {
        settings.clipboardSeconds = it
      }
      Switch(
        "Ask for a PIN after the fingerprint",
        settings.pinAfterFingerprint,
        note = "Android accepts every fingerprint saved on this phone, also those of other people. Changing this asks for your passphrase once.",
      ) {
        model.setPinAfterFingerprint(it)
      }
      Switch(
        "Allow screenshots",
        settings.allowScreenshots,
        note = "Other apps could then record what is shown here.",
      ) {
        settings.allowScreenshots = it
      }
    }
    Panel("Passwords") {
      Switch("Ask for a category", settings.askForCategory, note = "When a new entry has none") {
        settings.askForCategory = it
      }
      val autofill = context.getSystemService(AutofillManager::class.java)
      if (autofill?.isAutofillSupported == true)
        Button(
          if (autofill.hasEnabledAutofillServices()) "Filling in other apps is on" else "Fill in passwords in other apps…",
          Modifier.padding(vertical = 8.dp),
        ) {
          runCatching {
            context.startActivity(
              Intent(ACTION_REQUEST_SET_AUTOFILL_SERVICE, Uri.parse("package:${context.packageName}"))
            )
          }
        }
    }
    Panel("Server") {
      var url by remember(model.remoteUrl) { mutableStateOf(model.remoteUrl.orEmpty()) }
      var password by remember { mutableStateOf("") }
      ServerForm(model, url, { url = it }, password, { password = it })
      Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Button("Save", accent = true) {
          model.saveServer(url, password.ifEmpty { null })
          password = ""
        }
        Button("Forget identity") { model.forgetServers() }
      }
      Switch("Sync after each change", settings.syncAfterChanges) { settings.syncAfterChanges = it }
    }
    Panel("Name in the history") {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextBox(settings.authorName, { settings.authorName = it }, header = "Name")
        TextBox(settings.authorEmail, { settings.authorEmail = it }, header = "Email address")
        Button("Save") { model.saveAuthor() }
      }
    }
    Panel("About") {
      Label("${context.applicationInfo.loadLabel(context.packageManager)} $version, on Android ${Build.VERSION.RELEASE}")
      Label(
        "Free software under the GNU General Public License 3, without any warranty. Compatible with pass by Jason A. Donenfeld, but not made by its author. Contains work from Android Password Store, PGPainless, Bouncy Castle, JGit, sshj and the word list of the Electronic Frontier Foundation.",
        Modifier.padding(vertical = 8.dp),
        LocalPalette.current.dimText,
        14,
      )
    }
  }
  CommandBar(emptyList())
}
