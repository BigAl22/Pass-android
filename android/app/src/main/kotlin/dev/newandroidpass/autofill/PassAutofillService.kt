/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.autofill

import android.app.PendingIntent
import android.app.assist.AssistStructure
import android.content.Intent
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId
import android.widget.RemoteViews
import dev.newandroidpass.R

/**
 * Offers to fill in passwords in other apps.
 *
 * The service only finds the fields. Which password is used is always chosen by the user in
 * [AutofillActivity], so an app cannot get one by claiming to be something else.
 */
class PassAutofillService : AutofillService() {

  override fun onFillRequest(
    request: FillRequest,
    cancellationSignal: CancellationSignal,
    callback: FillCallback,
  ) {
    val structure = request.fillContexts.last().structure
    val app = structure.activityComponent.packageName
    val fields = LoginFields().apply { read(structure) }
    if (app == packageName || (fields.password == null && fields.username == null))
      return callback.onSuccess(null)
    val intent =
      Intent(this, AutofillActivity::class.java)
        .putExtra(AutofillActivity.APP, app)
        .putExtra(AutofillActivity.WEBSITE, fields.website)
        .putExtra(AutofillActivity.USERNAME, fields.username)
        .putExtra(AutofillActivity.PASSWORD, fields.password)
    // Has to be mutable, because Android adds its own data to the intent
    val flags = PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_MUTABLE
    val sender = PendingIntent.getActivity(this, 0, intent, flags).intentSender
    val dataset = Dataset.Builder(RemoteViews(packageName, R.layout.autofill_item))
    listOfNotNull(fields.username, fields.password).forEach { dataset.setValue(it, null) }
    dataset.setAuthentication(sender)
    callback.onSuccess(FillResponse.Builder().addDataset(dataset.build()).build())
  }

  override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) = callback.onSuccess()
}

/** Finds the fields of a login form. */
private class LoginFields {
  var username: AutofillId? = null
  var password: AutofillId? = null
  var website: String? = null

  private var lastText: AutofillId? = null
  private var usernameIsCertain = false

  fun read(structure: AssistStructure) {
    for (i in 0 until structure.windowNodeCount) visit(structure.getWindowNodeAt(i).rootViewNode)
  }

  private fun visit(node: AssistStructure.ViewNode) {
    node.webDomain?.takeIf { it.isNotEmpty() && website == null }?.let { website = it }
    if (node.autofillType == View.AUTOFILL_TYPE_TEXT && node.visibility == View.VISIBLE) {
      val html = node.htmlInfo?.attributes.orEmpty().associate { it.first.lowercase() to it.second }
      val input =
        InputField(
          hints = node.autofillHints.orEmpty().toList(),
          inputType = node.inputType,
          html = html.filterKeys { it != "value" },
          name = node.idEntry.orEmpty(),
        )
      when (input.kind()) {
        InputField.Kind.Password ->
          if (password == null) {
            password = node.autofillId
            if (username == null) username = lastText
          }
        InputField.Kind.Username ->
          if (!usernameIsCertain) {
            username = node.autofillId
            usernameIsCertain = true
          }
        InputField.Kind.Other -> lastText = node.autofillId
        InputField.Kind.Ignored -> {}
      }
    }
    for (i in 0 until node.childCount) visit(node.getChildAt(i))
  }
}

/** The properties of a text field that tell what it is for. */
data class InputField(
  val hints: List<String> = emptyList(),
  val inputType: Int = 0,
  val html: Map<String, String?> = emptyMap(),
  val name: String = "",
) {
  enum class Kind { Username, Password, Other, Ignored }

  fun kind(): Kind {
    val autocomplete = html["autocomplete"].orEmpty().lowercase()
    val type = html["type"].orEmpty().lowercase()
    val names = (hints + name + html["name"].orEmpty() + html["id"].orEmpty()).map { it.lowercase() }
    val variation = inputType and (InputType.TYPE_MASK_CLASS or InputType.TYPE_MASK_VARIATION)
    val text = InputType.TYPE_CLASS_TEXT
    return when {
      // Codes and new passwords must not be filled with the current password
      autocomplete in setOf("one-time-code", "new-password") -> Kind.Ignored
      names.any { "otp" in it || "newpassword" in it.replace("_", "") || "captcha" in it } -> Kind.Ignored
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
