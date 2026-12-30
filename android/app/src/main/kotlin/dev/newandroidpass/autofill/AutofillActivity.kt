/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.autofill

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.service.autofill.Dataset
import android.service.autofill.FillResponse
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.newandroidpass.Draft
import dev.newandroidpass.R
import dev.newandroidpass.Screen
import dev.newandroidpass.SecureActivity
import dev.newandroidpass.core.Entry
import dev.newandroidpass.core.EntryContent
import dev.newandroidpass.ui.Command
import dev.newandroidpass.ui.CommandBar
import dev.newandroidpass.ui.EditScreen
import dev.newandroidpass.ui.EntryList
import dev.newandroidpass.ui.Header
import dev.newandroidpass.ui.IconButton
import dev.newandroidpass.ui.Icons
import dev.newandroidpass.ui.Item
import dev.newandroidpass.ui.Label
import dev.newandroidpass.ui.LocalPalette
import dev.newandroidpass.ui.Questions
import dev.newandroidpass.ui.Status
import dev.newandroidpass.ui.TextBox
import dev.newandroidpass.ui.TitleBar
import dev.newandroidpass.ui.generate
import dev.newandroidpass.ui.hiddenFromScreenReaders
import java.security.MessageDigest

/** Lets the user choose or create the password for another app. */
class AutofillActivity : SecureActivity() {

  private val target by lazy {
    AutofillTarget.of(this, intent.getStringExtra(APP).orEmpty(), intent.getStringExtra(WEBSITE), intent.getStringExtra(SCHEME))
  }
  private var isCreating by mutableStateOf(false)
  private var draftOfMainWindow: Draft? = null

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    // Android shows the suggestions again if the user leaves without choosing a password
    offers[intent.getIntExtra(OFFER, 0)]?.let {
      setResult(Activity.RESULT_OK, Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, it as Parcelable))
    }
    val typed = typedLogin.also { typedLogin = null }
    when (intent.getStringExtra(TASK)) {
      CREATE -> create(intent.getStringExtra(USERNAME_TEXT).orEmpty())
      SAVE -> if (typed != null) create(typed.username, typed.password) else finish()
    }
  }

  override fun onDestroy() {
    super.onDestroy()
    // Unless the main window has been locked in the meantime
    draftOfMainWindow?.let { model.draft = if (Screen.Edit in model.screens) it else Draft() }
  }

  /** Shows the form for a new entry, with a new password unless there already is one. */
  private fun create(username: String, password: String? = null) {
    if (draftOfMainWindow == null) draftOfMainWindow = model.draft
    model.message = null
    model.draft =
      Draft(
        title = target.title,
        username = username,
        password = password ?: runCatching { model.settings.generate() }.getOrDefault(""),
        generated = password == null,
      )
    isCreating = true
  }

  private fun save() =
    model.saveDraft { name, content ->
      target.key?.let { model.settings.linkEntry(it, name) }
      if (intent.getStringExtra(TASK) == SAVE) finish() else fill(name, content)
    }

  @Composable
  override fun Content() {
    var search by remember { mutableStateOf("") }
    val suggestions = remember(model.entries) { target.suggestions(model.entries, model.settings::linkedEntry) }
    var started by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
      val entry = intent.getStringExtra(ENTRY)
      if (entry != null && !started) choose(entry)
      started = true
    }
    Column(
      Modifier.fillMaxSize()
        .background(LocalPalette.current.background)
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .hiddenFromScreenReaders(model.question != null)
    ) {
      TitleBar(if (isCreating) "New password" else "Choose a password") {
        IconButton(Icons.Close, "Close") { finish() }
      }
      Status(model)
      Label(
        "For ${target.description}",
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        LocalPalette.current.dimText,
      )
      if (target.isUnencrypted)
        Label(
          AutofillTarget.UNENCRYPTED,
          Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
          LocalPalette.current.error,
          14,
        )
      if (isCreating)
        EditScreen(model, Modifier.weight(1f), onOptions = null, onCancel = ::finish, onSave = ::save)
      else {
        TextBox(search, { search = it }, Modifier.padding(horizontal = 16.dp), placeholder = "Search")
        if (search.isEmpty() && suggestions.isNotEmpty()) {
          Header("Suggested", Modifier.padding(horizontal = 16.dp))
          for (entry in suggestions)
            Item(entry.title, subtitle = entry.category.ifEmpty { null }) { choose(entry.name) }
        }
        EntryList(
          model.entries.filter { it.name.contains(search.trim(), ignoreCase = true) },
          emptySet(),
          Modifier.weight(1f),
          "Nothing found.",
        ) {
          choose(it)
        }
        CommandBar(
          listOf(Command(Icons.Add, "New") { create(intent.getStringExtra(USERNAME_TEXT).orEmpty()) })
        )
      }
    }
    Questions(model)
  }

  private fun choose(name: String) =
    model.use(name, target.warning(name, model.settings::linkedEntry)) { content ->
      target.key?.let { model.settings.linkEntry(it, name) }
      fill(name, content)
    }

  @Suppress("DEPRECATION")
  private fun fill(name: String, content: EntryContent) {
    val view = RemoteViews(packageName, R.layout.autofill_item)
    view.setTextViewText(R.id.text, name)
    val dataset = Dataset.Builder(view)
    val username: AutofillId? = intent.getParcelableExtra(USERNAME)
    val passwords: List<AutofillId> = intent.getParcelableArrayListExtra<AutofillId>(PASSWORDS).orEmpty()
    username?.let { dataset.setValue(it, AutofillValue.forText(content.username.orEmpty())) }
    passwords.forEach { dataset.setValue(it, AutofillValue.forText(content.password)) }
    val result = Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, dataset.build() as Parcelable)
    setResult(Activity.RESULT_OK, result)
    finish()
  }

  class TypedLogin(val username: String, val password: String)

  companion object {
    const val APP = "app"
    const val WEBSITE = "website"
    const val SCHEME = "scheme"
    const val USERNAME = "username"
    const val USERNAME_TEXT = "username-text"
    const val PASSWORDS = "passwords"

    /** An entry that the user has already chosen. */
    const val ENTRY = "entry"
    const val TASK = "task"
    const val CREATE = "create"
    const val SAVE = "save"

    /** What the user typed in another app. Not part of the intent, which other processes can see. */
    var typedLogin: TypedLogin? = null

    const val OFFER = "offer"

    /** The latest suggestions by their number. */
    val offers =
      object : LinkedHashMap<Int, FillResponse>() {
        override fun removeEldestEntry(eldest: Map.Entry<Int, FillResponse>) = size > 8
      }
  }
}

