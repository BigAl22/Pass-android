/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import dev.newandroidpass.ui.CustomTheme
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Settings that are not secret. Screens update by themselves when one of them changes. */
class Settings(context: Context) {
  private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

  var theme by text("System")
  var accent by number(0)
  private var savedThemes by text("[]")
  private var parsedThemes: Pair<String, List<CustomTheme>>? = null

  /** Made by the user. */
  var customThemes: List<CustomTheme>
    get() {
      val text = savedThemes
      return (parsedThemes?.takeIf { it.first == text } ?: (text to CustomTheme.read(text)).also { parsedThemes = it }).second
    }
    set(value) {
      savedThemes = CustomTheme.write(value)
    }

  var clipboardSeconds by number(45) // as in pass
  var lockSeconds by number(60)
  var allowScreenshots by flag(false)
  var pinAfterFingerprint by flag(true)
  var askForCategory by flag(true)
  var syncAfterChanges by flag(false)

  var authorName by text("")
  var authorEmail by text("")
  var signInWithKey by flag(false)
  var httpsUser by text("")

  var generatorLength by number(25) // as in pass
  var generatorSets by text("Lowercase,Uppercase,Digits,Symbols")
  var generatorAvoidAmbiguous by flag(false)
  var generatorUsesWords by flag(false)
  var generatorWords by number(6)
  var generatorSeparator by text("-")
  var generatorCapitalise by flag(false)
  var generatorDigit by flag(false)

  // Servers and apps are dynamic, so they have their own files
  private val hosts = context.getSharedPreferences("known_hosts", Context.MODE_PRIVATE)
  private val links = context.getSharedPreferences("autofill_links", Context.MODE_PRIVATE)

  fun hostFingerprint(host: String): String? = hosts.getString(host, null)

  fun trustHost(host: String, fingerprint: String) = hosts.edit { putString(host, fingerprint) }

  fun forgetHosts() = hosts.edit { clear() }

  /** The entry last used for an app, [app] includes the fingerprint of its certificate. */
  fun linkedEntry(app: String): String? = links.getString(app, null)

  fun linkEntry(app: String, entry: String) = links.edit { putString(app, entry) }

  private fun text(default: String) =
    Setting(default, { k, d -> getString(k, d)!! }, { k, v -> putString(k, v) })

  private fun number(default: Int) =
    Setting(default, { k, d -> getInt(k, d) }, { k, v -> putInt(k, v) })

  private fun flag(default: Boolean) =
    Setting(default, { k, d -> getBoolean(k, d) }, { k, v -> putBoolean(k, v) })

  private inner class Setting<T : Any>(
    private val default: T,
    private val read: SharedPreferences.(String, T) -> T,
    private val write: SharedPreferences.Editor.(String, T) -> Unit,
  ) : ReadWriteProperty<Settings, T> {
    private var state by mutableStateOf<T?>(null)

    override fun getValue(thisRef: Settings, property: KProperty<*>): T =
      state ?: prefs.read(property.name, default)

    override fun setValue(thisRef: Settings, property: KProperty<*>, value: T) {
      state = value
      prefs.edit { write(property.name, value) }
    }
  }
}
