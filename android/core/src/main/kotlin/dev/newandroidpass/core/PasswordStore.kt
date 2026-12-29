/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.core

import java.io.File

/** An entry, named like in pass: the path below the store without `.gpg`. */
data class Entry(val name: String) {
  val category
    get() = name.substringBeforeLast('/', "")

  val title
    get() = name.substringAfterLast('/')
}

/** A password store in the format of pass. */
class PasswordStore(val root: File, val keyring: Keyring) {

  val crypto = Crypto(keyring)
  val git = StoreGit(root)

  val isInitialised
    get() = File(root, GPG_ID).isFile

  /** Creates a store that is encrypted for [gpgIds], like `pass init` and `pass git init`. */
  fun create(gpgIds: List<String>, author: Author) {
    if (isInitialised) throw PassException("There already is a password store.")
    crypto.encrypt(ByteArray(1), gpgIds) // fails if one of the keys cannot be used
    root.mkdirs()
    git.init(author)
    File(root, GPG_ID).writeAtomically(gpgIds.joinToString("\n", postfix = "\n").toByteArray())
    File(root, ".gitattributes").writeAtomically("*.gpg diff=gpg\n".toByteArray())
    git.commit("Set GPG id to ${gpgIds.joinToString(", ")}.", listOf(GPG_ID, ".gitattributes"))
  }

  fun entries(): List<Entry> =
    root
      .walkTopDown()
      .onEnter { it == root || !it.name.startsWith('.') }
      .filter { it.isFile && it.name.endsWith(".gpg") && !it.name.startsWith('.') }
      .map { Entry(it.relativeTo(root).invariantSeparatorsPath.removeSuffix(".gpg")) }
      .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, Entry::name))
      .toList()

  fun categories(): List<String> =
    entries().map { it.category }.filter { it.isNotEmpty() }.distinct()

  fun exists(name: String) = file(name).isFile

  /** The IDs from the closest `.gpg-id`, going up from the folder of the entry. */
  fun gpgIds(name: String): List<String> = gpgIdFile(name)?.let(::readGpgIds).orEmpty()

  private fun gpgIdFile(name: String): File? {
    var dir = file(name).parentFile
    while (true) {
      val candidate = File(dir, GPG_ID)
      if (candidate.isFile) return candidate
      if (dir == root) return null
      dir = dir.parentFile
    }
  }

  private fun readGpgIds(file: File) =
    file.readLines().map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }

  fun readEncrypted(name: String): ByteArray {
    val file = file(name)
    if (!file.isFile) throw PassException("“$name” is not in the password store.")
    val data = file.readBytes()
    (EntryInspector.inspect(data) as? EntryInspector.Damaged)?.let {
      throw DamagedEntryException(name, it.reason)
    }
    return data
  }

  fun read(name: String, passphrase: CharArray?): EntryContent =
    EntryContent.parse(crypto.decrypt(readEncrypted(name), passphrase))

  enum class SaveMode(internal val commitMessage: String) {
    Insert("Add given password for %s to store."),
    Generate("Add generated password for %s."),
    Edit("Edit password for %s using New Android Pass."),
  }

  /** Saves an entry. If anything goes wrong, the previous version stays in place. */
  fun save(name: String, content: EntryContent, mode: SaveMode) {
    checkName(name)
    git.requireNoConflict()
    if (mode != SaveMode.Edit && exists(name)) throw EntryExistsException(name)
    if (content.password.isEmpty() && content.extra.isBlank())
      throw SaveCheckFailedException("the entry would be empty.")
    val message = crypto.encrypt(content.toBytes(), gpgIds(name))
    file(name).writeAtomically(message)
    git.commit(mode.commitMessage.format(name), listOf("$name.gpg"))
  }

  fun delete(name: String) {
    git.requireNoConflict()
    val file = file(name)
    if (!file.isFile) throw PassException("“$name” is not in the password store.")
    if (!file.delete()) throw PassException("“$name” could not be deleted.")
    removeEmptyParents(file)
    git.commit("Remove $name from store.", listOf("$name.gpg"))
  }

  /** Whether the entry has to be encrypted again because the folders use different keys. */
  fun moveNeedsReencryption(from: String, to: String) = gpgIds(from).toSet() != gpgIds(to).toSet()

  fun move(from: String, to: String, passphrase: CharArray? = null) {
    checkName(to)
    git.requireNoConflict()
    if (from == to) return
    val source = file(from)
    if (!source.isFile) throw PassException("“$from” is not in the password store.")
    // On file systems that ignore case, a.gpg "exists" when A.gpg does
    if (exists(to) && file(to).canonicalPath != source.canonicalPath) throw EntryExistsException(to)
    // A damaged entry can be moved as it is, but not be encrypted for other keys
    val data =
      if (moveNeedsReencryption(from, to))
        crypto.encrypt(crypto.decrypt(readEncrypted(from), passphrase), gpgIds(to))
      else source.readBytes()
    if (from.equals(to, ignoreCase = true)) {
      source.delete()
      file(to).writeAtomically(data)
    } else {
      file(to).writeAtomically(data)
      source.delete()
    }
    removeEmptyParents(source)
    git.commit("Rename $from to $to.", listOf("$from.gpg", "$to.gpg"))
  }

  data class Damage(val name: String, val reason: String, val intactVersion: StoreGit.Version?)

  /** Finds damaged entries and their latest intact version. Does not need a passphrase. */
  fun checkHealth(): List<Damage> = entries().mapNotNull { entry ->
    val result = EntryInspector.inspect(file(entry.name).readBytes())
    (result as? EntryInspector.Damaged)?.let {
      val intact =
        git.history(entry.name).firstOrNull { version ->
          git.contentAt(entry.name, version)?.let(EntryInspector::isIntact) ?: false
        }
      Damage(entry.name, it.reason, intact)
    }
  }

  /** Brings back an earlier version as a new change, nothing is removed from the history. */
  fun restore(name: String, version: StoreGit.Version) {
    git.requireNoConflict()
    val data =
      git.contentAt(name, version) ?: throw PassException("This version contains no entry.")
    if (!EntryInspector.isIntact(data)) throw PassException("This version is damaged, too.")
    file(name).writeAtomically(data)
    git.commit("Restore $name from ${version.shortId}.", listOf("$name.gpg"))
  }

  private fun removeEmptyParents(file: File) {
    var dir = file.parentFile
    while (dir != root && dir.list().isNullOrEmpty() && dir.delete()) dir = dir.parentFile
  }

  private fun file(name: String): File {
    checkName(name)
    return File(root, "$name.gpg")
  }

  companion object {
    internal const val GPG_ID = ".gpg-id"

    /** Rejects names that would leave the store, hide the entry or not work on other systems. */
    fun checkName(name: String) {
      val parts = name.split('/')
      val problem =
        when {
          name.isBlank() -> "Enter a name."
          parts.any { it.isBlank() } -> "The name contains an empty part."
          parts.any { it.startsWith('.') } -> "Names must not start with a dot."
          parts.any { it != it.trim() } -> "Names must not start or end with a space."
          name.any { it.isISOControl() || it == '\\' } -> "The name contains an invalid character."
          parts.any { it.toByteArray().size > 240 } -> "The name is too long."
          else -> return
        }
      throw PassException(problem)
    }
  }
}
