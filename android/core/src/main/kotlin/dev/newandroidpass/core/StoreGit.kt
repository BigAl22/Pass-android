/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.core

import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.TimeZone
import org.eclipse.jgit.api.Git
import org.eclipse.jgit.api.ResetCommand
import org.eclipse.jgit.api.TransportCommand
import org.eclipse.jgit.dircache.DirCache
import org.eclipse.jgit.dircache.DirCacheCheckout
import org.eclipse.jgit.dircache.DirCacheEntry
import org.eclipse.jgit.lib.CommitBuilder
import org.eclipse.jgit.lib.Constants
import org.eclipse.jgit.lib.FileMode
import org.eclipse.jgit.lib.ObjectId
import org.eclipse.jgit.lib.PersonIdent
import org.eclipse.jgit.lib.RefUpdate
import org.eclipse.jgit.lib.Repository
import org.eclipse.jgit.lib.RepositoryState
import org.eclipse.jgit.revwalk.RevCommit
import org.eclipse.jgit.revwalk.RevSort
import org.eclipse.jgit.revwalk.RevWalk
import org.eclipse.jgit.revwalk.filter.RevFilter
import org.eclipse.jgit.storage.file.FileRepositoryBuilder
import org.eclipse.jgit.transport.RefSpec
import org.eclipse.jgit.transport.RemoteRefUpdate
import org.eclipse.jgit.transport.URIish
import org.eclipse.jgit.treewalk.TreeWalk
import org.eclipse.jgit.treewalk.filter.AndTreeFilter
import org.eclipse.jgit.treewalk.filter.PathFilter
import org.eclipse.jgit.treewalk.filter.TreeFilter

data class Author(val name: String, val email: String)

/** What a sync did, to be shown to the user. */
data class SyncReport(
  val received: Boolean,
  val sent: Boolean,
  /** Entries changed on both sides, with the name under which the local version was kept. */
  val keptBoth: Map<String, String> = emptyMap(),
  /** Entries that arrived damaged and for which the intact local version was kept. */
  val refusedDamaged: List<String> = emptyList(),
)

/**
 * The Git repository of the password store.
 *
 * Encrypted files cannot be merged. Git would insert conflict markers or leave an empty file, and
 * the next commit would distribute the damage. Changes are therefore combined file by file here:
 * no version is ever mixed with another one, and a damaged file never replaces an intact one.
 */
class StoreGit(private val root: File) {

  data class Version(val id: String, val message: String, val author: String, val time: Instant) {
    val shortId
      get() = id.take(7)
  }

  private val gitDir = File(root, ".git")

  val isRepository
    get() = File(gitDir, "HEAD").isFile

  private fun <T> repository(block: (Repository) -> T): T =
    FileRepositoryBuilder().setGitDir(gitDir).setWorkTree(root).build().use(block)

  private fun <T> git(block: (Git) -> T): T = repository { repo -> Git(repo).use(block) }

  internal fun init(author: Author) {
    Git.init().setDirectory(root).setInitialBranch("master").call().close()
    setAuthor(author)
    protect()
  }

  fun setAuthor(author: Author) = repository { repo ->
    repo.config.setString("user", null, "name", author.name.ifBlank { "New Android Pass" })
    repo.config.setString("user", null, "email", author.email.ifBlank { "pass@localhost" })
    repo.config.save()
  }

  var remoteUrl: String?
    get() =
      if (!isRepository) null
      else repository { it.config.getString("remote", REMOTE, "url")?.ifBlank { null } }
    set(value) = repository { repo ->
      if (value.isNullOrBlank()) repo.config.unsetSection("remote", REMOTE)
      else {
        repo.config.setString("remote", REMOTE, "url", value.trim())
        repo.config.setString("remote", REMOTE, "fetch", "+refs/heads/*:refs/remotes/$REMOTE/*")
      }
      repo.config.save()
    }

  /** Keeps Git, and other programs that use it in this folder, from modifying encrypted files. */
  private fun protect() {
    repository { repo ->
      if (repo.config.getString("core", null, "autocrlf") != "false") {
        repo.config.setString("core", null, "autocrlf", "false")
        repo.config.save()
      }
    }
    fun addLines(name: String, lines: List<String>) {
      val file = File(gitDir, "info/$name")
      val existing = if (file.isFile) file.readLines() else emptyList()
      if (existing.containsAll(lines)) return
      file.writeAtomically(((existing + lines).distinct().joinToString("\n") + "\n").toByteArray())
    }
    addLines("attributes", listOf("*.gpg -text -merge", ".gpg-id -text -merge"))
    addLines("exclude", listOf("$TEMP_PREFIX*"))
  }

  internal fun requireNoConflict() {
    if (!isRepository) return
    if (repository { it.repositoryState } != RepositoryState.SAFE)
      throw PassException(
        "Another program left this store in the middle of a merge. Finish or abort it first."
      )
  }

