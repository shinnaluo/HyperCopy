package io.github.hypercopy.clipboard.privileged

import android.content.Context
import android.content.Intent
import android.widget.Toast
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import io.github.hypercopy.ui.framework.toast
import io.github.hypercopy.data.settings.SettingsRepository

object ActivityLaunchStrategy {
    private const val TAG = "HyperCopy"

    fun launch(context: Context, intent: Intent, userId: Int? = null): Boolean {
        val resolvedIntent = intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).withResolvedActivity(context.packageManager)
        if (userId != null) return launchPrivileged(context, resolvedIntent, userId)
        val usesPrivilegedLauncher = SettingsRepository(context.applicationContext).readClipboardMonitorMode() == Config.CLIPBOARD_MONITOR_MODE_SHIZUKU
        val launched = if (usesPrivilegedLauncher) {
            ShizukuActivityLauncher.launch(resolvedIntent) || launchNormally(context, resolvedIntent)
        } else {
            RootActivityLauncher.launch(resolvedIntent) || launchNormally(context, resolvedIntent)
        }
        if (!launched && usesPrivilegedLauncher) HyperLog.d(TAG, "Privileged start returned failure; suppress toast to avoid false negatives")
        if (!launched && !usesPrivilegedLauncher) context.toast(R.string.toast_open_target_failed)
        return launched
    }

    private fun launchPrivileged(context: Context, intent: Intent, userId: Int): Boolean {
        val usesShizuku = SettingsRepository(context.applicationContext).readClipboardMonitorMode() == Config.CLIPBOARD_MONITOR_MODE_SHIZUKU
        val launched = if (usesShizuku) ShizukuActivityLauncher.launch(intent, userId) else RootActivityLauncher.launch(intent, userId)
        if (!launched) context.toast(R.string.toast_open_target_failed)
        return launched
    }

    private fun launchNormally(context: Context, intent: Intent): Boolean {
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrElse { throwable ->
            HyperLog.w(TAG, "Failed to start activity", throwable)
            false
        }
    }
}