/** Where a password is going to be filled in. */
class AutofillTarget(
  private val website: String?,
  val description: String,
  /** Identifies an app together with its certificate, or a website. Null if it is not known for certain. */
  val key: String?,
  /** Name for a new entry. */
  val title: String = "",
  private val app: AppIdentity? = null,
  scheme: String? = null,
) {

  class AppIdentity(val id: String, val label: String, val isFromStore: Boolean)

  /** The entry used in this app before, then those that are named after the website or the app. */
  fun suggestions(entries: List<Entry>, linked: (String) -> String?): List<Entry> {
    val previous = key?.let(linked)
    return entries
      .filter {
        it.name == previous ||
          (website != null && matches(it, website)) ||
          (app != null && matchesApp(it, app.id, app.label))
      }
      .sortedByDescending { it.name == previous }
  }

  /** Whether others in the network could read what is sent. Not every browser tells. */
  val isUnencrypted = website != null && scheme.equals("http", ignoreCase = true)

  /**
   * What the user has to know before [entry] is filled in, or null if there is nothing.
   *
   * Any app can call itself PayPal, so a fitting name is no proof. Later, the app is recognised by its
   * certificate. The address of a website is certain, but it may not be the one the user thinks.
   */
  fun warning(entry: String, linked: (String) -> String?): String? {
    val isKnown = key != null && linked(key) == entry
    val warnings = buildList {
      if (isUnencrypted) add(UNENCRYPTED)
      if (website != null && !isKnown && !matches(Entry(entry), website))
        add(
          "The website is $website, which does not match the name of this entry. Fake websites often have similar addresses.\n\n" +
            "Only fill in your password if you are 100% sure that this is the right website. You will only be asked once."
        )
      if (app != null && !isKnown) {
        val source =
          if (app.isFromStore) "It was installed from Google Play."
          else "It was not installed from Google Play, so make sure that it is genuine."
        add(
          "The app calls itself ${app.label}, its ID is ${app.id}. $source\n\n" +
            "Only fill in your password if you are 100% sure that you can trust this app. You will only be asked once."
        )
      }
    }
    return warnings.joinToString("\n\n").ifEmpty { null }
  }

  companion object {
    const val UNENCRYPTED =
      "This page is not encrypted (http instead of https). Others in the same network could read your password."

    // Only browsers can be trusted to tell which website they show
    private val browsers =
      setOf(
        "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.google.android.apps.chrome",
        "org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.fenix", "org.mozilla.focus",
        "com.microsoft.emmx", "com.brave.browser", "com.opera.browser", "com.sec.android.app.sbrowser",
        "com.duckduckgo.mobile.android", "com.vivaldi.browser", "org.cromite.cromite",
        "org.torproject.torbrowser", "app.vanadium.browser",
      )

    /** The entry `example.org` fits `example.org` and `login.example.org`, but not `notexample.org`. */
    fun matches(entry: Entry, website: String): Boolean {
      val host = website.lowercase().removePrefix("www.")
      val names = entry.name.lowercase().split('/').map { it.removePrefix("www.") }
      return names.any { '.' in it && (host == it || host.endsWith(".$it")) }
    }

    /**
     * The entries `paypal.com` and `PayPal` fit the app `com.paypal.android.p2pmobile`, and `tiktok.com`
     * fits an app with the name TikTok.
     */
    fun matchesApp(entry: Entry, app: String, label: String): Boolean {
      fun plain(text: String) = text.lowercase().filter { it.isLetterOrDigit() }
      val id = app.lowercase()
      val names = entry.name.lowercase().split('/').map { it.removePrefix("www.") }
      val domains = names.filter { '.' in it && '@' !in it }
      if (domains.any { domain ->
          val reversed = domain.split('.').reversed().joinToString(".")
          id == domain || id == reversed || id.startsWith("$reversed.")
        }) return true
      val candidates = domains.map { it.split('.').let { parts -> parts[parts.size - 2] } } + entry.title.takeIf { '.' !in it }.orEmpty()
      val company = id.split('.').getOrNull(1).orEmpty()
      return candidates.map(::plain).any { it.length >= 3 && (it == plain(label) || it == plain(company)) }
    }

    fun of(context: Context, app: String, website: String?, scheme: String?): AutofillTarget {
      val packages = context.packageManager
      val label =
        runCatching { packages.getApplicationLabel(packages.getApplicationInfo(app, 0)).toString() }
          .getOrNull() ?: app
      if (app in browsers)
        return if (website != null) AutofillTarget(
            website,
            "$website in $label",
            "web:${website.lowercase()}",
            website.removePrefix("www."),
            scheme = scheme,
          )
        else AutofillTarget(null, "an unknown website in $label", null)
      return AutofillTarget(null, "the app $label ($app)", certificate(packages, app)?.let { "$app:$it" }, label.replace('/', ' '), AppIdentity(app, label, isFromStore(packages, app)))
    }

    private fun isFromStore(packages: PackageManager, app: String): Boolean =
      runCatching {
          val installer =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) packages.getInstallSourceInfo(app).installingPackageName
            else @Suppress("DEPRECATION") packages.getInstallerPackageName(app)
          installer == "com.android.vending"
        }
        .getOrDefault(false)

    private fun certificate(packages: PackageManager, app: String): String? = runCatching {
        val signature =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
            packages
              .getPackageInfo(app, PackageManager.GET_SIGNING_CERTIFICATES)
              .signingInfo!!
              .apkContentsSigners
              .first()
          else @Suppress("DEPRECATION") packages.getPackageInfo(app, PackageManager.GET_SIGNATURES).signatures!!.first()
        MessageDigest.getInstance("SHA-256").digest(signature.toByteArray()).joinToString("") { "%02x".format(it) }
      }
      .getOrNull()
  }
}
