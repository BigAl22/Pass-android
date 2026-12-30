/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.autofill

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.assist.AssistStructure
import android.content.Intent
import android.graphics.BlendMode
import android.graphics.drawable.Icon
import android.os.Build
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.InlinePresentation
import android.service.autofill.SaveCallback
import android.service.autofill.SaveInfo
import android.service.autofill.SaveRequest
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId
import android.widget.RemoteViews
import android.widget.inline.InlinePresentationSpec
import androidx.annotation.RequiresApi
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.v1.InlineSuggestionUi
import dev.newandroidpass.MainActivity
import dev.newandroidpass.PassApp
import dev.newandroidpass.R
import dev.newandroidpass.core.Entry
import java.util.concurrent.atomic.AtomicInteger
import java.util.regex.Pattern
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Offers to fill in passwords in other apps, in the keyboard or below the field.
 *
 * The service only finds the fields and names entries that fit. A password is only decrypted after the
 * user has chosen it, in [AutofillActivity], so an app cannot get one by claiming to be something else.
 */
class PassAutofillService : AutofillService() {

  private val scope = MainScope()
  private val model
    get() = (application as PassApp).model

  override fun onDestroy() {
    super.onDestroy()
    scope.cancel()
  }

  override fun onFillRequest(
    request: FillRequest,
    cancellationSignal: CancellationSignal,
    callback: FillCallback,
  ) {
    val structure = request.fillContexts.last().structure
    val app = structure.activityComponent.packageName
    val fields = LoginFields(structure)
    if (app == packageName || fields.all.isEmpty()) return callback.onSuccess(null)
    val job =
      scope.launch {
        val response =
          try {
            // Android may have started the app just for this, before it has loaded the list
            val entries = withContext(Dispatchers.IO) { if (model.store.isInitialised) model.store.entries() else null }
            entries?.let { respond(request, app, fields, it) }
          } catch (e: CancellationException) {
            throw e
          } catch (_: Exception) {
            null
          }
        callback.onSuccess(response)
      }
    cancellationSignal.setOnCancelListener { job.cancel() }
  }

  private class Suggestion(val title: String, val subtitle: String, val extra: Pair<String, String>?)

