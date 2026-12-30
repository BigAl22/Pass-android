/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass.core

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocalNetworkTest {
  @Test
  fun `servers at home are recognised`() {
    for (url in
      listOf(
        "ssh://me@192.168.50.110/~/.password-store",
        "ssh://me@10.0.0.2:2222/store",
        "me@172.16.3.4:store",
        "https://192.168.1.5/store.git",
        "ssh://me@169.254.1.1/store",
        "ssh://me@100.64.0.1/store",
        "ssh://me@[fd12:3456::1]/store",
        "ssh://me@raspberrypi.local/store",
      )) assertTrue(LocalNetwork.contains(url), url)
  }

  @Test
  fun `other servers need no permission`() {
    for (url in
      listOf(
        "ssh://me@8.8.8.8/store",
        "https://1.1.1.1/store.git",
        "ssh://me@172.32.0.1/store",
        "ssh://me@100.128.0.1/store",
        "ssh://me@127.0.0.1/store",
        "ssh://me@[2001:4860:4860::8888]/store",
        "/a/folder",
        "",
      )) assertFalse(LocalNetwork.contains(url), url)
  }
}