  /** Commits [paths], including deleted ones. Does nothing if they have not changed. */
  internal fun commit(message: String, paths: List<String>) {
    if (!isRepository) return
    protect()
    git { git ->
      for (path in paths) {
        git.add().addFilepattern(path).call()
        if (!File(root, path).exists()) git.rm().setCached(true).addFilepattern(path).call()
      }
      val status = git.status().call()
      if ((status.added + status.changed + status.removed).isEmpty()) return@git
      git.commit().setMessage(message).setSign(false).setNoVerify(true).call()
    }
  }

  /** All versions of an entry, newest first. */
  fun history(name: String): List<Version> = log("$name.gpg")

  /** The latest changes of the whole store. */
  fun log(limit: Int): List<Version> = log(null).take(limit)

  private fun log(path: String?): List<Version> {
    if (!isRepository) return emptyList()
    return repository { repo ->
      val head = repo.resolve(Constants.HEAD) ?: return@repository emptyList()
      RevWalk(repo).use { walk ->
        walk.markStart(walk.parseCommit(head))
        repo.resolve("refs/remotes/$REMOTE/${repo.branch}")?.let {
          walk.markStart(walk.parseCommit(it))
        }
        walk.sort(RevSort.COMMIT_TIME_DESC)
        if (path != null)
          walk.treeFilter = AndTreeFilter.create(PathFilter.create(path), TreeFilter.ANY_DIFF)
        walk.map {
          val author = it.authorIdent
          Version(it.name, it.fullMessage.trim(), author.name, Instant.ofEpochSecond(it.commitTime.toLong()))
        }
      }
    }
  }

  /** The encrypted entry in an earlier [version], or null if it did not exist. */
  fun contentAt(name: String, version: Version): ByteArray? = repository { repo ->
    RevWalk(repo).use { walk ->
      val commit = walk.parseCommit(ObjectId.fromString(version.id))
      TreeWalk.forPath(repo, "$name.gpg", commit.tree)?.use { tree ->
        repo.open(tree.getObjectId(0)).bytes
      }
    }
  }

  /** Number of local commits that the server does not have yet, null if this is unknown. */
  fun unsentChanges(): Int? {
    if (!isRepository) return null
    return repository { repo ->
      val head = repo.resolve(Constants.HEAD) ?: return@repository 0
      val remote =
        repo.resolve("refs/remotes/$REMOTE/${repo.branch}") ?: return@repository null
      RevWalk(repo).use { walk ->
        walk.markStart(walk.parseCommit(head))
        walk.markUninteresting(walk.parseCommit(remote))
        walk.count()
      }
    }
  }

  private fun <C : TransportCommand<C, *>> C.with(auth: GitAuth): C = apply {
    auth.configure(this)
    setTimeout(TIMEOUT_SECONDS)
  }

  /**
   * Exchanges changes with the server. If this fails at any point, the local store is either
   * unchanged or completely updated.
   */
  fun sync(auth: GitAuth, now: Instant = Instant.now()): SyncReport {
    if (remoteUrl == null) throw PassException("No server has been set up.")
    requireNoConflict()
    protect()
    commitPendingChanges()
    var received = false
    val keptBoth = linkedMapOf<String, String>()
    val refused = linkedSetOf<String>()
    repeat(3) {
      gitErrors { git { it.fetch().setRemote(REMOTE).setRemoveDeletedRefs(true).with(auth).call() } }
      val merge = repository { combine(it, now) }
      received = received || merge.changed
      keptBoth += merge.keptBoth
      refused += merge.refused
      if (!merge.needsPush) return SyncReport(received, false, keptBoth, refused.toList())
      if (push(auth)) return SyncReport(received, true, keptBoth, refused.toList())
      // Somebody else was faster, start over with their changes
    }
    throw PassException("The server keeps changing. Your changes are safe here, try again later.")
  }

  /** Commits changes made outside of the app, unless they would spread damaged entries. */
  private fun commitPendingChanges() = git { git ->
    val status = git.status().call()
    val changed = status.modified + status.untracked + status.changed + status.added
    val damaged = changed.filter {
      it.endsWith(".gpg") && !EntryInspector.isIntact(File(root, it).readBytes())
    }
    if (damaged.isNotEmpty())
      throw PassException(
        "Not synced, because these entries are damaged: ${damaged.joinToString { it.removeSuffix(".gpg") }}. Open Health to repair them."
      )
    val all = changed + status.missing + status.removed
    if (all.isNotEmpty()) commit("Save changes made outside of the app.", all.toList())
  }

  private class Merge(
    val changed: Boolean,
    val needsPush: Boolean,
    val keptBoth: Map<String, String> = emptyMap(),
    val refused: List<String> = emptyList(),
  )