  private fun respond(request: FillRequest, app: String, fields: LoginFields, entries: List<Entry>): FillResponse {
    val target = AutofillTarget.of(this, app, fields.website, fields.scheme)
    val fitting = target.suggestions(entries, model.settings::linkedEntry)
    val inline = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) request.inlineSuggestionsRequest else null
    val places =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && inline != null) inline.maxSuggestionCount else 5

    val general = buildList {
      // Many forms for a new account do not say that they are one
      if (fields.isSignUp || (fields.passwords.isNotEmpty() && fitting.isEmpty()))
        add(Suggestion(getString(R.string.autofill_create), "", AutofillActivity.TASK to AutofillActivity.CREATE))
      add(Suggestion(getString(R.string.autofill_choose), "", null))
    }
    val suggestions =
      fitting.take((places - general.size).coerceIn(0, 3)).map {
        Suggestion(it.title, it.category, AutofillActivity.ENTRY to it.name)
      } + general

    val offer = requestCode.incrementAndGet()
    val response = FillResponse.Builder()
    suggestions.forEachIndexed { index, suggestion ->
      val view = RemoteViews(packageName, R.layout.autofill_item)
      view.setTextViewText(R.id.text, suggestion.title)
      val dataset = Dataset.Builder(view)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && inline != null && index < places)
        inline.inlinePresentationSpecs.let { it.getOrNull(index) ?: it.lastOrNull() }?.let { spec ->
          inlinePresentation(spec, suggestion)?.let(dataset::setInlinePresentation)
        }
      fields.all.forEach {
        // Otherwise Android hides the suggestion as soon as something is typed
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) dataset.setValue(it, null, anyText, view)
        else dataset.setValue(it, null)
      }
      val intent =
        intent(app, fields.website, fields.scheme)
          .putExtra(AutofillActivity.OFFER, offer)
          .putExtra(AutofillActivity.USERNAME, fields.username)
          .putExtra(AutofillActivity.USERNAME_TEXT, fields.usernameText)
          .putParcelableArrayListExtra(AutofillActivity.PASSWORDS, ArrayList(fields.passwords))
      suggestion.extra?.let { (name, value) -> intent.putExtra(name, value) }
      dataset.setAuthentication(sender(intent))
      response.addDataset(dataset.build())
    }
    // Offers to save what the user types instead
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && fields.passwords.isNotEmpty()) {
      val types = SaveInfo.SAVE_DATA_TYPE_PASSWORD or SaveInfo.SAVE_DATA_TYPE_USERNAME
      val info = SaveInfo.Builder(types, arrayOf(fields.passwords.first()))
      fields.username?.let { info.setOptionalIds(arrayOf(it)) }
      response.setSaveInfo(info.build())
    }
    return response.build().also { AutofillActivity.offers[offer] = it }
  }

  private fun intent(app: String, website: String?, scheme: String?) =
    Intent(this, AutofillActivity::class.java)
      .putExtra(AutofillActivity.APP, app)
      .putExtra(AutofillActivity.WEBSITE, website)
      .putExtra(AutofillActivity.SCHEME, scheme)

  /** Each one needs its own number, otherwise Android would treat them as the same. */
  private fun sender(intent: Intent) =
    PendingIntent.getActivity(
        this,
        requestCode.incrementAndGet(),
        intent,
        // Has to be mutable, because Android adds its own data to the intent
        PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_MUTABLE,
      )
      .intentSender

  @RequiresApi(Build.VERSION_CODES.R)
  @SuppressLint("RestrictedApi") // The library has no other way to get the slice
  private fun inlinePresentation(spec: InlinePresentationSpec, suggestion: Suggestion): InlinePresentation? {
    if (UiVersions.INLINE_UI_VERSION_1 !in UiVersions.getVersions(spec.style)) return null
    // Opened by a long press
    val about =
      PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
    val content =
      InlineSuggestionUi.newContentBuilder(about)
        .setTitle(suggestion.title)
        .setContentDescription(suggestion.title)
        .setStartIcon(Icon.createWithResource(this, R.drawable.ic_suggestion).setTintBlendMode(BlendMode.DST))
    if (suggestion.subtitle.isNotEmpty()) content.setSubtitle(suggestion.subtitle)
    return InlinePresentation(content.build().slice, spec, false)
  }

  override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
    // The user name may have been on an earlier page than the password
    val pages = request.fillContexts.map { LoginFields(it.structure) }
    val password = pages.lastOrNull { it.passwordText.isNotEmpty() }?.passwordText
    if (password == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return callback.onSuccess()
    val username = pages.lastOrNull { it.usernameText.isNotEmpty() }?.usernameText.orEmpty()
    AutofillActivity.typedLogin = AutofillActivity.TypedLogin(username, password)
    val app = request.fillContexts.last().structure.activityComponent.packageName
    val page = pages.lastOrNull { it.website != null }
    callback.onSuccess(sender(intent(app, page?.website, page?.scheme).putExtra(AutofillActivity.TASK, AutofillActivity.SAVE)))
  }

  private companion object {
    val anyText: Pattern = Pattern.compile(".*", Pattern.DOTALL)

    // Suggestions made before a restart of the app may still be visible
    val requestCode = AtomicInteger((System.currentTimeMillis() and 0x3fffffff).toInt())
  }
}

/** Finds the fields of a login form. */
private class LoginFields(structure: AssistStructure) {
  private class Field(val id: AutofillId, val text: String)

  private val current = mutableListOf<Field>()
  private val new = mutableListOf<Field>()
  private var name: Field? = null
  private var nameIsCertain = false
  private var lastText: Field? = null

  var website: String? = null
    private set

  /** `http` or `https`, if the browser tells. */
  var scheme: String? = null
    private set

  init {
    for (i in 0 until structure.windowNodeCount) visit(structure.getWindowNodeAt(i).rootViewNode)
  }

