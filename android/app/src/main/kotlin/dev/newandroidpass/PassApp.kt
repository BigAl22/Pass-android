/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass

import android.app.Application
import java.security.Security
import org.bouncycastle.jce.provider.BouncyCastleProvider

class PassApp : Application() {

  lateinit var model: AppModel
    private set

  override fun onCreate() {
    super.onCreate()
    // Android contains a reduced version of this provider which lacks what SSH needs
    Security.removeProvider(BouncyCastleProvider.PROVIDER_NAME)
    Security.addProvider(BouncyCastleProvider())
    // Where Git looks for its settings
    System.setProperty("user.home", filesDir.path)
    model = AppModel(this)
  }
}
