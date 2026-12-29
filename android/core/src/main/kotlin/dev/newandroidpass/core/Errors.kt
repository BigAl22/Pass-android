/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.core

/** Problems with a message that can be shown to the user. */
open class PassException(message: String, cause: Throwable? = null) : Exception(message, cause)

class WrongPassphraseException : PassException("That passphrase is not correct.")

class NoSecretKeyException(keyIds: List<String>) :
  PassException(
    "None of your keys can open this entry. It needs the key ${keyIds.joinToString(" or ")}."
  )

class DamagedEntryException(val entry: String, reason: String) :
  PassException("“$entry” is damaged ($reason). Open Health to look for an intact version.")

/** Raised before anything is written, so the previous version is still in place. */
class SaveCheckFailedException(reason: String, cause: Throwable? = null) :
  PassException("Not saved, your previous version is untouched: $reason", cause)

class EntryExistsException(name: String) : PassException("“$name” already exists.")