  private val target = passwordsToFill(current, new)
  val isSignUp = target.isSignUp
  val passwords = target.fields.map { it.id }
  val passwordText = target.fields.firstOrNull { it.text.isNotEmpty() }?.text.orEmpty()
  val username = name?.id
  val usernameText = name?.text.orEmpty()
  val all = listOfNotNull(username) + passwords

  private fun visit(node: AssistStructure.ViewNode) {
    node.webDomain?.takeIf { it.isNotEmpty() && website == null }?.let {
      website = it
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) scheme = node.webScheme
    }
    val id = node.autofillId
    if (id != null && node.autofillType == View.AUTOFILL_TYPE_TEXT && node.visibility == View.VISIBLE) {
      val html = node.htmlInfo?.attributes.orEmpty().associate { it.first.lowercase() to it.second }
      val input =
        InputField(
          hints = node.autofillHints.orEmpty().toList(),
          inputType = node.inputType,
          html = html.filterKeys { it != "value" },
          name = node.idEntry.orEmpty(),
        )
      val field = Field(id, node.autofillValue?.takeIf { it.isText }?.textValue?.toString().orEmpty())
      when (val kind = input.kind()) {
        InputField.Kind.Password, InputField.Kind.NewPassword -> {
          if (kind == InputField.Kind.Password) current += field else new += field
          if (name == null) name = lastText
        }
        InputField.Kind.Username ->
          if (!nameIsCertain) {
            name = field
            nameIsCertain = true
          }
        InputField.Kind.Other -> lastText = field
        InputField.Kind.Ignored -> {}
      }
    }
    for (i in 0 until node.childCount) visit(node.getChildAt(i))
  }
}

class PasswordsToFill<T>(val fields: List<T>, val isSignUp: Boolean)

/**
 * Which password fields belong together, so that an old password never ends up in a field for a new one
 * next to it. Forms often do not tell them apart, but only ask twice for a new password.
 */
fun <T> passwordsToFill(current: List<T>, new: List<T>): PasswordsToFill<T> =
  when {
    new.isEmpty() && current.size == 2 -> PasswordsToFill(current, true)
    current.isNotEmpty() -> PasswordsToFill(current.take(1), false)
    else -> PasswordsToFill(new, new.isNotEmpty())
  }

/** The properties of a text field that tell what it is for. */
data class InputField(
  val hints: List<String> = emptyList(),
  val inputType: Int = 0,
  val html: Map<String, String?> = emptyMap(),
  val name: String = "",
) {
  enum class Kind { Username, Password, NewPassword, Other, Ignored }

  fun kind(): Kind {
    val autocomplete = html["autocomplete"].orEmpty().lowercase()
    val type = html["type"].orEmpty().lowercase()
    val names = (hints + name + html["name"].orEmpty() + html["id"].orEmpty()).map { it.lowercase() }
    val variation = inputType and (InputType.TYPE_MASK_CLASS or InputType.TYPE_MASK_VARIATION)
    val text = InputType.TYPE_CLASS_TEXT
    return when {
      autocomplete == "one-time-code" -> Kind.Ignored
      autocomplete == "new-password" -> Kind.NewPassword
      names.any { "otp" in it || "captcha" in it } -> Kind.Ignored
      type !in setOf("checkbox", "hidden", "submit") && names.any(::isNewPassword) -> Kind.NewPassword
      type == "password" || autocomplete == "current-password" -> Kind.Password
      names.any { "password" in it } && type !in setOf("checkbox", "hidden") -> Kind.Password
      variation == text or InputType.TYPE_TEXT_VARIATION_PASSWORD -> Kind.Password
      variation == text or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD -> Kind.Password
      type in setOf("search", "hidden", "checkbox", "submit") -> Kind.Ignored
      type == "email" || autocomplete in setOf("username", "email") -> Kind.Username
      names.any { "search" in it } -> Kind.Ignored
      names.any { "user" in it || "email" in it || "login" in it } -> Kind.Username
      else -> Kind.Other
    }
  }
}

private fun isNewPassword(name: String): Boolean {
  val plain = name.filter { it.isLetter() }
  return "password" in plain && listOf("new", "confirm", "repeat", "retype", "again").any { it in plain }
}
