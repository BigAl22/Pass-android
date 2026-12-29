/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.bouncycastle.bcpg.SymmetricKeyAlgorithmTags
import org.bouncycastle.openpgp.api.MessageEncryptionMechanism
import org.bouncycastle.openpgp.api.OpenPGPKey
import org.pgpainless.PGPainless
import org.pgpainless.decryption_verification.ConsumerOptions
import org.pgpainless.encryption_signing.EncryptionOptions
import org.pgpainless.encryption_signing.ProducerOptions
import org.pgpainless.exception.WrongPassphraseException as PgpWrongPassphrase
import org.pgpainless.key.protection.SecretKeyRingProtector
import org.pgpainless.util.Passphrase

class Crypto(private val keyring: Keyring) {

  private val pgp = PGPainless.getInstance()

  /**
   * Encrypts for all [gpgIds] and checks the result before returning it.
   *
   * Every ID needs a usable key. Leaving one out silently would lock out another device, and errors
   * that went unnoticed are how blank entries came to be in the first place.
   */
  fun encrypt(plaintext: ByteArray, gpgIds: List<String>): ByteArray {
    if (gpgIds.isEmpty()) throw SaveCheckFailedException("no key is set for this folder.")
    val recipients = gpgIds.map { id ->
      val cert =
        keyring.find(id) ?: throw SaveCheckFailedException("the key $id is missing in Keys.")
      if (!cert.canEncrypt())
        throw SaveCheckFailedException("the key $id has expired or cannot be used to encrypt.")
      if (cert is OpenPGPKey) cert.toCertificate() else cert
    }
    val output = ByteArrayOutputStream()
    try {
      val options = EncryptionOptions.encryptCommunications(pgp)
      // Newer kinds of messages cannot be read by gpg, and with it not by pass
      options.overrideEncryptionMechanism(
        MessageEncryptionMechanism.integrityProtected(SymmetricKeyAlgorithmTags.AES_256)
      )
      recipients.distinctBy { it.id() }.forEach(options::addRecipient)
      pgp
        .generateMessage()
        .onOutputStream(output)
        .withOptions(ProducerOptions.encrypt(options).setAsciiArmor(false))
        .use { it.write(plaintext) }
    } catch (e: Exception) {
      throw SaveCheckFailedException("encryption failed (${e.message}).", e)
    }
    val message = output.toByteArray()
    when (val result = EntryInspector.inspect(message)) {
      is EntryInspector.Damaged ->
        throw SaveCheckFailedException("the encrypted entry is unusable, ${result.reason}.")
      is EntryInspector.Intact ->
        recipients.forEach { cert ->
          if (result.recipients.none { it in cert.keyIds() })
            throw SaveCheckFailedException("${cert.id()} would not be able to open the entry.")
        }
    }
    return message
  }

  fun needsPassphrase(message: ByteArray): Boolean = decryptionKeys(message).none { it.isUnlocked() }

  /** Fingerprint of the key that opens [message]. */
  fun keyFor(message: ByteArray): String = decryptionKeys(message).first().id()

  fun decrypt(message: ByteArray, passphrase: CharArray?): ByteArray {
    val keys = decryptionKeys(message)
    val protector =
      if (passphrase == null || passphrase.isEmpty()) SecretKeyRingProtector.unprotectedKeys()
      else SecretKeyRingProtector.unlockAnyKeyWith(Passphrase(passphrase.copyOf()))
    val options = ConsumerOptions.get(pgp)
    keys.forEach { options.addDecryptionKey(it, protector) }
    val output = ByteArrayOutputStream()
    try {
      // Closing the stream verifies the integrity of the message
      pgp
        .processMessage()
        .onInputStream(ByteArrayInputStream(message))
        .withOptions(options)
        .use { it.copyTo(output) }
    } catch (e: Exception) {
      if (generateSequence<Throwable>(e) { it.cause }.any { it is PgpWrongPassphrase })
        throw WrongPassphraseException()
      throw PassException("This entry could not be decrypted (${e.message}).", e)
    }
    return output.toByteArray()
  }

  /** Whether [passphrase] unlocks the key with this [fingerprint]. */
  fun isPassphraseCorrect(fingerprint: String, passphrase: CharArray): Boolean {
    val key = keyring.certificates().firstOrNull { it.id() == fingerprint } as? OpenPGPKey
    return key?.secretKeys?.values?.any {
      it.isEncryptionKey && !it.pgpSecretKey.isPrivateKeyEmpty && it.isPassphraseCorrect(passphrase)
    } ?: false
  }

  private fun OpenPGPKey.isUnlocked() =
    secretKeys.values.filter { it.isEncryptionKey }.all { !it.isLocked }

  private fun decryptionKeys(message: ByteArray): List<OpenPGPKey> {
    val recipients =
      when (val result = EntryInspector.inspect(message)) {
        is EntryInspector.Damaged -> throw PassException("The file is damaged: ${result.reason}.")
        is EntryInspector.Intact -> result.recipients
      }
    // An ID of zeros means that the recipient is hidden, any key may fit
    val hidden = recipients.any { id -> id.all { it == '0' } }
    return keyring
      .certificates()
      .filterIsInstance<OpenPGPKey>()
      .filter { it.canDecrypt() && (hidden || it.keyIds().any(recipients::contains)) }
      .ifEmpty { throw NoSecretKeyException(recipients) }
  }
}
