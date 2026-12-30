/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass

import android.security.keystore.KeyGenParameterSpec
import java.io.InputStream
import java.io.OutputStream
import java.security.Key
import java.security.KeyStoreSpi
import java.security.Provider
import java.security.SecureRandom
import java.security.Security
import java.security.cert.Certificate
import java.security.spec.AlgorithmParameterSpec
import java.util.Collections
import java.util.Date
import java.util.Enumeration
import javax.crypto.KeyGeneratorSpi
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

/** Stands in for the secure hardware, which tests on the computer do not have. */
object FakeKeyStore : Provider("AndroidKeyStore", 1.0, "For tests") {
  val saved = mutableMapOf<String, Key>()

  init {
    put("KeyStore.AndroidKeyStore", Store::class.java.name)
    put("KeyGenerator.AES", Generator::class.java.name)
  }

  fun install() {
    saved.clear()
    Security.removeProvider(name)
    Security.addProvider(this)
  }

  fun uninstall() = Security.removeProvider(name)

  class Generator : KeyGeneratorSpi() {
    private lateinit var alias: String

    override fun engineInit(random: SecureRandom?) = error("Needs a specification")

    override fun engineInit(size: Int, random: SecureRandom?) = error("Needs a specification")

    override fun engineInit(spec: AlgorithmParameterSpec, random: SecureRandom?) {
      alias = (spec as KeyGenParameterSpec).keystoreAlias
    }

    override fun engineGenerateKey(): SecretKey =
      SecretKeySpec(ByteArray(32).also(SecureRandom()::nextBytes), "AES").also { saved[alias] = it }
  }

  class Store : KeyStoreSpi() {
    override fun engineGetKey(alias: String, password: CharArray?): Key? = saved[alias]

    override fun engineDeleteEntry(alias: String) {
      saved.remove(alias)
    }

    override fun engineContainsAlias(alias: String) = alias in saved

    override fun engineAliases(): Enumeration<String> = Collections.enumeration(saved.keys)

    override fun engineSize() = saved.size

    override fun engineIsKeyEntry(alias: String) = alias in saved

    override fun engineIsCertificateEntry(alias: String) = false

    override fun engineGetCertificateChain(alias: String): Array<Certificate>? = null

    override fun engineGetCertificate(alias: String): Certificate? = null

    override fun engineGetCertificateAlias(certificate: Certificate): String? = null

    override fun engineGetCreationDate(alias: String): Date? = null

    override fun engineSetKeyEntry(alias: String, key: Key, password: CharArray?, chain: Array<Certificate>?) = Unit

    override fun engineSetKeyEntry(alias: String, key: ByteArray, chain: Array<Certificate>?) = Unit

    override fun engineSetCertificateEntry(alias: String, certificate: Certificate) = Unit

    override fun engineStore(stream: OutputStream?, password: CharArray?) = Unit

    override fun engineLoad(stream: InputStream?, password: CharArray?) = Unit
  }
}
