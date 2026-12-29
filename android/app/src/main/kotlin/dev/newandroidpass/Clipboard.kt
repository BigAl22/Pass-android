/*
 * Copyright © 2026 The New Android Pass Authors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package dev.newandroidpass

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.PersistableBundle

object Clipboard {
  private const val JOB = 1

  /** Copies [text], hides it in the preview of the system and clears it after [seconds]. */
  fun copySecret(context: Context, text: String, seconds: Int) {
    val clip = ClipData.newPlainText("", text)
    clip.description.extras =
      PersistableBundle().apply {
        val sensitive =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) ClipDescription.EXTRA_IS_SENSITIVE
          else "android.content.extra.IS_SENSITIVE"
        putBoolean(sensitive, true)
      }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    val scheduler = context.getSystemService(JobScheduler::class.java)
    scheduler.cancel(JOB)
    if (seconds <= 0) return
    // A timer in the app would stop as soon as Android freezes the app in the background
    scheduler.schedule(
      JobInfo.Builder(JOB, ComponentName(context, ClearClipboardJob::class.java))
        .setMinimumLatency(seconds * 1000L)
        .setOverrideDeadline(seconds * 1000L)
        .build()
    )
  }

  fun clear(context: Context) {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) clipboard.clearPrimaryClip()
    else clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
  }
}

class ClearClipboardJob : JobService() {
  override fun onStartJob(params: JobParameters): Boolean {
    Clipboard.clear(this)
    return false
  }

  override fun onStopJob(params: JobParameters) = false
}
