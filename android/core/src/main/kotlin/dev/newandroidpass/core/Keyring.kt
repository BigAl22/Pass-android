/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import org.bouncycastle.openpgp.api.OpenPGPCertificate
import org.bouncycastle.openpgp.api.OpenPGPKey
import org.bouncycastle.openpgp.api.OpenPGPKeyReader
import org.pgpainless.PGPainless
import org.pgpainless.algorithm.Feature
import org.pgpainless.algorithm.KeyFlag
import org.pgpainless.decryption_verification.ConsumerOptions
import org.pgpainless.key.generation.KeySpec
import org.pgpainless.key.generation.type.KeyType
import org.pgpainless.key.generation.type.eddsa_legacy.EdDSALegacyCurve
import org.pgpainless.key.generation.type.xdh_legacy.XDHLegacySpec
import org.pgpainless.key.info.KeyRingInfo
import org.pgpainless.util.Passphrase

data class KeyInfo(
  val fingerprint: String,
  val userIds: List<String>,
  val isSecret: Boolean,
  val canEncrypt: Boolean,
  val needsPassphrase: Boolean,
) {
  val name
    get() = userIds.firstOrNull() ?: fingerprint.takeLast(16)
}

/** The PGP keys known to the app, one file per key. */
class Keyring(private val dir: File) {

  private fun files() =
    dir.listFiles { f -> f.name.endsWith(".asc") }.orEmpty().sortedBy { it.name }

  internal fun certificates(): List<OpenPGPCertificate> =
    files().mapNotNull { runCatching { parse(it.readBytes()).first() }.getOrNull() }

  fun list(): List<KeyInfo> = certificates().map(::describe)

  /**
   * Adds all keys found in [data] (binary or text). An existing secret key is never replaced by its
   * public part.
   */
  fun import(data: ByteArray): List<KeyInfo> {
    val parsed =
      try {
        parse(data)
      } catch (e: Exception) {
        throw PassException(whyNoKey(data), e)
      }
    if (parsed.isEmpty()) throw PassException(whyNoKey(data))
    val known = certificates().associateBy { it.id() }
    return parsed
      .groupBy { it.id() }
      .map { (id, certs) ->
        val cert = certs.firstOrNull { it.isSecretKey } ?: certs.first()
        val existing = known[id]
        val result =
          if (existing is OpenPGPKey && !cert.isSecretKey) mergePublicPart(existing, cert) else cert
        file(id).writeAtomically(result.toAsciiArmoredString().toByteArray())
        describe(result)
      }
  }

  /** Whether [data] is an encrypted backup of a key, as made by OpenKeychain or Android Password Store. */
  fun isBackup(data: ByteArray): Boolean {
    val start = String(data, 0, minOf(data.size, 4096), Charsets.ISO_8859_1)
    // Without armor, the message begins with a packet for a passphrase (tag 3)
    val first = data.firstOrNull()?.toInt()?.and(0xff)
    return "-----BEGIN PGP MESSAGE-----" in start || first == 0xc3 || first == 0x8c
  }

  /** Decrypts a backup. Returns null if [code] is wrong. */
  fun openBackup(data: ByteArray, code: String): ByteArray? {
    val digits = code.filter { it.isDigit() }
    // Backup codes consist of nine groups of digits, which may be typed without the dashes
    val grouped = digits.chunked(4).joinToString("-").takeIf { digits.length == 36 }
    return listOfNotNull(code, code.trim(), grouped).distinct().firstNotNullOfOrNull { attempt ->
      runCatching {
          val pgp = PGPainless.getInstance()
          val options = ConsumerOptions.get(pgp).addMessagePassphrase(Passphrase(attempt.toCharArray()))
          val output = ByteArrayOutputStream()
          // Closing the stream verifies the integrity of the message
          pgp
            .processMessage()
            .onInputStream(ByteArrayInputStream(data))
            .withOptions(options)
            .use { it.copyTo(output) }
          output.toByteArray()
        }
        .getOrNull()
    }
  }

  /** Names the files that are easily mistaken for a key. */
  private fun whyNoKey(data: ByteArray): String {
    val start = String(data, 0, minOf(data.size, 4096), Charsets.ISO_8859_1).trimStart()
    return when {
      data.isEmpty() -> "This file is empty."
      isBackup(data) -> "This file is an encrypted backup, its backup code is needed."
      start.startsWith("ssh-") ||
        start.startsWith("ecdsa-") ||
        Regex("-----BEGIN ([A-Z]+ )?PRIVATE KEY-----").containsMatchIn(start) ->
        "This is an SSH key, which is only for signing in to a server. Choose the file with your GPG key, it opens your passwords."
      else -> "This file does not contain a GPG key."
    }
  }

