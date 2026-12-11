package io.github.hypercopy.ui.framework

import android.content.Context
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat

/**
 * 权限检查只有这一份。
 *
 * 之前 `areNotificationsEnabled` / `isBatteryUnrestricted` 是 HomePage 里的私有函数，
 * 诊断页想显示同一批状态只能照抄，抄完两边就可能判得不一样。
 *
 * 悬浮窗（`Settings.canDrawOverlays`）的检查已经撤掉：应用不再靠悬浮窗提示，
 * 首页和诊断页的那一行权限也早已撤掉，留着只会多一个永远显示「未授予」的假选项。
 */
fun areNotificationsEnabled(context: Context): Boolean =
    NotificationManagerCompat.from(context.applicationContext).areNotificationsEnabled()

fun isBatteryUnrestricted(context: Context): Boolean {
    val powerManager = context.getSystemService(PowerManager::class.java) ?: return true
    return powerManager.isIgnoringBatteryOptimizations(context.packageName)
}