/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.core

import java.io.File
import java.io.StringWriter
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.apache.sshd.common.config.keys.AuthorizedKeyEntry
import org.apache.sshd.common.config.keys.KeyUtils
import org.apache.sshd.common.keyprovider.KeyPairProvider
import org.apache.sshd.git.GitLocationResolver
import org.apache.sshd.git.pack.GitPackCommandFactory
import org.apache.sshd.server.SshServer
import org.bouncycastle.openssl.jcajce.JcaPEMWriter
import org.eclipse.jgit.api.Git

/** Synchronises with a real SSH server on this computer. */
class SshTest : StoreTestBase() {

  private class Hosts(var trust: Boolean = true) : KnownHosts {
    val known = mutableMapOf<String, String>()

    override fun fingerprint(host: String) = known[host]

    override fun confirm(host: String, fingerprint: String): Boolean {
      if (trust) known[host] = fingerprint
      return trust
    }
  }

  private fun rsa(): KeyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.genKeyPair()

  private val hostKey = AtomicReference(rsa())
  private val userKey = rsa()
  private val generated = SshKeyPair.generate("phone")
  private val ownKey =
    AuthorizedKeyEntry.parseAuthorizedKeyEntry(generated.publicKey).resolvePublicKey(null, null)
  private lateinit var server: SshServer

  private val url
    get() = "ssh://halex@127.0.0.1:${server.port}/server"

  @BeforeTest
  fun start() {
    val root = folder.root.toPath()
    Git.init().setBare(true).setInitialBranch("master").setDirectory(File(folder.root, "server")).call().close()
    server =
      SshServer.setUpDefaultServer().apply {
        host = "127.0.0.1"
        keyPairProvider = KeyPairProvider.wrap(hostKey.get())
        setPasswordAuthenticator { user, password, _ -> user == "halex" && password == "secret" }
        setPublickeyAuthenticator { _, key, _ -> KeyUtils.compareKeys(key, userKey.public) || key == ownKey }
        commandFactory =
          GitPackCommandFactory(GitLocationResolver { _, _, _, _ -> root })
        start()
      }
  }

  @AfterTest fun stop() = server.stop(true)

  private fun password(hosts: KnownHosts, value: String = "secret") =
    GitAuth.SshPassword(value.toCharArray(), hosts)

  @Test
  fun `password and key work and strangers are refused`() {
    val hosts = Hosts()
    val store = newStore()
    store.put("a", "1")
    store.git.remoteUrl = url
    assertTrue(store.git.sync(password(hosts)).sent)
    assertTrue(hosts.known.values.single().startsWith("SHA256:"))

    val pem = StringWriter().also { w -> JcaPEMWriter(w).use { it.writeObject(userKey.private) } }.toString()
    val dir = File(folder.root, "clone")
    StoreGit.clone(url, dir, GitAuth.SshKey(pem, null, hosts), author)
    assertEquals("1", PasswordStore(dir, keyring(TestKeys.aliceSecret)).password("a"))

    store.git.sync(GitAuth.SshKey(generated.privateKey, null, hosts))
    val stranger = SshKeyPair.generate("x").privateKey
    assertFailsWith<PassException> { store.git.sync(GitAuth.SshKey(stranger, null, hosts)) }

    val error = assertFailsWith<PassException> { store.git.sync(password(hosts, "wrong")) }
    assertTrue("did not accept" in error.message!!, error.message)
  }

  @Test
  fun `unknown and changed servers are not contacted`() {
    val store = newStore()
    store.git.remoteUrl = url
    assertFailsWith<PassException> { store.git.sync(password(Hosts(trust = false))) }

    val hosts = Hosts()
    store.git.sync(password(hosts))
    hosts.known.keys.toList().forEach { hosts.known[it] = "SHA256:somethingelse" }
    val error = assertFailsWith<PassException> { store.git.sync(password(hosts)) }
    assertTrue("has changed" in error.message!!, error.message)
  }
}
