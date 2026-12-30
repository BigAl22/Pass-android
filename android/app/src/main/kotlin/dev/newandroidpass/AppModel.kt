/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.newandroidpass.core.Author
import dev.newandroidpass.core.Entry
import dev.newandroidpass.core.EntryContent
import dev.newandroidpass.core.GitAuth
import dev.newandroidpass.core.KeyInfo
import dev.newandroidpass.core.Keyring
import dev.newandroidpass.core.KnownHosts
import dev.newandroidpass.core.LocalNetwork
import dev.newandroidpass.core.PassException
import dev.newandroidpass.core.PasswordStore
import dev.newandroidpass.core.PinLock
import dev.newandroidpass.core.SshKeyPair
import dev.newandroidpass.core.StoreGit
import dev.newandroidpass.ui.CustomTheme
import dev.newandroidpass.ui.Palette
import dev.newandroidpass.ui.builtInThemes
import dev.newandroidpass.ui.plainThemes
import java.io.File
import java.util.UUID
import javax.crypto.Cipher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface Screen {
  data object Passwords : Screen

  /** The contents of one category, e.g. `Work/Servers`. */
  data class Category(val path: String) : Screen

  data class View(val name: String, val content: EntryContent) : Screen
  data object Edit : Screen
  data object Generator : Screen
  data object Keys : Screen
  data object Health : Screen
  data object Settings : Screen

  /** The editor for themes. */
  data object Theme : Screen
}

/** An entry being written. [original] is null for a new one. */
data class Draft(
  val original: String? = null,
  val category: String = "",
  val title: String = "",
  val username: String = "",
  val password: String = "",
  val extra: String = "",
  val generated: Boolean = false,
) {
  val name
    get() = listOf(category.trim().trim('/'), title.trim()).filter { it.isNotEmpty() }.joinToString("/")
}

data class Message(val text: String, val isError: Boolean)

/** A question that the app is waiting for. */
sealed interface Question {
  class Passphrase(
    val key: KeyInfo,
    val offerFingerprint: Boolean,
    val wasWrong: Boolean,
    val notice: String? = null,
    val suggestFingerprint: Boolean = false,
  ) : Question {
    val answer = CompletableDeferred<Pair<CharArray, Boolean>?>()
  }

  /** The answer is null to use the passphrase instead. */
  class Pin(val key: KeyInfo, val triesLeft: Int?) : Question {
    val answer = CompletableDeferred<CharArray?>()
  }

  class NewPin : Question {
    val answer = CompletableDeferred<CharArray?>()
  }

  class Confirm(val title: String, val text: String, val yes: String) : Question {
    val answer = CompletableDeferred<Boolean>()
  }

  class BackupCode(val wasWrong: Boolean) : Question {
    val answer = CompletableDeferred<String?>()
  }

  class Category(val existing: List<String>) : Question {
    /** Null to go back, empty to save without a category. */
    val answer = CompletableDeferred<String?>()
  }
}

/** Shows the prompts of Android, implemented by the visible activity. */
interface Authenticator {
  val hasFingerprint: Boolean

  /** Returns null if the user prefers to type the passphrase. */
  suspend fun unlock(cipher: Cipher, title: String): Cipher?

  /** Asks for access to the local network if needed. Returns whether the app has it. */
  suspend fun allowLocalNetwork(): Boolean
}

class AppModel(private val context: Context) : KnownHosts {
  val settings = Settings(context)
  val secrets = Secrets(context)
  val keyring = Keyring(File(context.filesDir, "keys"))
  val store = PasswordStore(File(context.filesDir, "store"), keyring)
  var authenticator: Authenticator? = null

  private val scope = MainScope()
  private val storeAccess = Mutex()

  var isSetUp by mutableStateOf(store.isInitialised)
    private set

  var entries by mutableStateOf<List<Entry>>(emptyList())
    private set

  var keys by mutableStateOf<List<KeyInfo>>(emptyList())
    private set

  var damage by mutableStateOf<List<PasswordStore.Damage>?>(null)
    private set

  var log by mutableStateOf<List<StoreGit.Version>>(emptyList())
    private set

  var unsent by mutableStateOf<Int?>(null)
    private set

  var remoteUrl by mutableStateOf<String?>(null)
    private set

  var busy by mutableStateOf<String?>(null)
    private set

  var message by mutableStateOf<Message?>(null)
  var question by mutableStateOf<Question?>(null)
    private set

  var draft by mutableStateOf(Draft())
  val screens = mutableStateListOf<Screen>(Screen.Passwords)

