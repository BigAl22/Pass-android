/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import dev.newandroidpass.ui.AppFrame
import dev.newandroidpass.ui.PassTheme
import javax.crypto.Cipher
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine

/** What all windows of the app have in common: locking, the fingerprint prompt and the theme. */
abstract class SecureActivity : FragmentActivity(), Authenticator {

  protected val model
    get() = (application as PassApp).model

  override val hasFingerprint
    get() =
      BiometricManager.from(this).canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS

  private var networkAnswer: CompletableDeferred<Boolean>? = null
  private val networkRequest =
    registerForActivityResult(ActivityResultContracts.RequestPermission()) { networkAnswer?.complete(it) }

  @Composable abstract fun Content()

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      PassTheme(model) { palette ->
        val secure = !model.settings.allowScreenshots
        SideEffect {
          val flag = WindowManager.LayoutParams.FLAG_SECURE
          window.setFlags(if (secure) flag else 0, flag)
          WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !palette.inBars().dark
            isAppearanceLightNavigationBars = !palette.dark
          }
        }
        Content()
      }
    }
  }

  override fun onStart() {
    super.onStart()
    model.authenticator = this
    model.onVisible()
  }

  override fun onStop() {
    super.onStop()
    model.onHidden()
  }

  override fun onDestroy() {
    super.onDestroy()
    networkAnswer?.complete(false)
    if (model.authenticator === this) model.authenticator = null
  }

  override suspend fun allowLocalNetwork(): Boolean {
    // Older versions do not have this permission and allow every connection
    if (Build.VERSION.SDK_INT < 37) return true
    val permission = Manifest.permission.ACCESS_LOCAL_NETWORK
    if (checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) return true
    val answer = CompletableDeferred<Boolean>().also { networkAnswer = it }
    networkRequest.launch(permission)
    return answer.await()
  }

  override suspend fun unlock(cipher: Cipher, title: String): Cipher? =
    suspendCancellableCoroutine { continuation ->
      val callback =
        object : BiometricPrompt.AuthenticationCallback() {
          override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            if (continuation.isActive) continuation.resume(result.cryptoObject?.cipher)
          }

          override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
            if (continuation.isActive) continuation.resume(null)
          }
        }
      val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), callback)
      prompt.authenticate(
        BiometricPrompt.PromptInfo.Builder()
          .setTitle(title)
          .setNegativeButtonText("Use the passphrase")
          .setAllowedAuthenticators(BIOMETRIC_STRONG)
          .setConfirmationRequired(false)
          .build(),
        BiometricPrompt.CryptoObject(cipher),
      )
      continuation.invokeOnCancellation { runOnUiThread { prompt.cancelAuthentication() } }
    }
}

class MainActivity : SecureActivity() {
  @Composable
  override fun Content() =
    AppFrame(model, packageManager.getPackageInfo(packageName, 0).versionName.orEmpty())
}
