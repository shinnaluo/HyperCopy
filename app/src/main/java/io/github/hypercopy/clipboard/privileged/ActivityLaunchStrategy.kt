package io.github.hypercopy.clipboard.privileged

import android.content.Context
import android.content.Intent
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import io.github.hypercopy.ui.framework.toast
import io.github.hypercopy.data.settings.SettingsRepository

object ActivityLaunchStrategy {
    private const val TAG = "HyperCopy"

    /**
     * 目标应用是否注册了能接住这个 Intent 的入口。
     *
     * 以前只查「包装了没」：云取这类只靠剪贴板识别、不注册 https 入口的 App
     * 会被判成可跳转，点下去 Resolve 失败，既没反应也没有任何提示。
     */
    fun canHandle(context: Context, intent: Intent): Boolean {
        return runCatching { intent.resolveActivity(context.packageManager) != null }.getOrDefault(true)
    }

    /** 只把目标 App 拉到前台、不投递链接，给「目标不接这类链接」时兜底。 */
    fun openApp(context: Context, packageName: String, userId: Int? = null): Boolean {
        if (packageName.isBlank()) return false
        val launcher = runCatching { context.packageManager.getLaunchIntentForPackage(packageName) }.getOrNull()
            ?: return false
        return launch(context, launcher.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), userId)
    }

    fun launch(context: Context, intent: Intent, userId: Int? = null): Boolean {
        val resolvedIntent = intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).withResolvedActivity(context.packageManager)
        if (userId != null) return launchPrivileged(context, resolvedIntent, userId)
        val usesPrivilegedLauncher = SettingsRepository(context.applicationContext).isShizukuMode()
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
        val usesShizuku = SettingsRepository(context.applicationContext).isShizukuMode()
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