  private val loading = scope.launch { refresh() }

  // Navigation

  fun open(screen: Screen) {
    message = null
    screens += screen
  }

  /** Switches to a page of the menu. */
  fun switchTo(screen: Screen) {
    message = null
    screens.clear()
    screens += Screen.Passwords
    if (screen != Screen.Passwords) screens += screen
    if (screen == Screen.Health) checkHealth()
  }

  fun openCategory(path: String) = open(Screen.Category(path))

  /** Returns to the list of passwords that the user came from. */
  private fun backToList() {
    message = null
    while (screens.size > 1) {
      val screen = screens.last()
      if (screen is Screen.Category && entries.any { it.name.startsWith(screen.path + "/") }) break
      screens.removeAt(screens.lastIndex)
    }
  }

  fun back(): Boolean {
    if (screens.size == 1) return false
    val theme = themeDraft
    if (screens.last() == Screen.Theme && theme != unchangedTheme)
      run("Closing") {
        if (confirm("Discard your changes?", "The theme ${theme?.name} has not been saved.", "Discard")) closeTheme()
      }
    else screens.removeAt(screens.lastIndex)
    return true
  }

  // Themes

  /** The theme in the editor. */
  var themeDraft by mutableStateOf<CustomTheme?>(null)
    private set

  private var unchangedTheme: CustomTheme? = null

  /** Starts with the colours that are visible now. */
  fun createTheme(palette: Palette) =
    openTheme(CustomTheme(CustomTheme.PREFIX + UUID.randomUUID(), "My theme", palette))

  fun openTheme(theme: CustomTheme) {
    themeDraft = theme
    unchangedTheme = theme
    open(Screen.Theme)
  }

  fun editTheme(edit: (CustomTheme) -> CustomTheme) {
    themeDraft = themeDraft?.let(edit)
  }

  fun isSaved(theme: CustomTheme) = settings.customThemes.any { it.id == theme.id }

  fun saveTheme() {
    val draft = themeDraft ?: return
    val others = settings.customThemes.filter { it.id != draft.id }
    val names = plainThemes + builtInThemes.keys + others.map { it.name }
    val wanted = draft.name.trim().ifEmpty { "My theme" }
    val name = (sequenceOf(wanted) + generateSequence(2) { it + 1 }.map { "$wanted $it" }).first { it !in names }
    val theme = draft.copy(name = name)
    settings.customThemes = settings.customThemes.let { all ->
      if (isSaved(theme)) all.map { if (it.id == theme.id) theme else it } else all + theme
    }
    settings.theme = theme.id
    closeTheme()
    message = Message("The theme $name is saved.", isError = false)
  }

  fun deleteTheme(theme: CustomTheme) = run("Deleting") {
    if (!confirm("Delete the theme ${theme.name}?", "This cannot be undone.", "Delete")) return@run
    settings.customThemes = settings.customThemes.filter { it.id != theme.id }
    if (settings.theme == theme.id) settings.theme = "System"
    closeTheme()
  }

  private fun closeTheme() {
    screens.remove(Screen.Theme)
    themeDraft = null
    unchangedTheme = null
  }

  // Running tasks

  private fun run(label: String, block: suspend () -> Unit) {
    if (busy != null) return
    busy = label
    message = null
    scope.launch {
      try {
        block()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        message = Message(e.message ?: e.javaClass.simpleName, isError = true)
      } finally {
        busy = null
      }
    }
  }

  private suspend fun <T> io(block: () -> T): T =
    withContext(Dispatchers.IO) { storeAccess.withLock { block() } }

  private suspend fun <T> ask(question: Question, answer: CompletableDeferred<T>): T {
    this.question = question
    return try {
      answer.await()
    } finally {
      this.question = null
    }
  }

  private suspend fun confirm(title: String, text: String, yes: String): Boolean =
    withContext(Dispatchers.Main) { Question.Confirm(title, text, yes).let { ask(it, it.answer) } }

  private suspend fun refresh() {
    class State(
      val keys: List<KeyInfo>,
      val isSetUp: Boolean,
      val entries: List<Entry>,
      val unsent: Int?,
      val remoteUrl: String?,
    )
    val state = io {
      State(
        keyring.list(),
        store.isInitialised,
        if (store.isInitialised) store.entries() else emptyList(),
        store.git.unsentChanges(),
        store.git.remoteUrl,
      )
    }
    keys = state.keys
    isSetUp = state.isSetUp
    entries = state.entries
    unsent = state.unsent
    remoteUrl = state.remoteUrl
    findDamage()
  }

