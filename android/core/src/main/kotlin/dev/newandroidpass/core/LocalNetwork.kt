/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.core

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import org.eclipse.jgit.transport.URIish

/** Since version 17, Android only lets apps connect to such servers if the user has agreed. */
object LocalNetwork {

  /** Whether the server at [url] is in the local network. May look up its name, which takes time. */
  fun contains(url: String): Boolean {
    val host = runCatching { URIish(url.trim()).host }.getOrNull()?.trim('[', ']') ?: return false
    if (host.endsWith(".local", ignoreCase = true)) return true
    return runCatching { InetAddress.getAllByName(host).any(::isLocal) }.getOrDefault(false)
  }

  internal fun isLocal(address: InetAddress): Boolean {
    if (address.isLoopbackAddress) return false
    if (address.isSiteLocalAddress || address.isLinkLocalAddress) return true
    val bytes = address.address.map { it.toInt() and 0xff }
    return when (address) {
      is Inet4Address -> bytes[0] == 100 && bytes[1] in 64..127 // shared addresses, 100.64.0.0/10
      is Inet6Address -> bytes[0] and 0xfe == 0xfc // unique local addresses, fc00::/7
      else -> false
    }
  }
}