  /** E.g. to take over a new expiry date without losing the secret key. */
  private fun mergePublicPart(secret: OpenPGPKey, public: OpenPGPCertificate): OpenPGPCertificate =
    runCatching {
        OpenPGPKey(
          org.bouncycastle.openpgp.PGPSecretKeyRing.replacePublicKeys(
            secret.pgpSecretKeyRing,
            public.pgpPublicKeyRing,
          )
        )
      }
      .getOrDefault(secret)

  fun generate(userId: String, passphrase: CharArray): KeyInfo {
    if (userId.isBlank()) throw PassException("Enter a name or an email address for the key.")
    if (passphrase.isEmpty()) throw PassException("Choose a passphrase to protect the key.")
    // Ed25519 and X25519 in the form that gpg understands. Leaving out the newer features keeps other
    // apps from encrypting entries for this key in a way that gpg cannot read.
    val key =
      PGPainless.getInstance()
        .buildKey()
        .setPrimaryKey(
          KeySpec.getBuilder(
              KeyType.EDDSA_LEGACY(EdDSALegacyCurve._Ed25519),
              KeyFlag.CERTIFY_OTHER,
              KeyFlag.SIGN_DATA,
            )
            .overrideFeatures(Feature.MODIFICATION_DETECTION)
        )
        .addSubkey(
          KeySpec.getBuilder(
              KeyType.XDH_LEGACY(XDHLegacySpec._X25519),
              KeyFlag.ENCRYPT_COMMS,
              KeyFlag.ENCRYPT_STORAGE,
            )
            .overrideFeatures(Feature.MODIFICATION_DETECTION)
        )
        .addUserId(userId.trim())
        .setPassphrase(Passphrase(passphrase.copyOf()))
        .build()
    return import(key.toAsciiArmoredString().toByteArray()).single()
  }

  fun delete(fingerprint: String) {
    file(fingerprint).delete()
  }

  fun exportPublic(fingerprint: String): String {
    val cert = certificates().first { it.id() == fingerprint }
    return (if (cert is OpenPGPKey) cert.toCertificate() else cert).toAsciiArmoredString()
  }

  /** Exports the key as it is stored, i.e. still protected by its passphrase. */
  fun exportSecret(fingerprint: String): String = file(fingerprint).readText()

  /**
   * Finds the key for a line of `.gpg-id`. Exact matches win over partial ones and a complete email
   * address never matches a longer one, otherwise entries could be encrypted for somebody else.
   */
  internal fun find(gpgId: String): OpenPGPCertificate? {
    val id = gpgId.trim().removeSuffix("!")
    val hex = id.removePrefix("0x").replace(" ", "").uppercase()
    val certs = certificates()
    if (hex.length >= 16 && hex.all { it in "0123456789ABCDEF" })
      return certs.firstOrNull { cert -> cert.keys.any { it.fingerprintHex().endsWith(hex) } }
    fun search(match: (String) -> Boolean) =
      certs.firstOrNull { cert -> cert.userIds().any(match) }
    val email = id.removePrefix("<").removeSuffix(">")
    return search { it == id }
      ?: search { it.emailPart().equals(email, ignoreCase = true) }
      ?: if ('@' in email) null else search { it.contains(id, ignoreCase = true) }
  }

  private fun parse(data: ByteArray): List<OpenPGPCertificate> =
    OpenPGPKeyReader().parseKeysOrCertificates(ByteArrayInputStream(data))

  private fun file(fingerprint: String) = File(dir, "$fingerprint.asc")

  private fun describe(cert: OpenPGPCertificate): KeyInfo =
    KeyInfo(
      fingerprint = cert.id(),
      userIds = cert.userIds(),
      isSecret = cert.canDecrypt(),
      canEncrypt = cert.canEncrypt(),
      needsPassphrase = cert is OpenPGPKey && cert.secretKeys.values.any { it.isLocked },
    )
}

private fun ByteArray.hex() = joinToString("") { "%02X".format(it) }

internal fun OpenPGPCertificate.id() = fingerprint.hex()

private fun OpenPGPCertificate.OpenPGPComponentKey.fingerprintHex() =
  pgpPublicKey.fingerprint.hex()

private fun OpenPGPCertificate.userIds(): List<String> = primaryKey.userIDs.map { it.userId }

private fun String.emailPart() = substringAfterLast('<').removeSuffix(">").trim()

internal fun OpenPGPCertificate.canEncrypt() = KeyRingInfo(this).isUsableForEncryption

internal fun OpenPGPCertificate.canDecrypt() =
  this is OpenPGPKey &&
    secretKeys.values.any { it.isEncryptionKey && !it.pgpSecretKey.isPrivateKeyEmpty }

/** IDs of all (sub)keys, as they appear in the header of a message. */
internal fun OpenPGPCertificate.keyIds(): Set<String> =
  keys.map { "%016X".format(it.keyIdentifier.keyId) }.toSet()