  /** Keeps the warnings about damaged entries up to date. */
  private suspend fun findDamage() {
    damage =
      try {
        io { if (store.isInitialised) store.checkHealth() else null }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        null // not known, the page for it shows the reason
      }
  }

  // Locking

  private val session = mutableMapOf<String, CharArray>()
  private var lockTimer: Job? = null
  private var hiddenSince: Long? = null
  private var visibleWindows = 0

  fun lock() {
    session.values.forEach { it.fill('\u0000') }
    session.clear()
    draft = Draft()
    if (screens.any { it is Screen.View || it is Screen.Edit }) backToList()
  }

  fun onHidden() {
    // The window for autofill can be above the main one
    if (--visibleWindows > 0) return
    hiddenSince = System.currentTimeMillis()
    lockTimer?.cancel()
    lockTimer = scope.launch {
      delay(settings.lockSeconds * 1000L)
      lock()
    }
  }

  fun onVisible() {
    visibleWindows++
    lockTimer?.cancel()
    // The timer does not run while Android has frozen the app
    val hidden = hiddenSince ?: return
    hiddenSince = null
    if (System.currentTimeMillis() - hidden >= settings.lockSeconds * 1000L) lock()
    // Running tasks look for damage themselves when they are done
    if (busy == null) scope.launch { findDamage() }
  }

  /** Returns the passphrase of a key, or null if the user cancelled. */
  private suspend fun unlock(fingerprint: String): CharArray? {
    session[fingerprint]?.let { return it.copyOf() }
    // Autofill can ask for a password at once when it starts the app
    loading.join()
    val key = keys.first { it.fingerprint == fingerprint }
    if (!key.needsPassphrase) return CharArray(0)
    val authenticator = authenticator
    val hasFingerprint = authenticator?.hasFingerprint == true
    var notice: String? = null
    if (hasFingerprint && secrets.hasPassphrase(fingerprint)) {
      if (settings.pinAfterFingerprint && !secrets.hasPin(fingerprint))
        // Only the passphrase shows who may choose the PIN, because others could have a fingerprint on this phone
        notice = "New: a PIN after the fingerprint. Enter your passphrase once to choose it. You can turn this off in the settings."
      else {
        val saved =
          secrets.cipherToLoad(fingerprint)?.let { cipher ->
            authenticator.unlock(cipher, "Unlock ${key.name}")?.let {
              secrets.loadPassphrase(fingerprint, it)
            }
          }
        val passphrase = if (saved != null && secrets.hasPin(fingerprint)) openWithPin(key, saved) else saved
        val text = passphrase?.let { String(it).toCharArray() }
        if (text != null && isCorrect(fingerprint, text)) return remember(fingerprint, text)
        if (saved != null && !secrets.hasPassphrase(fingerprint))
          notice = "The PIN was wrong $PIN_TRIES times, so the passphrase is needed now."
      }
    }
    var wasWrong = false
    while (true) {
      val question = Question.Passphrase(key, hasFingerprint, wasWrong, notice, suggestFingerprint = notice != null)
      val (passphrase, useFingerprint) = ask(question, question.answer) ?: return null
      if (!isCorrect(fingerprint, passphrase)) {
        wasWrong = true
        continue
      }
      if (useFingerprint && authenticator != null) saveForFingerprint(fingerprint, passphrase, authenticator)
      return remember(fingerprint, passphrase)
    }
  }

  private suspend fun saveForFingerprint(fingerprint: String, passphrase: CharArray, authenticator: Authenticator) {
    var data = String(passphrase).toByteArray()
    val needsPin = settings.pinAfterFingerprint
    if (needsPin) {
      val pin = Question.NewPin().let { ask(it, it.answer) } ?: return
      data = withContext(Dispatchers.Default) { PinLock.lock(data, pin) }
    }
    authenticator.unlock(secrets.cipherToSave(fingerprint), "Use your fingerprint from now on")?.let {
      secrets.savePassphrase(fingerprint, it, data, needsPin)
    }
  }