  private class Blob(val id: ObjectId, val mode: FileMode)

  private fun combine(repo: Repository, now: Instant): Merge = RevWalk(repo).use { walk ->
    val ours = repo.resolve(Constants.HEAD)?.let(walk::parseCommit)
    val theirs = repo.resolve("refs/remotes/$REMOTE/${repo.branch}")?.let(walk::parseCommit)
    if (theirs == null) return Merge(changed = false, needsPush = ours != null)
    if (ours == theirs) return Merge(changed = false, needsPush = false)
    if (ours != null && walk.isMergedInto(theirs, ours))
      return Merge(changed = false, needsPush = true)

    val base = ours?.let { mergeBase(repo, it, theirs) }
    val baseFiles = files(repo, base)
    val ourFiles = files(repo, ours)
    val theirFiles = files(repo, theirs)
    val result = sortedMapOf<String, Blob>()
    val keptBoth = linkedMapOf<String, String>()
    val refused = mutableListOf<String>()

    for (path in baseFiles.keys + ourFiles.keys + theirFiles.keys) {
      val b = baseFiles[path]
      val o = ourFiles[path]
      val t = theirFiles[path]
      val chosen =
        when {
          o?.id == t?.id -> o
          // An intact entry is never replaced by a damaged one, no matter which one is newer
          isDamaged(repo, path, t) && o != null && !isDamaged(repo, path, o) -> {
            refused += path.removeSuffix(".gpg")
            o
          }
          isDamaged(repo, path, o) && t != null && !isDamaged(repo, path, t) -> t
          o?.id == b?.id -> t
          t?.id == b?.id -> o
          o == null -> t // deleted here, but changed there
          t == null -> o // changed here, but deleted there
          path.substringAfterLast('/') == PasswordStore.GPG_ID ->
            throw PassException(
              "Not synced: the keys in $path were changed both here and on the server. Decide on a computer which ones are correct."
            )
          else -> {
            val copy = copyName(path, now, baseFiles.keys + ourFiles.keys + theirFiles.keys)
            result[copy] = o
            keptBoth[path.removeSuffix(".gpg")] = copy.removeSuffix(".gpg")
            t
          }
        }
      if (chosen != null) result[path] = chosen
    }

    val index = DirCache.newInCore()
    val builder = index.builder()
    for ((path, blob) in result) {
      builder.add(
        DirCacheEntry(path).apply {
          fileMode = blob.mode
          setObjectId(blob.id)
        }
      )
    }
    builder.finish()

    repo.newObjectInserter().use { inserter ->
      val tree = index.writeTree(inserter)
      val isFastForward = ours == null || base == ours
      val commit =
        if (isFastForward && tree == theirs.tree) theirs.id
        else
          inserter.insert(
            CommitBuilder().apply {
              setTreeId(tree)
              setParentIds(listOfNotNull(ours?.id, theirs.id))
              author = PersonIdent(PersonIdent(repo), Date.from(now), TimeZone.getDefault())
              committer = author
              message = "Merge changes from the server."
            }
          )
      inserter.flush()
      checkout(repo, ours, commit, tree)
      Merge(
        changed = ours == null || tree != ours.tree,
        needsPush = commit != theirs.id,
        keptBoth,
        refused,
      )
    }
  }

  /** Fails without changing anything if files would be overwritten that are not committed. */
  private fun checkout(repo: Repository, from: RevCommit?, commit: ObjectId, tree: ObjectId) {
    val index = repo.lockDirCache()
    try {
      DirCacheCheckout(repo, from?.tree, index, tree).apply { setFailOnConflict(true) }.checkout()
    } finally {
      index.unlock()
    }
    val update = repo.updateRef(Constants.HEAD)
    update.setNewObjectId(commit)
    update.setExpectedOldObjectId(from?.id ?: ObjectId.zeroId())
    update.setRefLogMessage("sync", false)
    when (val result = update.update()) {
      RefUpdate.Result.NEW,
      RefUpdate.Result.FAST_FORWARD,
      RefUpdate.Result.NO_CHANGE -> {}
      else -> throw PassException("The local store could not be updated ($result).")
    }
  }

  private fun mergeBase(repo: Repository, a: RevCommit, b: RevCommit): RevCommit? =
    RevWalk(repo).use { walk ->
      walk.revFilter = RevFilter.MERGE_BASE
      walk.markStart(walk.parseCommit(a))
      walk.markStart(walk.parseCommit(b))
      walk.next()?.also { walk.parseBody(it) }
    }

  private fun files(repo: Repository, commit: RevCommit?): Map<String, Blob> {
    if (commit == null) return emptyMap()
    val files = linkedMapOf<String, Blob>()
    TreeWalk(repo).use { walk ->
      walk.addTree(commit.tree)
      walk.isRecursive = true
      while (walk.next()) files[walk.pathString] = Blob(walk.getObjectId(0), walk.getFileMode(0))
    }
    return files
  }

