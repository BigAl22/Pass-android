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
import android.os.Parcelable
import android.service.autofill.Dataset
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.newandroidpass.R
import dev.newandroidpass.SecureActivity
import dev.newandroidpass.core.Entry
import dev.newandroidpass.core.EntryContent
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
import dev.newandroidpass.ui.hiddenFromScreenReaders
import java.security.MessageDigest

/** Lets the user choose the password for another app. */
class AutofillActivity : SecureActivity() {

  @Composable
  override fun Content() {
    val target = remember { AutofillTarget.of(this, intent.getStringExtra(APP).orEmpty(), intent.getStringExtra(WEBSITE)) }
    var search by remember { mutableStateOf("") }
    val suggestions = remember(model.entries) { target.suggestions(model.entries, model.settings::linkedEntry) }
    Column(
      Modifier.fillMaxSize()
        .background(LocalPalette.current.background)
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .hiddenFromScreenReaders(model.question != null)
    ) {
      TitleBar("Choose a password") { IconButton(Icons.Close, "Cancel") { finish() } }
      Status(model)
      Label(
        "For ${target.description}",
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        LocalPalette.current.dimText,
      )
      TextBox(search, { search = it }, Modifier.padding(horizontal = 16.dp), placeholder = "Search")
      if (search.isEmpty() && suggestions.isNotEmpty()) {
        Header("Suggested", Modifier.padding(horizontal = 16.dp))
        for (entry in suggestions)
          Item(entry.title, subtitle = entry.category.ifEmpty { null }) { choose(target, entry.name) }
      }
      EntryList(
        model.entries.filter { it.name.contains(search.trim(), ignoreCase = true) },
        emptySet(),
        Modifier.weight(1f),
        "Nothing found.",
      ) {
        choose(target, it)
      }
    }
    Questions(model)
  }

  private fun choose(target: AutofillTarget, name: String) =
    model.use(name) { content ->
      target.key?.let { model.settings.linkEntry(it, name) }
      fill(name, content)
    }

  private fun fill(name: String, content: EntryContent) {
    val view = RemoteViews(packageName, R.layout.autofill_item)
    view.setTextViewText(R.id.text, name)
    val dataset = Dataset.Builder(view)
    id(USERNAME)?.let { dataset.setValue(it, AutofillValue.forText(content.username.orEmpty())) }
    id(PASSWORD)?.let { dataset.setValue(it, AutofillValue.forText(content.password)) }
    val result = Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, dataset.build() as Parcelable)
    setResult(Activity.RESULT_OK, result)
    finish()
  }

  @Suppress("DEPRECATION") private fun id(name: String): AutofillId? = intent.getParcelableExtra(name)

  companion object {
    const val APP = "app"
    const val WEBSITE = "website"
    const val USERNAME = "username"
    const val PASSWORD = "password"
  }
}

/** Where a password is going to be filled in. */
class AutofillTarget(
  private val website: String?,
  val description: String,
  /** Identifies an app together with its certificate, null for websites and unknown apps. */
  val key: String?,
) {

  /** Entries that are named after the website, or that were used in this app before. */
  fun suggestions(entries: List<Entry>, linked: (String) -> String?): List<Entry> {
    val previous = key?.let(linked)
    return entries.filter { it.name == previous || (website != null && matches(it, website)) }
  }

  companion object {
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

    fun of(context: Context, app: String, website: String?): AutofillTarget {
      val packages = context.packageManager
      val label =
        runCatching { packages.getApplicationLabel(packages.getApplicationInfo(app, 0)).toString() }
          .getOrNull() ?: app
      if (app in browsers && website != null) return AutofillTarget(website, "$website in $label", null)
      return AutofillTarget(null, "the app $label ($app)", certificate(packages, app)?.let { "$app:$it" })
    }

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