  /** Returns null if the user prefers the passphrase, or after too many wrong PINs. */
  private suspend fun openWithPin(key: KeyInfo, data: ByteArray): ByteArray? {
    while (true) {
      val failed = secrets.failedPins(key.fingerprint)
      if (failed >= PIN_TRIES) {
        secrets.forgetPassphrase(key.fingerprint)
        return null
      }
      val question = Question.Pin(key, (PIN_TRIES - failed).takeIf { failed > 0 })
      val pin = ask(question, question.answer) ?: return null
      // Counted before it is checked, so that closing the app in between does not give another try
      secrets.setFailedPins(key.fingerprint, failed + 1)
      val opened = withContext(Dispatchers.Default) { PinLock.open(data, pin) }
      if (opened != null) {
        secrets.setFailedPins(key.fingerprint, 0)
        return opened
      }
    }
  }

  /** The PIN can only be turned off for passphrases that are saved from then on. */
  fun setPinAfterFingerprint(on: Boolean) {
    if (!on) secrets.forgetPassphrases()
    settings.pinAfterFingerprint = on
    message = Message("Your passphrase is needed once before the fingerprint works again.", isError = false)
  }

  private suspend fun isCorrect(fingerprint: String, passphrase: CharArray) =
    withContext(Dispatchers.Default) { store.crypto.isPassphraseCorrect(fingerprint, passphrase) }

  private fun remember(fingerprint: String, passphrase: CharArray): CharArray {
    session[fingerprint] = passphrase.copyOf()
    return passphrase
  }

  private suspend fun decrypt(name: String): EntryContent? {
    val fingerprint = io { store.crypto.keyFor(store.readEncrypted(name)) }
    val passphrase = unlock(fingerprint) ?: return null
    return io { store.read(name, passphrase) }
  }

  // Entries

  fun view(name: String) = run("Decrypting") {
    decrypt(name)?.let { open(Screen.View(name, it)) }
  }

  /** For autofill. Asks the user first if there is a [warning]. */
  fun use(name: String, warning: String? = null, onResult: (EntryContent) -> Unit) = run("Decrypting") {
    if (warning != null && !confirm("Use $name here?", warning, "Use it")) return@run
    decrypt(name)?.let(onResult)
  }

  fun copy(text: String, what: String) {
    Clipboard.copySecret(context, text, settings.clipboardSeconds)
    message =
      Message(
        if (settings.clipboardSeconds > 0) "$what copied. It will be cleared in ${settings.clipboardSeconds} seconds."
        else "$what copied.",
        isError = false,
      )
  }

  fun startNew(category: String = "") {
    draft = Draft(category = category)
    open(Screen.Edit)
  }

  fun startEdit(name: String, content: EntryContent) {
    val entry = Entry(name)
    draft =
      Draft(
        original = name,
        category = entry.category,
        title = entry.title,
        username = content.username.orEmpty(),
        password = content.password,
        extra = if (content.username == null) content.extra else content.extraWithoutUsername,
      )
    open(Screen.Edit)
  }

  /** Saves the draft and shows the entry, or calls [onSaved] instead of showing it. */
  fun saveDraft(onSaved: ((String, EntryContent) -> Unit)? = null) = run("Saving") {
    var draft = draft
    if (draft.title.isBlank()) throw PassException("Enter the website or app.")
    if (draft.category.isBlank() && settings.askForCategory && draft.original == null) {
      val question = Question.Category(io { store.categories() })
      val category = ask(question, question.answer) ?: return@run
      draft = draft.copy(category = category)
    }
    val name = draft.name
    PasswordStore.checkName(name)
    val content = EntryContent.of(draft.password, draft.username, draft.extra)
    val original = draft.original
    val replaces = original == null && io { store.exists(name) }
    if (replaces) {
      val confirmed =
        confirm("Replace $name?", "There already is an entry with this name. Its earlier version stays in the history.", "Replace")
      if (!confirmed) return@run
    }
    if (original != null && original != name) {
      val passphrase =
        if (io { store.moveNeedsReencryption(original, name) })
          unlock(io { store.crypto.keyFor(store.readEncrypted(original)) }) ?: return@run
        else null
      io { store.move(original, name, passphrase) }
      this.draft = draft.copy(original = name) // in case that the next step fails
    }
    val mode =
      when {
        original != null || replaces -> PasswordStore.SaveMode.Edit
        draft.generated -> PasswordStore.SaveMode.Generate
        else -> PasswordStore.SaveMode.Insert
      }
    io { store.save(name, content, mode) }
    this.draft = Draft()
    refresh()
    if (onSaved != null) onSaved(name, content)
    else {
      backToList()
      open(Screen.View(name, content))
    }
    message = Message("Saved and checked.", isError = false)
    if (settings.syncAfterChanges && remoteUrl != null) syncNow()
  }

