/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.core

import java.io.StringWriter
import java.security.SecureRandom
import java.util.Base64
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.util.OpenSSHPrivateKeyUtil
import org.bouncycastle.crypto.util.OpenSSHPublicKeyUtil
import org.bouncycastle.util.io.pem.PemObject
import org.bouncycastle.util.io.pem.PemWriter

/** An Ed25519 key for signing in to a server, both parts in the format of OpenSSH. */
class SshKeyPair(val privateKey: String, val publicKey: String) {
  companion object {
    fun generate(comment: String): SshKeyPair {
      val key = Ed25519PrivateKeyParameters(SecureRandom())
      val pem = StringWriter()
      PemWriter(pem).use {
        it.writeObject(
          PemObject("OPENSSH PRIVATE KEY", OpenSSHPrivateKeyUtil.encodePrivateKey(key))
        )
      }
      val public = OpenSSHPublicKeyUtil.encodePublicKey(key.generatePublicKey())
      return SshKeyPair(
        pem.toString(),
        "ssh-ed25519 ${Base64.getEncoder().encodeToString(public)} $comment",
      )
    }
  }
}