  private fun isDamaged(repo: Repository, path: String, blob: Blob?): Boolean =
    blob != null &&
      path.endsWith(".gpg") &&
      (blob.mode == FileMode.REGULAR_FILE || blob.mode == FileMode.EXECUTABLE_FILE) &&
      !EntryInspector.isIntact(repo.open(blob.id).bytes)

  private fun copyName(path: String, now: Instant, taken: Set<String>): String {
    val time = DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm").withZone(ZoneId.systemDefault())
    val extension = if (path.endsWith(".gpg")) ".gpg" else ""
    val base = "${path.removeSuffix(extension)} (this phone, ${time.format(now)})"
    return generateSequence(1) { it + 1 }
      .map { if (it == 1) "$base$extension" else "$base $it$extension" }
      .first { it !in taken }
  }

  /** Returns false if the server has changes that were not known yet. */
  private fun push(auth: GitAuth): Boolean = git { git ->
    val branch = git.repository.fullBranch
    val results = gitErrors {
      git.push().setRemote(REMOTE).setRefSpecs(RefSpec("$branch:$branch")).with(auth).call()
    }
    val update = results.flatMap { it.remoteUpdates }.first()
    when (update.status) {
      RemoteRefUpdate.Status.OK,
      RemoteRefUpdate.Status.UP_TO_DATE -> {
        // Not all transports do this on their own
        git.repository.updateRef("refs/remotes/$REMOTE/${git.repository.branch}").apply {
          setNewObjectId(git.repository.resolve(branch))
          forceUpdate()
        }
        true
      }
      RemoteRefUpdate.Status.REJECTED_NONFASTFORWARD,
      RemoteRefUpdate.Status.REJECTED_REMOTE_CHANGED -> false
      else -> {
        val reason = update.message.orEmpty()
        throw PassException(
          if ("currently checked out" in reason || "Working directory" in reason || "unstaged" in reason)
            "Received changes, but the server refused yours ($reason). If the server is a normal pass folder, run this there once: git -C ~/.password-store config receive.denyCurrentBranch updateInstead"
          else "Received changes, but the server refused yours ($reason)."
        )
      }
    }
  }

  companion object {
    private const val REMOTE = "origin"
    private const val TIMEOUT_SECONDS = 30

    /** Clones into [root], which does not exist until the clone is complete. */
    fun clone(url: String, root: File, auth: GitAuth, author: Author) {
      if (root.exists() && !root.list().isNullOrEmpty())
        throw PassException("There already is a password store.")
      if (runCatching { URIish(url.trim()) }.isFailure || url.isBlank())
        throw PassException("This is not a valid address.")
      val temp = File(root.parentFile, "$TEMP_PREFIX${root.name}")
      temp.deleteRecursively()
      try {
        gitErrors {
          val command = Git.cloneRepository().setURI(url.trim()).setDirectory(temp)
          auth.configure(command)
          command.setTimeout(TIMEOUT_SECONDS).call().close()
        }
        if (!File(temp, PasswordStore.GPG_ID).isFile)
          throw PassException("This repository is not a password store, the file .gpg-id is missing.")
        // Settings of the system or the store may have converted line endings during the clone, which
        // damages encrypted files. Write them again now that they can be protected.
        val clone = StoreGit(temp)
        clone.protect()
        temp.listFiles().orEmpty().filter { it.name != ".git" }.forEach { it.deleteRecursively() }
        File(temp, ".git/index").delete()
        clone.git { it.reset().setMode(ResetCommand.ResetType.HARD).call() }
        root.delete()
        if (!temp.renameTo(root)) throw PassException("The store could not be put in place.")
      } finally {
        temp.deleteRecursively()
      }
      StoreGit(root).setAuthor(author)
    }

    private fun <T> gitErrors(block: () -> T): T =
      try {
        block()
      } catch (e: PassException) {
        throw e
      } catch (e: Exception) {
        val causes = generateSequence<Throwable>(e) { it.cause }.toList()
        causes.firstOrNull { it is PassException }?.let { throw it }
        val text = causes.mapNotNull { it.message }.distinct().joinToString(": ")
        throw PassException(
          when {
            causes.any { it is java.net.UnknownHostException } -> "The server was not found."
            causes.any { it is java.net.ConnectException || it is java.net.SocketTimeoutException } ->
              "The server cannot be reached. Are you in the right network?"
            "not authorized" in text ||
              "Exhausted available authentication methods" in text ||
              "Auth fail" in text -> "The server did not accept your user name, password or key."
            else -> "Git failed: $text"
          },
          e,
        )
      }
  }
}