  fun delete(name: String) = run("Deleting") {
    val yes =
      confirm("Delete $name?", "Earlier versions stay in the history of the store.", "Delete")
    if (!yes) return@run
    io { store.delete(name) }
    refresh()
    backToList()
    message = Message("$name was deleted.", isError = false)
    if (settings.syncAfterChanges && remoteUrl != null) syncNow()
  }

  suspend fun history(name: String): List<StoreGit.Version> = io { store.git.history(name) }

  fun restore(name: String, version: StoreGit.Version) = run("Restoring") {
    val yes =
      confirm(
        "Restore $name?",
        "The version from ${version.time.toString().take(10)} will be used again. The current one stays in the history.",
        "Restore",
      )
    if (!yes) return@run
    io { store.restore(name, version) }
    refresh()
    if (screens.last() != Screen.Health) backToList()
    message = Message("$name was restored.", isError = false)
  }

  fun checkHealth() = run("Checking all entries") {
    damage = null
    damage = io { store.checkHealth() }
    log = io { store.git.log(20) }
  }

  // Server

  private fun auth(url: String): GitAuth {
    val password = secrets.get(SERVER_PASSWORD).orEmpty().toCharArray()
    return when {
      url.startsWith("http") && settings.httpsUser.isBlank() -> GitAuth.None
      url.startsWith("http://") ->
        throw PassException("Use https, otherwise your password would be sent unprotected.")
      url.startsWith("https://") -> GitAuth.Https(settings.httpsUser, password)
      settings.signInWithKey ->
        GitAuth.SshKey(
          secrets.get(SSH_KEY) ?: throw PassException("Create an SSH key first."),
          null,
          this,
        )
      else -> GitAuth.SshPassword(password, this)
    }
  }

