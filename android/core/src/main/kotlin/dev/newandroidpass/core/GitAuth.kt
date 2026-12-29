/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.core

import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.security.PublicKey
import java.util.Base64
import java.util.concurrent.TimeUnit
import net.schmizz.sshj.DefaultConfig
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.common.Buffer
import net.schmizz.sshj.common.SecurityUtils
import net.schmizz.sshj.connection.channel.direct.Session
import net.schmizz.sshj.transport.verification.HostKeyVerifier
import net.schmizz.sshj.userauth.password.PasswordUtils
import org.eclipse.jgit.api.TransportCommand
import org.eclipse.jgit.transport.CredentialsProvider
import org.eclipse.jgit.transport.RemoteSession
import org.eclipse.jgit.transport.SshSessionFactory
import org.eclipse.jgit.transport.SshTransport
import org.eclipse.jgit.transport.URIish
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider
import org.eclipse.jgit.util.FS

/** Remembers servers, so that nobody else can pretend to be one of them. */
interface KnownHosts {
  /** The fingerprint stored for [host], or null if it is new. */
  fun fingerprint(host: String): String?

  /** Asks the user whether to trust a new server. Called on the thread that runs Git. */
  fun confirm(host: String, fingerprint: String): Boolean
}

/** How to sign in to the server. The SSH part is based on Android Password Store (GPL-3.0). */
sealed class GitAuth {

  internal abstract fun configure(command: TransportCommand<*, *>)

  /** For local folders and public repositories. */
  data object None : GitAuth() {
    override fun configure(command: TransportCommand<*, *>) {}
  }

  class Https(private val user: String, private val password: CharArray) : GitAuth() {
    override fun configure(command: TransportCommand<*, *>) {
      command.setCredentialsProvider(UsernamePasswordCredentialsProvider(user, password))
    }
  }

  class SshPassword(private val password: CharArray, private val hosts: KnownHosts) : GitAuth() {
    override fun configure(command: TransportCommand<*, *>) =
      command.useSsh(hosts) { user -> authPassword(user, password.copyOf()) }
  }

  class SshKey(
    private val privateKey: String,
    private val passphrase: CharArray?,
    private val hosts: KnownHosts,
  ) : GitAuth() {
    override fun configure(command: TransportCommand<*, *>) =
      command.useSsh(hosts) { user ->
        val finder = passphrase?.let { PasswordUtils.createOneOff(it.copyOf()) }
        authPublickey(user, loadKeys(privateKey, null, finder))
      }
  }
}

private fun TransportCommand<*, *>.useSsh(hosts: KnownHosts, login: SSHClient.(String) -> Unit) {
  setTransportConfigCallback { transport ->
    if (transport is SshTransport) transport.sshSessionFactory = SshjFactory(hosts, login)
  }
}

private class SshjFactory(
  private val hosts: KnownHosts,
  private val login: SSHClient.(String) -> Unit,
) : SshSessionFactory() {

  override fun getType() = "sshj"

  override fun getSession(
    uri: URIish,
    credentials: CredentialsProvider?,
    fs: FS?,
    timeout: Int,
  ): RemoteSession {
    val user = uri.user ?: throw PassException("The address lacks the user name: ssh://name@server/…")
    val port = uri.port.takeIf { it > 0 } ?: 22
    SecurityUtils.setRegisterBouncyCastle(true)
    val client = SSHClient(DefaultConfig())
    client.connectTimeout = 15_000
    client.addHostKeyVerifier(Verifier(hosts))
    try {
      client.connect(uri.host, port)
      client.login(user)
    } catch (e: Exception) {
      client.close()
      throw e
    }
    return SshjSession(client)
  }

  private class Verifier(private val hosts: KnownHosts) : HostKeyVerifier {
    override fun verify(hostname: String, port: Int, key: PublicKey): Boolean {
      val host = if (port == 22) hostname else "$hostname:$port"
      val digest =
        MessageDigest.getInstance("SHA-256").digest(Buffer.PlainBuffer().putPublicKey(key).compactData)
      // The same notation as in OpenSSH
      val fingerprint = "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(digest)
      val known = hosts.fingerprint(host) ?: return hosts.confirm(host, fingerprint)
      if (known != fingerprint)
        throw PassException(
          "The identity of $host has changed! Somebody might be intercepting the connection. If you have reinstalled the server, forget it in Settings and connect again."
        )
      return true
    }

    override fun findExistingAlgorithms(hostname: String, port: Int): List<String> = emptyList()
  }

  private class SshjSession(private val client: SSHClient) : RemoteSession {
    private var session: Session? = null

    override fun exec(command: String, timeout: Int): Process {
      session?.close()
      val session = client.startSession().also { session = it }
      return SshjProcess(session.exec(command), timeout.toLong())
    }

    override fun disconnect() {
      runCatching { session?.close() }
      runCatching { client.close() }
    }
  }

  private class SshjProcess(private val command: Session.Command, private val timeout: Long) :
    Process() {
    override fun waitFor(): Int {
      if (timeout > 0) command.join(timeout, TimeUnit.SECONDS) else command.join()
      command.close()
      return exitValue()
    }

    override fun exitValue(): Int = command.exitStatus ?: throw IllegalThreadStateException()

    override fun destroy() = command.close()

    override fun getOutputStream(): OutputStream = command.outputStream

    override fun getInputStream(): InputStream = command.inputStream

    override fun getErrorStream(): InputStream = command.errorStream
  }
}