  /** Without the permission, Android lets connections to the local network time out. */
  private suspend fun requireNetwork(url: String) {
    if (!withContext(Dispatchers.IO) { LocalNetwork.contains(url) }) return
    if (authenticator?.allowLocalNetwork() != false) return
    // Android stops showing its own prompt once the user has denied it twice
    val openSettings =
      confirm(
        "Allow access to your local network?",
        "This server is in your local network, and Android only lets the app connect to it with your permission. In the settings, choose Permissions, then Nearby devices, then Allow.",
        "Open settings",
      )
    if (openSettings)
      context.startActivity(
        Intent(ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
          .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      )
    throw PassException("Allow access to the local network, then try again.")
  }

  override fun fingerprint(host: String): String? = settings.hostFingerprint(host)

  override fun confirm(host: String, fingerprint: String): Boolean = runBlocking {
    val trusted =
      confirm(
        "Connect to $host?",
        "This is the first connection to this server. Its fingerprint is\n\n$fingerprint\n\nThe app will warn you if it ever changes.",
        "Connect",
      )
    if (trusted) settings.trustHost(host, fingerprint)
    trusted
  }

  private suspend fun syncNow() {
    busy = "Synchronising"
    val url = remoteUrl ?: throw PassException("Set up a server in Settings first.")
    requireNetwork(url)
    val report =
      try {
        io { store.git.sync(auth(url)) }
      } finally {
        refresh()
      }
    val notes = buildList {
      report.keptBoth.forEach { (name, copy) ->
        add("“$name” was changed on both sides. Your version is now “$copy”.")
      }
      if (report.refusedDamaged.isNotEmpty())
        add(
          "The server sent damaged versions of ${report.refusedDamaged.joinToString()}. Your intact ones were kept."
        )
    }
    message =
      Message(
        notes.joinToString("\n").ifEmpty {
          when {
            report.received && report.sent -> "Received and sent changes."
            report.received -> "Received changes."
            report.sent -> "Sent changes."
            else -> "Everything is up to date."
          }
        },
        isError = report.refusedDamaged.isNotEmpty(),
      )
  }

  fun sync() = run("Synchronising") { syncNow() }

  fun saveServer(url: String, password: String?) = run("Saving") {
    if (password != null) secrets.put(SERVER_PASSWORD, password)
    io { store.git.remoteUrl = url }
    refresh()
    message = Message("Server saved.", isError = false)
  }

  val sshPublicKey: String?
    get() = secrets.get(SSH_PUBLIC_KEY)

  fun createSshKey() = run("Creating a key") {
    val replaces = secrets.has(SSH_KEY)
    if (replaces && !confirm("Replace the SSH key?", "The server will not accept the old one any more.", "Replace"))
      return@run
    val pair = withContext(Dispatchers.Default) { SshKeyPair.generate("new-pass") }
    secrets.put(SSH_KEY, pair.privateKey)
    secrets.put(SSH_PUBLIC_KEY, pair.publicKey)
    settings.signInWithKey = true
  }

  fun forgetServers() {
    settings.forgetHosts()
    message = Message("The app will ask again before connecting to a server.", isError = false)
  }

  private fun author() = Author(settings.authorName, settings.authorEmail)

  fun saveAuthor() = run("Saving") {
    if (store.isInitialised) io { store.git.setAuthor(author()) }
    message = Message("Name saved.", isError = false)
  }

  // Setup and keys

  fun createStore(userId: String, passphrase: String, repeated: String) = run("Creating your key") {
    if (passphrase != repeated) throw PassException("The passphrases are different.")
    if (passphrase.length < 8) throw PassException("Use at least 8 characters, or better several words.")
    io {
      val key = keyring.generate(userId, passphrase.toCharArray())
      store.create(listOf(key.fingerprint), author())
    }
    refresh()
    switchTo(Screen.Keys)
    message =
      Message(
        "Your store is ready. Export your secret key now and keep the file in a safe place. Without it, nobody can open your passwords when this phone is lost.",
        isError = false,
      )
  }

  fun connectStore(url: String, password: String) = run("Downloading your store") {
    requireNetwork(url)
    secrets.put(SERVER_PASSWORD, password)
    io { StoreGit.clone(url, store.root, auth(url.trim()), author()) }
    refresh()
    val damaged = damage.orEmpty().size
    val needsKey = keys.none { it.isSecret }
    if (needsKey) switchTo(Screen.Keys)
    message =
      Message(
        listOfNotNull(
            "Connected.",
            "To open your passwords, tap Import and choose the file with your private GPG key.".takeIf { needsKey },
            "$damaged of your entries are damaged, see Health.".takeIf { damaged > 0 },
          )
          .joinToString(" "),
        isError = damaged > 0,
      )
  }

  fun importKey(data: ByteArray) = run("Importing") {
    var key = data
    if (keyring.isBackup(data)) {
      var wasWrong = false
      while (true) {
        val code = Question.BackupCode(wasWrong).let { ask(it, it.answer) } ?: return@run
        val opened = io { keyring.openBackup(data, code) }
        if (opened != null) {
          key = opened
          break
        }
        wasWrong = true
      }
    }
    val imported = io { keyring.import(key) }
    refresh()
    val problem =
      when {
        keys.none { it.isSecret } ->
          " This is only a public key, which cannot open passwords. Import the file with your private key too."
        imported.any { it.isSecret && !it.canEncrypt } ->
          " It opens your passwords, but it has expired or cannot encrypt, so nothing can be saved with it."
        else -> ""
      }
    message = Message("Imported ${imported.joinToString { it.name }}.$problem", isError = problem.isNotEmpty())
  }

  fun createKey(userId: String, passphrase: String, repeated: String) = run("Creating a key") {
    if (passphrase != repeated) throw PassException("The passphrases are different.")
    if (passphrase.length < 8) throw PassException("Use at least 8 characters, or better several words.")
    io { keyring.generate(userId, passphrase.toCharArray()) }
    refresh()
    message = Message("Key created.", isError = false)
  }

  fun deleteKey(key: KeyInfo) = run("Deleting") {
    val text =
      if (key.isSecret)
        "Entries that only this key can open will be lost if you have no copy of it. This cannot be undone."
      else "Entries can no longer be encrypted for it."
    if (!confirm("Delete the key ${key.name}?", text, "Delete")) return@run
    io { keyring.delete(key.fingerprint) }
    secrets.forgetPassphrase(key.fingerprint)
    session.remove(key.fingerprint)
    refresh()
  }

  fun forgetFingerprint(key: KeyInfo) {
    secrets.forgetPassphrase(key.fingerprint)
    message = Message("The passphrase is needed again for ${key.name}.", isError = false)
  }

  fun exportKey(key: KeyInfo, secret: Boolean): ByteArray =
    (if (secret) keyring.exportSecret(key.fingerprint) else keyring.exportPublic(key.fingerprint)).toByteArray()

  fun report(text: String, isError: Boolean = false) {
    message = Message(text, isError)
  }

  private companion object {
    const val SERVER_PASSWORD = "server-password"
    const val PIN_TRIES = 5
    const val SSH_KEY = "ssh-key"
    const val SSH_PUBLIC_KEY = "ssh-public-key"
  }
}
